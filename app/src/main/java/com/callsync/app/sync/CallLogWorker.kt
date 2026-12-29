package com.callsync.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.diag.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Host: runs after the call log changed (a call ended), then waits for the next change. */
class CallLogWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = Settings(applicationContext)
        if (settings.role != Role.HOST || !settings.autoSync || !settings.uploadAfterCall) {
            AppLog.w(AppLog.WORK, "The call log changed, but uploading after each call is off or this isn't a host: no longer watching it")
            return@withContext Result.success()
        }
        // Queue the next watch first, so a failed upload never stops the watching; it runs after this one.
        SyncScheduler.rewatchCallLog(applicationContext)
        SyncManager(applicationContext).sync("the call log changed")
        // Failures are retried by the regular upload; succeeding keeps the queued watch alive.
        Result.success()
    }
}
