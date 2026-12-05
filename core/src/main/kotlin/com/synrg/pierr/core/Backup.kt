package com.synrg.pierr.core

import com.synrg.pierr.data.ProgressData
import com.synrg.pierr.data.ProgressRepository
import com.synrg.pierr.data.Settings
import com.synrg.pierr.data.SettingsRepository
import com.synrg.pierr.data.WatchLog
import com.synrg.pierr.data.WatchLogRepository
import com.synrg.pierr.data.WatchlistData
import com.synrg.pierr.data.WatchlistRepository
import com.synrg.pierr.episodes.EpisodeCalendar
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** The backup file: everything that lives only on the phone, in one JSON file the user keeps. */
@Serializable
class BackupFile(
    val format: String = Backup.FORMAT,
    val version: Int = 1,
    val appVersion: String = "",
    val exportedAt: Long = 0,
    val settings: Settings? = null,
    val progress: ProgressData = ProgressData(),
    val watchlist: WatchlistData = WatchlistData(),
    /** Series whose new-episode notifications are off. */
    val muted: Set<Int> = emptySet(),
    val watchLog: WatchLog = WatchLog(),
)

/**
 * Export and import of what Pierr keeps on the phone: progress (with per-title audio, subtitle and
 * intro choices), My list, muted series, settings with the addons, and the stats' time log.
 * The Stremio sign-in and the TMDB key are never written. Importing merges: newer progress wins,
 * lists are joined, and the settings come back without touching the sign-in or the key.
 */
class Backup(
    private val json: Json,
    private val appVersion: String,
    private val settings: SettingsRepository,
    private val progress: ProgressRepository,
    private val watchlist: WatchlistRepository,
    private val episodes: EpisodeCalendar,
    private val watchLog: WatchLogRepository,
) {
    class Result(val progress: Int, val list: Int)

    fun export(out: OutputStream) {
        val saved = settings.current.copy(stremioAuthKey = null, stremioEmail = null, tmdbKey = "")
        val file = BackupFile(
            appVersion = appVersion,
            exportedAt = System.currentTimeMillis(),
            settings = saved,
            progress = progress.data,
            watchlist = WatchlistData(watchlist.entries),
            muted = episodes.state.value.muted,
            watchLog = watchLog.value,
        )
        out.bufferedWriter().use { it.write(json.encodeToString(BackupFile.serializer(), file)) }
    }

    fun import(input: InputStream): Result {
        val text = input.bufferedReader().use { it.readText() }
        val file = runCatching { json.decodeFromString(BackupFile.serializer(), text) }.getOrNull()
        if (file == null || file.format !in FORMATS) throw IOException("not a Pierr backup")
        file.settings?.let { saved ->
            settings.update { current ->
                saved.copy(
                    stremioAuthKey = current.stremioAuthKey,
                    stremioEmail = current.stremioEmail,
                    tmdbKey = current.tmdbKey,
                    // Addons on both sides stay; the phone's own copy wins for the same addon.
                    addons = current.addons + saved.addons.filter { a -> current.addons.none { it.id == a.id } },
                    addonsSeeded = true,
                    notificationPromptShown = current.notificationPromptShown,
                    // This device stays itself (another one's backup must not take its place in the account).
                    deviceId = current.deviceId,
                    deviceName = current.deviceName,
                    dismissedUpdate = current.dismissedUpdate,
                )
            }
        }
        val merged = progress.merge(file.progress)
        val list = file.watchlist.entries.count { e -> watchlist.entries.none { it.item.type == e.item.type && it.item.id == e.item.id } }
        file.watchlist.entries.forEach(watchlist::add)
        file.muted.forEach { episodes.setMuted(it, null, muted = true) }
        watchLog.merge(file.watchLog)
        return Result(merged, list)
    }

    companion object {
        const val FORMAT = "pierr-backup"
        /** What a backup can say it is: Pierr's, and the ones made while the app was called Harbor. */
        val FORMATS = setOf(FORMAT, "harbor-backup")
    }
}
