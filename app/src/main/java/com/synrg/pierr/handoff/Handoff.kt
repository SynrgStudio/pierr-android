package com.synrg.pierr.handoff

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.synrg.pierr.MainActivity
import com.synrg.pierr.R
import com.synrg.pierr.core.Strings
import com.synrg.pierr.data.Img
import com.synrg.pierr.data.ProgressEntry
import com.synrg.pierr.downloads.DownloadService
import com.synrg.pierr.downloads.DownloadStatus
import com.synrg.pierr.episodes.EpisodeAlerts
import com.synrg.pierr.graph
import com.synrg.pierr.player.formatTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * "Keep watching here": something left part-way on another device signed in to the same Stremio
 * account (Pierr on the computer, Stremio). The account's progress already comes over; this is the
 * notification for it. The Home card is in ui/home.
 */
object Handoff {
    private const val CHANNEL = "handoff"
    private const val NOTIFICATION_ID = 7301

    /** "Fight Club · 42:10" or "Breaking Bad · S1E3 · 12:04". */
    fun label(entry: ProgressEntry): String = buildList {
        add(entry.title)
        val season = entry.season
        val episode = entry.episode
        if (season != null && episode != null) add(Strings.get(R.string.common_episode_code, season, episode))
        add(formatTime(entry.positionMs))
    }.joinToString(" · ")

    /** Notifies the newest handoff once (per title and position), if there is one and alerts are on. */
    suspend fun notifyIfNew(context: Context) {
        val graph = context.graph
        val settings = graph.settings.current
        if (!settings.handoffAlerts || !EpisodeAlerts.permitted(context)) return
        val entry = graph.progress.handoff() ?: return
        val mark = "${entry.key}@${entry.updatedAt}"
        if (settings.handoffNotified == mark) return
        graph.settings.update { it.copy(handoffNotified = mark) }

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, Strings.get(R.string.handoff_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = Strings.get(R.string.handoff_channel_description)
            },
        )
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java)
                .setAction(MainActivity.ACTION_RESUME)
                .putExtra(MainActivity.EXTRA_KEY, entry.key)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pierr)
            .setContentTitle(Strings.get(R.string.handoff_notification_title))
            .setContentText(label(entry))
            .setLargeIcon(image(context, entry))
            .setContentIntent(open)
            .apply {
                // Saves what is left to watch (from a little before where it was left) for later,
                // without opening the app. Not when it is already downloaded or downloading.
                if (graph.downloads.get(entry.key)?.let { it.status != DownloadStatus.Failed } != true) {
                    addAction(R.drawable.ic_stat_pierr, Strings.get(R.string.downloads_rest_action), DownloadService.downloadRest(context, entry.key))
                }
            }
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission withdrawn in the meantime.
        }
    }

    /** Played or dismissed here: the notification is out of date. */
    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

    private suspend fun image(context: Context, entry: ProgressEntry): Bitmap? {
        val url = Img.poster(entry.poster, "w185") ?: return null
        return runCatching {
            val request = ImageRequest.Builder(context).data(url).allowHardware(false).build()
            context.imageLoader.execute(request).image?.toBitmap()
        }.getOrNull()
    }
}

/**
 * The background check for handoffs: every 15 minutes on Wi-Fi (or any unmetered network), while
 * signed in. It asks Stremio when the library last changed and only pulls it when something did.
 */
class HandoffCheckJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val graph = applicationContext.graph
        work = graph.scope.launch {
            runCatching { if (graph.sync.pullIfChanged()) Handoff.notifyIfNew(applicationContext) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }

    companion object {
        private const val ID = 4202
        private const val PERIOD_MS = 15 * 60_000L

        fun schedule(context: Context, enabled: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (!enabled) {
                scheduler.cancel(ID)
                return
            }
            if (scheduler.getPendingJob(ID)?.service?.className == HandoffCheckJob::class.java.name) return
            scheduler.schedule(
                JobInfo.Builder(ID, ComponentName(context, HandoffCheckJob::class.java))
                    .setPeriodic(PERIOD_MS, 5 * 60_000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}
