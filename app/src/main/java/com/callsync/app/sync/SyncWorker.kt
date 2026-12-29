package com.callsync.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // Only host phones upload their own calls.
        if (Settings(applicationContext).role != Role.HOST) return@withContext Result.success()
        val result = SyncManager(applicationContext).sync("in the background, attempt ${runAttemptCount + 1}")
        when {
            result.ok -> Result.success()
            result.retryable && runAttemptCount < 3 -> Result.retry()
            else -> Result.failure()
        }
    }
}
