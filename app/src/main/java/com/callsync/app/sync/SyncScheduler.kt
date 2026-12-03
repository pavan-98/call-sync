package com.callsync.app.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object SyncScheduler {
    private const val WORK_NAME = "daily-call-sync"

    /**
     * Schedules the daily sync at the time chosen in [Settings]. With [replace] = false an
     * existing schedule is kept (used on app start); true re-creates it (after a settings change).
     */
    fun schedule(context: Context, replace: Boolean) {
        val settings = Settings(context)
        val wm = WorkManager.getInstance(context)
        if (!settings.autoSync || settings.role != Role.HOST) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delayUntil(settings.syncHour, settings.syncMinute).toMillis(), TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(
            WORK_NAME,
            if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun delayUntil(hour: Int, minute: Int, now: ZonedDateTime = ZonedDateTime.now()): Duration {
        var next = now.with(LocalTime.of(hour, minute)).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }
}
