package com.callsync.app.remote

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.callsync.app.data.Phones
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.diag.AppLog
import com.callsync.app.notify.Alerts
import com.callsync.app.ui.dayLabel
import com.callsync.app.ui.timeLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Receiver: checks the sheets in the background and announces new calls and messages. */
class ReceiverWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = Settings(applicationContext)
        if (settings.role != Role.RECEIVER) return@withContext Result.success()
        val repo = ReceiverRepository(applicationContext)
        val sources = repo.sources
        if (sources.isEmpty()) return@withContext Result.success()
        AppLog.i(AppLog.WORK, "Background check started, attempt ${runAttemptCount + 1}")
        val outcomes = repo.refreshAll()
        val added = outcomes.flatMap { it.refresh?.added.orEmpty() }
        val alert = Alerts.worthAlerting(added, settings.alertMode)
        // Name the phone only when there is more than one to tell apart.
        val phones = Phones.of(repo.sources)
        val labels = if (phones.size > 1) phones.associate { it.id to it.label } else emptyMap()
        Alerts.notify(
            applicationContext, alert,
            timeText = { call -> dayLabel(call.date, call.dateText) + ", " + timeLabel(applicationContext, call) },
            sourceLabel = { call -> labels[call.phoneId].orEmpty() },
        )
        val addedMessages = outcomes.flatMap { it.refresh?.addedMessages.orEmpty() }
        Alerts.notifyMessages(
            applicationContext, Alerts.worthAlertingMessages(addedMessages, settings.messageAlerts),
            timeText = { m -> dayLabel(m.date, m.dateText) + ", " + timeLabel(applicationContext, m.asCall()) },
            sourceLabel = { m -> labels[m.phoneId].orEmpty() },
        )
        AppLog.i(
            AppLog.WORK,
            "Background check done: ${added.size} new calls (${alert.size} announced), ${addedMessages.size} new messages, " +
                "notifications ${if (Alerts.canNotify(applicationContext)) "allowed" else "blocked by Android"}, " +
                "${outcomes.count { it.error != null }} of ${outcomes.size} sheets failed",
        )
        // No connection for any phone: try again soon. Other problems (e.g. a sheet that was
        // unshared) are shown when the app is opened.
        val offline = outcomes.all { it.error is IOException }
        if (offline && runAttemptCount < 2) Result.retry() else Result.success()
    }
}
