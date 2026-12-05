package com.synrg.pierr

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Build
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import com.synrg.pierr.core.AppLink
import com.synrg.pierr.data.MediaType
import com.synrg.pierr.data.SavedStream
import com.synrg.pierr.handoff.HandoffCheckJob
import com.synrg.pierr.player.OpenTarget
import com.synrg.pierr.player.PlaybackRequest
import com.synrg.pierr.player.PlayerActivity
import com.synrg.pierr.episodes.EpisodeAlerts
import com.synrg.pierr.episodes.EpisodeCheckJob
import com.synrg.pierr.ui.PierrRoot
import com.synrg.pierr.ui.theme.PierrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    companion object {
        // The actions keep their Harbor-era names: launcher shortcuts pinned before the rename carry them.
        /** From a new-episode notification: open a title's page ([EXTRA_TYPE] "movie"/"tv", [EXTRA_ID]). */
        const val ACTION_OPEN = "com.synrg.harbor.OPEN"
        /** From a launcher shortcut: resume the progress entry [EXTRA_KEY]. */
        const val ACTION_RESUME = "com.synrg.harbor.RESUME"
        /** From the downloads notification. */
        const val ACTION_DOWNLOADS = "com.synrg.harbor.DOWNLOADS"
        const val EXTRA_TYPE = "type"
        const val EXTRA_ID = "id"
        const val EXTRA_KEY = "key"
        const val EXTRA_SEASON = "season"
    }

    /** What a notification or shortcut asked this window to open; its PierrRoot takes it and clears it. */
    private val links = MutableStateFlow<AppLink?>(null)

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent { PierrTheme { PierrRoot(links) } }
        if (savedInstanceState == null) handleIntent(intent)
        // With the app on screen, the account is looked at every minute (datastoreMeta, a few bytes,
        // pulls only on a change): a download sent from another device starts within a minute.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(60_000)
                    runCatching { graph.sync.pullIfChanged() }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Picks up what was watched on other devices (throttled, silent when offline).
        if (graph.settings.current.stremioAuthKey != null) graph.sync.pullInBackground()
        graph.updater.checkInBackground()
        graph.downloads.resumePending()
        val settings = graph.settings.current
        if (settings.episodeAlerts) graph.episodes.seed()
        EpisodeCheckJob.schedule(this, settings.episodeAlerts, settings.alertsWifiOnly)
        HandoffCheckJob.schedule(this, settings)
        // Asked once, and only when there is something to be told about.
        if (Build.VERSION.SDK_INT >= 33 && settings.episodeAlerts && !settings.notificationPromptShown && !EpisodeAlerts.permitted(this)) {
            lifecycleScope.launch {
                if (withContext(Dispatchers.IO) { graph.episodes.followsAny }) {
                    graph.settings.update { it.copy(notificationPromptShown = true) }
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Back from Android's "install unknown apps" screen: carry on with a pending update.
        graph.updater.resume()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /**
     * "Open with" and "Share": a magnet link or a .torrent file plays as a torrent, a video file
     * plays from where it is. Returns whether the intent was one of these.
     */
    private fun openFromOutside(intent: Intent?): Boolean {
        intent ?: return false
        val shared = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT)?.let { text ->
            Regex("""magnet:\?\S+""", RegexOption.IGNORE_CASE).find(text)?.value
        } else null
        val data = intent.data
        if (shared == null && (intent.action != Intent.ACTION_VIEW || data == null || data.scheme == "stremio")) return false
        intent.data = null
        lifecycleScope.launch {
            val request = withContext(Dispatchers.IO) {
                runCatching {
                    val magnet = shared ?: data?.toString()?.takeIf { data.scheme == "magnet" }
                    when {
                        magnet != null -> OpenTarget.magnet(magnet)?.let { looseRequest(it.filename?.let(OpenTarget::titleOf) ?: it.infoHash!!.take(8), it) }
                        data == null -> null
                        intent.type == "application/x-bittorrent" || displayName(data)?.endsWith(".torrent", ignoreCase = true) == true -> {
                            val bytes = contentResolver.openInputStream(data)?.use { it.readBytes() } ?: return@runCatching null
                            OpenTarget.torrentFile(bytes)?.let { t ->
                                looseRequest(t.name?.let(OpenTarget::titleOf) ?: t.infoHash.take(8), SavedStream(infoHash = t.infoHash, trackers = t.trackers, filename = t.name))
                            }
                        }
                        else -> {
                            val name = displayName(data) ?: data.lastPathSegment ?: "video"
                            looseRequest(OpenTarget.titleOf(name), SavedStream(url = data.toString(), filename = name))
                        }
                    }
                }.getOrNull()
            }
            if (request == null) {
                Toast.makeText(this@MainActivity, R.string.app_cant_open, Toast.LENGTH_SHORT).show()
                return@launch
            }
            startActivity(PlayerActivity.intent(this@MainActivity, request, graph.json))
        }
        return true
    }

    private fun looseRequest(title: String, stream: SavedStream) =
        PlaybackRequest(type = MediaType.Movie, tmdbId = 0, imdbId = null, title = title, stream = stream)

    /** A content:// file's name as the picker shows it. */
    private fun displayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment

    /** stremio://…/manifest.json links (the "Install" buttons on addon sites) add the addon. */
    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_OPEN -> {
                val type = MediaType.fromTmdb(intent.getStringExtra(EXTRA_TYPE) ?: "") ?: return
                val id = intent.getIntExtra(EXTRA_ID, -1)
                val season = intent.getIntExtra(EXTRA_SEASON, -1).takeIf { it >= 0 }
                if (id > 0) links.value = AppLink.Open(type, id, season)
                return
            }
            ACTION_RESUME -> {
                intent.getStringExtra(EXTRA_KEY)?.let { links.value = AppLink.Resume(it) }
                return
            }
            ACTION_DOWNLOADS -> {
                links.value = AppLink.Downloads
                return
            }
        }
        if (openFromOutside(intent)) return
        val data = intent?.data ?: return
        if (data.scheme != "stremio") return
        intent.data = null
        lifecycleScope.launch {
            runCatching { graph.addons.fetchManifest(data.toString()) }
                .onSuccess { entry ->
                    graph.settings.update { s -> s.copy(addons = s.addons.filterNot { it.id == entry.id } + entry, addonsSeeded = true) }
                    Toast.makeText(this@MainActivity, getString(R.string.app_addon_installed, entry.name), Toast.LENGTH_SHORT).show()
                }
                .onFailure {
                    Toast.makeText(this@MainActivity, it.message ?: getString(R.string.app_addon_install_failed), Toast.LENGTH_LONG).show()
                }
        }
    }
}
