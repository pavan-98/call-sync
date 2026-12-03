package com.callsync.app.remote

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.notify.Alerts
import com.callsync.app.ui.dayLabel
import com.callsync.app.ui.timeLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Receiver: checks the sheet in the background and announces new calls. */
class ReceiverWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = Settings(applicationContext)
        val link = settings.receiverSheetLink
        if (settings.role != Role.RECEIVER || link.isEmpty()) return@withContext Result.success()
        try {
            val refresh = ReceiverRepository(applicationContext).refresh(link)
            val alert = Alerts.worthAlerting(refresh.added, settings.alertMode)
            Alerts.notify(applicationContext, alert) { call ->
                dayLabel(call.date, call.dateText) + ", " + timeLabel(applicationContext, call)
            }
            Result.success()
        } catch (e: IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.success()
        } catch (e: Exception) {
            Result.success() // e.g. the sheet was unshared; the app shows the problem when opened
        }
    }
}
