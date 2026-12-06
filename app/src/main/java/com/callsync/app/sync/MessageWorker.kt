package com.callsync.app.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Host: runs after the messages database changed (a message arrived or was sent), then waits for the next change. */
class MessageWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!SyncScheduler.watchesMessages(applicationContext)) return@withContext Result.success()
        // Queue the next watch first, so a failed upload never stops the watching.
        SyncScheduler.rewatchMessages(applicationContext)
        SyncManager(applicationContext).sync()
        Result.success()
    }
}

/** Host: Android announces each incoming SMS; upload it within seconds instead of waiting for the next sync. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) SyncScheduler.syncSoon(context)
    }
}
