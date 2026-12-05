package com.synrg.pierr.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.synrg.pierr.MainActivity
import com.synrg.pierr.R
import com.synrg.pierr.core.Strings
import com.synrg.pierr.graph
import com.synrg.pierr.handoff.Handoff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keeps downloads going with the app in the background, with their progress in a notification. */
class DownloadService : Service() {
    private var work: Job? = null
    private val downloads get() = applicationContext.graph.downloads

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, progressNotification(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        val rest = intent?.takeIf { it.action == ACTION_DOWNLOAD_REST }?.getStringExtra(EXTRA_KEY)
        if (rest == null) {
            runQueue()
            return START_STICKY
        }
        // The handoff notification's "Download the rest": started as a foreground service straight
        // from the notification, so it works with the app closed.
        Handoff.cancel(this)
        val graph = applicationContext.graph
        graph.scope.launch {
            val entry = graph.progress.get(rest)
            val queued = entry != null && runCatching { graph.autoDownloads.downloadRest(entry) }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                if (!queued) Toast.makeText(this@DownloadService, R.string.downloads_rest_no_source, Toast.LENGTH_LONG).show()
                runQueue()
            }
        }
        return START_STICKY
    }

    /** Runs the queue until it is empty (unless it already runs), then goes away. */
    private fun runQueue() {
        if (work?.isActive == true) return
        work = applicationContext.graph.scope.launch {
            try {
                downloads.runQueue(onUpdate = ::refresh)
            } finally {
                notifyFinished()
                ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    /** Android 15 caps data-sync services at 6 h a day: stop cleanly, the queue resumes next time. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        work?.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        work?.cancel()
        super.onDestroy()
    }

    private fun refresh() {
        runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, progressNotification()) }
    }

    private fun openDownloads() = PendingIntent.getActivity(
        this, 1,
        Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun progressNotification() = NotificationCompat.Builder(this, CHANNEL_PROGRESS).apply {
        val items = downloads.list
        val current = items.firstOrNull { it.status == DownloadStatus.Downloading }
        val waiting = items.any { it.status == DownloadStatus.WaitingWifi }
        val queued = items.count { it.active }
        setSmallIcon(R.drawable.ic_stat_pierr)
        setOngoing(true)
        setOnlyAlertOnce(true)
        setContentIntent(openDownloads())
        when {
            current != null -> {
                val speed = downloads.speed.value[current.id]?.bps ?: 0
                setContentTitle(Strings.get(R.string.notif_downloading, label(current)))
                setContentText(
                    listOfNotNull(
                        "${(current.fraction * 100).toInt()}%",
                        if (speed > 0) formatBytes(speed) + "/s" else null,
                        if (queued > 1) Strings.get(R.string.notif_queued, queued - 1) else null,
                    ).joinToString(" · "),
                )
                setProgress(1000, (current.fraction * 1000).toInt(), current.total <= 0)
            }
            waiting -> {
                setContentTitle(Strings.get(R.string.notif_waiting_title))
                setContentText(Strings.get(R.string.notif_waiting_text))
            }
            else -> setContentTitle(Strings.get(R.string.notif_preparing))
        }
    }.build()

    /** "Ready to watch offline", once per download finished in this run. */
    private fun notifyFinished() {
        val done = downloads.takeFinished()
        if (done.isEmpty()) return
        val text = if (done.size == 1) label(done.first()) else Strings.plural(R.plurals.notif_downloads_count, done.size, done.size)
        val notification = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_pierr)
            .setContentTitle(Strings.get(R.string.notif_ready_title))
            .setContentText(text)
            .setContentIntent(openDownloads())
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_DONE_ID, notification) }
    }

    /** Creates the channels, or renames existing ones to the current language (importance stays as the user set it). */
    private fun ensureChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_PROGRESS, Strings.get(R.string.notif_channel_progress), NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel(CHANNEL_DONE, Strings.get(R.string.notif_channel_done), NotificationManager.IMPORTANCE_DEFAULT))
    }

    companion object {
        private const val ACTION_DOWNLOAD_REST = "com.synrg.pierr.downloads.REST"
        private const val EXTRA_KEY = "key"

        /** Starts "download the rest" of the progress entry [key] (from a notification's button). */
        fun downloadRest(context: Context, key: String): PendingIntent = PendingIntent.getForegroundService(
            context, key.hashCode(),
            Intent(context, DownloadService::class.java).setAction(ACTION_DOWNLOAD_REST).putExtra(EXTRA_KEY, key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private const val CHANNEL_PROGRESS = "downloads"
        private const val CHANNEL_DONE = "downloads-done"
        private const val NOTIFICATION_ID = 7001
        private const val NOTIFICATION_DONE_ID = 7002

        private fun label(item: DownloadItem): String {
            val season = item.season
            val episode = item.episode
            return item.title + if (season != null && episode != null) " " + Strings.get(R.string.common_episode_code, season, episode) else ""
        }
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Strings.locale, "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Strings.locale, "%.1f MB", bytes / (1L shl 20).toDouble())
    else -> "${bytes / 1024} KB"
}
