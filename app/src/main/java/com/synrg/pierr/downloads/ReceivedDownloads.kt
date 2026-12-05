package com.synrg.pierr.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.synrg.pierr.R
import com.synrg.pierr.core.Strings
import com.synrg.pierr.stremio.Devices

/**
 * Downloads another device sent here ("Download on…") are already queued. With Pierr open, the
 * download service starts and its notification shows them. From the background check, Android
 * doesn't let an app start a foreground service by itself: a notification says what came in, and
 * tapping it (which Android allows) starts the downloads.
 */
object ReceivedDownloads {
    private const val CHANNEL = "sent"
    private const val NOTIFICATION_ID = 7401

    fun show(context: Context, received: List<Devices.Received>) {
        val started = runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }.isSuccess
        if (started) return

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, Strings.get(R.string.devices_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val from = received.first().from
        val title = if (received.size == 1) Strings.get(R.string.devices_received_title, from)
        else Strings.plural(R.plurals.devices_received_many, received.size, received.size, from)
        val text = received.joinToString(", ") { label(it.item) } + " · " + Strings.get(R.string.devices_received_tap)
        val start = PendingIntent.getForegroundService(
            context, NOTIFICATION_ID, Intent(context, DownloadService::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pierr)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(start)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }

    private fun label(item: DownloadItem): String {
        val season = item.season
        val episode = item.episode
        return item.title + if (season != null && episode != null) " " + Strings.get(R.string.common_episode_code, season, episode) else ""
    }
}
