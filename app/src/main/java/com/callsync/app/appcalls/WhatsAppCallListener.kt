package com.callsync.app.appcalls

import android.app.Notification
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.callsync.app.data.CallDatabase
import com.callsync.app.data.CallRecord
import com.callsync.app.data.CallTypes
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.diag.AppLog
import com.callsync.app.sync.SyncScheduler

/**
 * Host: records WhatsApp calls. WhatsApp doesn't share its call history, but it shows a notification
 * for every call; [AppCallTracker] makes calls out of them. Android runs this once the user allows
 * notification access. Notifications of every other app are ignored, and so are WhatsApp's messages.
 */
class WhatsAppCallListener : NotificationListenerService() {
    private val tracker = AppCallTracker()
    private lateinit var settings: Settings
    /** Everything runs on one thread of its own: it reads the database and contacts. */
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    /** What was last logged for each notification: a running call's is updated all the time. */
    private val logged = HashMap<String, String>()

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        thread = HandlerThread("whatsapp-calls").apply { start() }
        handler = Handler(thread.looper)
    }

    override fun onDestroy() {
        // Calls that ended just now are saved without waiting any longer.
        handler.post { tracker.settle(System.currentTimeMillis() + AppCallTracker.SETTLE_MS).forEach { store(this, it) } }
        thread.quitSafely()
        super.onDestroy()
    }

    override fun onListenerConnected() {
        settings.notificationsConnectedAt = System.currentTimeMillis()
        if (!wanted(settings)) return
        AppLog.i(AppLog.WORK, "Connected to the notifications, to record WhatsApp calls")
        // A call may be going on already, or have ended while disconnected.
        val now = runCatching { activeNotifications }.getOrNull().orEmpty().filter { it.packageName in APPS }
        handler.post {
            tracker.keepOnly(now.mapTo(HashSet()) { it.key }, System.currentTimeMillis())
            // Missed calls still showing were recorded when they came in.
            now.mapNotNull(::noteOf).filter { CallState.of(it) != CallState.MISSED }.forEach(::posted)
            settleSoon()
        }
    }

    override fun onListenerDisconnected() {
        if (wanted(settings)) AppLog.w(AppLog.WORK, "Disconnected from the notifications: WhatsApp calls aren't recorded until Android connects again")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in APPS || !wanted(settings)) return
        val note = noteOf(sbn) ?: return
        handler.post { posted(note) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName !in APPS) return
        val key = sbn.key
        handler.post {
            logged.remove(key)
            tracker.removed(key, System.currentTimeMillis())
            settleSoon()
        }
    }

    private fun posted(note: CallNote) {
        val now = System.currentTimeMillis()
        log(note)
        val missed = tracker.posted(note, now)
        if (missed != null) store(this, missed, onlyIfNew = true)
        settleSoon()
    }

    private fun settleSoon() {
        if (!tracker.busy) return
        handler.postDelayed({
            tracker.settle(System.currentTimeMillis()).forEach { store(this, it) }
        }, AppCallTracker.SETTLE_MS + 100)
    }

    /** What a call notification looked like, without the person, to see why a call was missed or wrong. */
    private fun log(note: CallNote) {
        val state = CallState.of(note)
        if (state == null && note.category != "call") return
        val line = "${state?.name?.lowercase() ?: "not a call"}: category ${note.category.ifEmpty { "none" }}, call type ${note.callType}, " +
            "timer ${note.timer}, ongoing ${note.ongoing}, full screen ${note.fullScreen}, video ${note.video}, " +
            "title \"${CallText.forLog(note.title)}\", text \"${CallText.forLog(note.text)}\""
        if (logged.put(note.key, line) != line) AppLog.i(AppLog.HOST, "${note.app} notification, $line")
    }

    companion object {
        /** The apps followed, and their name in the sheet. */
        val APPS = mapOf("com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business")

        /** A missed-call notification this close to a missed call from the same person is about that call. */
        private const val SAME_MISSED_MS = 150_000L

        fun component(context: Context) = ComponentName(context, WhatsAppCallListener::class.java)

        /** Whether the user allowed notification access. */
        fun allowed(context: Context): Boolean = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        private fun wanted(settings: Settings) = settings.role == Role.HOST && settings.syncWhatsAppCalls

        /** What the tracker needs from a notification; null for apps that aren't followed and summaries without a call. */
        @Suppress("DEPRECATION") // the typed getters need Android 13
        fun noteOf(sbn: StatusBarNotification): CallNote? {
            val app = APPS[sbn.packageName] ?: return null
            val n = sbn.notification
            val extras: Bundle = n.extras ?: Bundle.EMPTY
            fun text(name: String) = extras.getCharSequence(name)?.toString().orEmpty()
            return CallNote(
                key = sbn.key,
                app = app,
                title = text(Notification.EXTRA_TITLE),
                text = text(Notification.EXTRA_TEXT),
                // Notification.EXTRA_CALL_*: named only in Android 12 and later.
                person = if (Build.VERSION.SDK_INT >= 28) (extras.getParcelable("android.callPerson") as? Person)?.name?.toString().orEmpty() else "",
                category = n.category.orEmpty(),
                callType = extras.getInt("android.callType", 0),
                video = extras.getBoolean("android.callIsVideo", false),
                timer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false),
                since = n.`when`,
                ongoing = n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0,
                fullScreen = n.fullScreenIntent != null,
            )
        }

        /** Saves [call] and has it uploaded; with [onlyIfNew], not if the same missed call is stored already. */
        fun store(context: Context, call: AppCall, onlyIfNew: Boolean = false) {
            try {
                val shown = CallText.asNumber(call.name)
                val number = shown ?: AppCallNumbers.find(context, call.name) ?: AppCallNumbers.UNKNOWN
                val name = if (shown == null) call.name else ""
                val db = CallDatabase.get(context)
                if (onlyIfNew && db.hasMissedAppCall(call.start, number, name, SAME_MISSED_MS)) return
                val added = db.insertAll(listOf(CallRecord(call.start, number, name, call.type, call.durationSec, call.label)))
                AppLog.i(
                    AppLog.HOST,
                    "${call.label} call recorded: ${CallTypes.label(call.type).lowercase()}, ${call.durationSec} s, " +
                        "number ${if (number == AppCallNumbers.UNKNOWN) "not known" else "known"}" + if (added == 0) ", stored before" else "",
                )
                if (added > 0) SyncScheduler.syncAppCalls(context)
            } catch (e: Exception) {
                AppLog.e(AppLog.HOST, "A ${call.label} call couldn't be recorded", e)
            }
        }
    }
}
