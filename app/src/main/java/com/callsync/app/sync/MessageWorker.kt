package com.callsync.app.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.callsync.app.diag.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Host: runs after the messages database changed (a message arrived or was sent), then waits for the next change. */
class MessageWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!SyncScheduler.watchesMessages(applicationContext)) {
            AppLog.w(AppLog.WORK, "The text messages changed, but uploading them is off or not allowed: no longer watching them")
            return@withContext Result.success()
        }
        // Queue the next watch first, so a failed upload never stops the watching.
        SyncScheduler.rewatchMessages(applicationContext)
        SyncManager(applicationContext).sync("the text messages changed")
        Result.success()
    }
}

/** Host: Android announces each incoming SMS; upload it within seconds instead of waiting for the next sync. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        AppLog.i(AppLog.WORK, "Android announced a new text message")
        SyncScheduler.syncSoon(context)
    }
}
