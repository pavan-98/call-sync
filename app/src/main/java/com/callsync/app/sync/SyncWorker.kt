package com.callsync.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val result = SyncManager(applicationContext).sync()
        when {
            result.ok -> Result.success()
            result.retryable && runAttemptCount < 3 -> Result.retry()
            else -> Result.failure()
        }
    }
}
