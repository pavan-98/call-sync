package com.callsync.app.sync

import android.content.Context
import android.provider.CallLog
import android.provider.Telephony
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.callsync.app.data.AlertMode
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.data.SmsReader
import com.callsync.app.data.UploadInterval
import com.callsync.app.diag.AppLog
import com.callsync.app.remote.ReceiverWorker
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Background work for both roles. Everything is re-created from [Settings], so it is safe to call often. */
object SyncScheduler {
    private const val LEGACY_DAILY = "daily-call-sync"
    const val HOST_UPLOAD = "host-upload"
    private const val HOST_AFTER_CALL = "host-after-call"
    const val RECEIVER_CHECK = "receiver-check"
    private const val HOST_MESSAGES = "host-messages"
    private const val HOST_NEW_SMS = "host-new-sms"
    private const val HOST_APP_CALL = "host-app-call"

    /**
     * Schedules the work this phone's role needs and cancels the rest. With [replace] = false existing
     * schedules are kept (app start); true re-creates them (after a settings change).
     */
    fun schedule(context: Context, replace: Boolean) {
        val settings = Settings(context)
        val wm = WorkManager.getInstance(context)
        if (replace) AppLog.i(AppLog.WORK, "Background work set up again after a settings change")
        wm.cancelUniqueWork(LEGACY_DAILY)

        val host = settings.role == Role.HOST && settings.autoSync
        if (host) scheduleUpload(wm, settings, replace) else wm.cancelUniqueWork(HOST_UPLOAD)
        if (host && settings.uploadAfterCall) watchCallLog(context, replace) else wm.cancelUniqueWork(HOST_AFTER_CALL)
        // Messages are sent as soon as they arrive or are sent, whenever they are turned on.
        if (watchesMessages(context)) watchMessages(context, replace) else wm.cancelUniqueWork(HOST_MESSAGES)

        // The background check exists for the notifications; with them off the list updates when the app opens.
        val receiver = settings.role == Role.RECEIVER && (settings.receiverSources.isNotEmpty() || settings.legacySheet != null) &&
            (settings.alertMode != AlertMode.OFF || settings.messageAlerts)
        if (receiver) scheduleCheck(wm, settings, replace) else wm.cancelUniqueWork(RECEIVER_CHECK)
    }

    /** What Android's scheduler has queued for each kind of background work (for the diagnostic log). Waits for its answer. */
    fun queued(context: Context): Map<String, List<WorkInfo>> {
        val wm = WorkManager.getInstance(context)
        return listOf(HOST_UPLOAD, HOST_AFTER_CALL, HOST_MESSAGES, HOST_NEW_SMS, HOST_APP_CALL, RECEIVER_CHECK)
            .associateWith { wm.getWorkInfosForUniqueWork(it).get(10, TimeUnit.SECONDS) }
    }

    private fun scheduleUpload(wm: WorkManager, settings: Settings, replace: Boolean) {
        val interval = settings.uploadInterval
        val request = when (val minutes = interval.minutes) {
            null -> PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayUntil(settings.syncHour, settings.syncMinute).toMillis(), TimeUnit.MILLISECONDS)
            else -> PeriodicWorkRequestBuilder<SyncWorker>(minutes.toLong(), TimeUnit.MINUTES)
        }
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(HOST_UPLOAD, policy(replace), request)
    }

    /**
     * Runs a sync shortly after the call log changes (a call ended). Android only reports one change per
     * request, so [CallLogWorker] queues the next one each time it runs.
     */
    private fun watchCallLog(context: Context, replace: Boolean) = WorkManager.getInstance(context).enqueueUniqueWork(
        HOST_AFTER_CALL,
        if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
        callLogRequest(),
    )

    /** Queues the next watch to start when the current one finishes; called from inside [CallLogWorker]. */
    fun rewatchCallLog(context: Context) = WorkManager.getInstance(context)
        .enqueueUniqueWork(HOST_AFTER_CALL, ExistingWorkPolicy.APPEND_OR_REPLACE, callLogRequest())

    private fun callLogRequest() = OneTimeWorkRequestBuilder<CallLogWorker>()
        .setConstraints(
            Constraints.Builder()
                .addContentUriTrigger(CallLog.Calls.CONTENT_URI, true)
                // Wait for the log to settle (a call adds its row when it ends), then go within two minutes.
                .setTriggerContentUpdateDelay(Duration.ofSeconds(20))
                .setTriggerContentMaxDelay(Duration.ofMinutes(2))
                .build(),
        )
        .build()

    /** Whether new text messages are uploaded straight away. */
    fun watchesMessages(context: Context): Boolean {
        val settings = Settings(context)
        return settings.role == Role.HOST && settings.autoSync && settings.syncMessages &&
            settings.sheetsUrl.isNotEmpty() && SmsReader.hasPermission(context)
    }

    /**
     * Runs a sync a few seconds after the messages database changes (a message arrived or was sent).
     * Like the call log watch, [MessageWorker] queues the next one each time it runs.
     */
    private fun watchMessages(context: Context, replace: Boolean) = WorkManager.getInstance(context).enqueueUniqueWork(
        HOST_MESSAGES,
        if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
        messagesRequest(),
    )

    fun rewatchMessages(context: Context) = WorkManager.getInstance(context)
        .enqueueUniqueWork(HOST_MESSAGES, ExistingWorkPolicy.APPEND_OR_REPLACE, messagesRequest())

    private fun messagesRequest() = OneTimeWorkRequestBuilder<MessageWorker>()
        .setConstraints(
            Constraints.Builder()
                .addContentUriTrigger(Telephony.Sms.CONTENT_URI, true)
                .addContentUriTrigger(Telephony.MmsSms.CONTENT_URI, true)
                .setTriggerContentUpdateDelay(Duration.ofSeconds(5))
                .setTriggerContentMaxDelay(Duration.ofSeconds(30))
                .build(),
        )
        .build()

    /**
     * A message just arrived (see [SmsReceiver]): sync in a few seconds, once the messaging app has
     * saved it. Several messages in a row lead to one sync.
     */
    fun syncSoon(context: Context) {
        if (!watchesMessages(context)) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            HOST_NEW_SMS,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<SyncWorker>()
                .setInitialDelay(Duration.ofSeconds(8))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build(),
        )
    }

    /** A WhatsApp call was recorded: sync in a few seconds, like after a phone call. */
    fun syncAppCalls(context: Context) {
        val settings = Settings(context)
        if (settings.role != Role.HOST || !settings.autoSync || !settings.uploadAfterCall) return
        val network = if (settings.sheetsUrl.isEmpty()) NetworkType.NOT_REQUIRED else NetworkType.CONNECTED
        WorkManager.getInstance(context).enqueueUniqueWork(
            HOST_APP_CALL,
            // Replaces a sync still waiting to run or to try again; everything not uploaded yet is sent anyway.
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>()
                .setInitialDelay(Duration.ofSeconds(5))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build(),
        )
    }

    private fun scheduleCheck(wm: WorkManager, settings: Settings, replace: Boolean) {
        val request = PeriodicWorkRequestBuilder<ReceiverWorker>(settings.checkInterval.minutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(RECEIVER_CHECK, policy(replace), request)
    }

    private fun policy(replace: Boolean) =
        if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP

    fun delayUntil(hour: Int, minute: Int, now: ZonedDateTime = ZonedDateTime.now()): Duration {
        var next = now.with(LocalTime.of(hour, minute)).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    /** Text for the host screen, e.g. "Every 30 minutes and after each call". */
    fun describe(interval: UploadInterval, afterCall: Boolean, hour: Int, minute: Int): String {
        val base = interval.minutes?.let { interval.label } ?: String.format(java.util.Locale.US, "Once a day at %02d:%02d", hour, minute)
        return if (afterCall) "$base and after each call" else base
    }
}
