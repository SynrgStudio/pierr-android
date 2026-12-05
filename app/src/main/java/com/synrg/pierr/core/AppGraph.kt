package com.synrg.pierr.core

import android.app.Application
import com.synrg.pierr.BuildConfig
import com.synrg.pierr.cast.CastManager
import com.synrg.pierr.cast.GoogleCast
import com.synrg.pierr.data.ProgressData
import com.synrg.pierr.downloads.AndroidDownloadHost
import com.synrg.pierr.downloads.AutoDownloads
import com.synrg.pierr.downloads.DownloadData
import com.synrg.pierr.downloads.Downloads
import com.synrg.pierr.episodes.CalendarData
import com.synrg.pierr.episodes.EpisodeCalendar
import com.synrg.pierr.data.ProgressRepository
import com.synrg.pierr.data.Settings
import com.synrg.pierr.data.SettingsRepository
import com.synrg.pierr.data.WatchLog
import com.synrg.pierr.data.WatchLogRepository
import com.synrg.pierr.data.WatchlistData
import com.synrg.pierr.data.WatchlistRepository
import com.synrg.pierr.downloads.ReceivedDownloads
import com.synrg.pierr.stremio.AddonRepository
import com.synrg.pierr.stremio.Devices
import com.synrg.pierr.stremio.StremioAccount
import com.synrg.pierr.stremio.StremioSync
import com.synrg.pierr.stremio.WatchedMarks
import com.synrg.pierr.tmdb.Metadata
import com.synrg.pierr.tmdb.TmdbAddon
import com.synrg.pierr.tmdb.TmdbApi
import com.synrg.pierr.tmdb.Wikidata
import com.synrg.pierr.torrent.AndroidTorrentBackend
import com.synrg.pierr.torrent.TorrentEngine
import com.synrg.pierr.torrent.TrackerScrape
import com.synrg.pierr.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Hand-wired dependencies: no DI framework, nothing is created before it is needed. */
class AppGraph(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        isLenient = true
        encodeDefaults = true
    }

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cache(Cache(File(app.cacheDir, "http"), 64L * 1024 * 1024))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .addNetworkInterceptor(ApiCacheInterceptor)
            .build()
    }

    /** Shares the connection pool with [http]; Coil keeps its own disk cache. */
    val imageHttp: OkHttpClient by lazy { http.newBuilder().cache(null).build() }

    /** For media: no response cache, long reads (torrent pieces can take a while to arrive). */
    val mediaHttp: OkHttpClient by lazy {
        http.newBuilder().cache(null).readTimeout(60, TimeUnit.SECONDS).build()
    }

    /** How the app introduces itself to services that ask for it (Wikidata). */
    private val userAgent = "Pierr/${BuildConfig.VERSION_NAME} (https://github.com/SynrgStudio/pierr-android)"

    val settings: SettingsRepository by lazy { SettingsRepository(store("settings.json", Settings.serializer(), Settings())) }
    val progress: ProgressRepository by lazy { ProgressRepository(store("progress.json", ProgressData.serializer(), ProgressData())) }
    val watchlist: WatchlistRepository by lazy { WatchlistRepository(store("watchlist.json", WatchlistData.serializer(), WatchlistData())) }
    val watchLog: WatchLogRepository by lazy { WatchLogRepository(store("watchlog.json", WatchLog.serializer(), WatchLog())) }
    val backup: Backup by lazy { Backup(json, BuildConfig.VERSION_NAME, settings, progress, watchlist, episodes, watchLog) }

    val meta: Metadata by lazy { Metadata(settings, TmdbApi(http, json, settings), TmdbAddon(http, json, settings), Wikidata(http, json, userAgent)) }
    val addons: AddonRepository by lazy { AddonRepository(http, json, settings) }
    val trackers: TrackerScrape by lazy { TrackerScrape() }
    val stremio: StremioAccount by lazy { StremioAccount(http, json, settings, addons) }
    val sync: StremioSync by lazy { StremioSync(stremio, addons, settings, progress, watchlist, meta, scope) { devices } }
    val devices: Devices by lazy {
        Devices(stremio, settings, downloads, scope, "android") {
            android.provider.Settings.Global.getString(app.contentResolver, android.provider.Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
                ?: listOf(android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, android.os.Build.MODEL)
                    .distinct().joinToString(" ")
        }.also { it.onReceived = { received -> ReceivedDownloads.show(app, received) } }
    }
    val marks: WatchedMarks by lazy { WatchedMarks(progress, sync) }
    val episodes: EpisodeCalendar by lazy {
        EpisodeCalendar(store("episodes.json", CalendarData.serializer(), CalendarData()), addons, meta, progress, watchlist, sync)
    }
    val network: NetworkMonitor by lazy { AndroidNetworkMonitor(app) }
    val torrents: TorrentEngine by lazy {
        TorrentEngine(AndroidTorrentBackend, File(app.cacheDir, "torrents"), File(app.filesDir, "torrent-state"), network, scope)
    }
    val updater: Updater by lazy { Updater(app, http, json, settings, scope) }
    val downloads: Downloads by lazy {
        Downloads(AndroidDownloadHost(app), store("downloads.json", DownloadData.serializer(), DownloadData()), torrents, mediaHttp, network, settings, progress, addons)
    }
    val cast: CastManager by lazy {
        CastManager(
            mediaHttp,
            scope,
            openChromecasts = { GoogleCast.create(app) },
            holdMulticast = {
                app.getSystemService(android.net.wifi.WifiManager::class.java)?.createMulticastLock("pierr-dlna")?.run {
                    setReferenceCounted(false)
                    acquire()
                    AutoCloseable { release() }
                }
            },
            // Debug builds on the emulator: scripts/fake-tv.py on the PC (SSDP doesn't cross the emulator's network).
            extraTv = if (BuildConfig.DEBUG) "http://10.0.2.2:7320/desc.xml" else null,
        )
    }
    val autoDownloads: AutoDownloads by lazy { AutoDownloads(downloads, addons, meta, settings, torrents, scope) }

    /** What a list already knew about a title, so its detail page can paint before the full data arrives. */
    val previews = java.util.concurrent.ConcurrentHashMap<String, com.synrg.pierr.data.MediaItem>()

    private fun <T> store(name: String, serializer: KSerializer<T>, default: T) =
        JsonStore(File(app.filesDir, name), serializer, default, json, scope)
}
