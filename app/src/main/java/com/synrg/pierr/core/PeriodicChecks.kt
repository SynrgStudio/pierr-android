package com.synrg.pierr.core

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.NetworkCapabilities

/**
 * Schedules (or cancels) a persisted periodic background check. With [wifiOnly] it waits for Wi-Fi
 * or another unmetered network; otherwise any network does. A pending job with the same service and
 * network rule is kept, so calling this on every app start doesn't push the next run back. A job
 * saved while the app was Harbor names a service that no longer exists, so it gets replaced.
 */
fun schedulePeriodicCheck(
    context: Context,
    id: Int,
    service: Class<out JobService>,
    enabled: Boolean,
    wifiOnly: Boolean,
    periodMs: Long,
    flexMs: Long,
) {
    val scheduler = context.getSystemService(JobScheduler::class.java)
    if (!enabled) {
        scheduler.cancel(id)
        return
    }
    val pending = scheduler.getPendingJob(id)
    val pendingWifiOnly = pending?.requiredNetwork?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    if (pending?.service?.className == service.name && pendingWifiOnly == wifiOnly) return
    scheduler.schedule(
        JobInfo.Builder(id, ComponentName(context, service))
            .setPeriodic(periodMs, flexMs)
            .setRequiredNetworkType(if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build(),
    )
}
