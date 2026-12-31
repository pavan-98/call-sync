package com.callsync.app.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.callsync.app.R
import com.callsync.app.data.AlertMode
import com.callsync.app.data.Settings
import com.callsync.app.remote.RemoteCall
import com.callsync.app.remote.RemoteMessage
import com.callsync.app.remote.RemoteCall.Kind
import com.callsync.app.ui.Actions
import com.callsync.app.ui.MainActivity
import org.json.JSONObject
import java.time.LocalDate

/** Receiver: notifications about new calls and text messages found by the background check. */
object Alerts {
    private const val CHANNEL = "new_calls"
    private const val NOTIFICATION_ID = 1001
    private const val MESSAGE_CHANNEL = "new_messages"
    private const val MESSAGE_NOTIFICATION_ID = 1002
    private const val MESSAGE_KIND = "MESSAGE"
    private const val MAX_KEPT = 50

    /**
     * One call in the notification. Kept in [Settings.pendingAlerts] until the app is opened.
     * [source] is the phone's name when the receiver follows more than one phone, else empty.
     */
    data class Entry(
        val title: String,
        val number: String,
        val kind: String,
        val time: String,
        val contactKey: String,
        val source: String = "",
        val sourceId: String = "",
        /** A message's text; empty for calls. */
        val text: String = "",
        /** The app a call was made with, e.g. "WhatsApp"; empty for phone calls. */
        val app: String = "",
    ) {
        fun toJson(): String = JSONObject()
            .put("title", title).put("number", number).put("kind", kind).put("time", time).put("key", contactKey)
            .put("source", source).put("sourceId", sourceId).put("text", text).put("app", app)
            .toString()

        /** "Today, 10:42 · +91 98765 43210 · Shop": when, the number if the title is a name, and the phone. */
        val detail: String
            get() = listOf(time, number.takeIf { it != title }, source.ifEmpty { null }).filterNotNull().joinToString(" · ")

        /** One line of the list in a notification about several calls. */
        val line: String
            get() = listOf(title, app.ifEmpty { null }, time, source.ifEmpty { null }).filterNotNull().joinToString(" · ")

        companion object {
            // Entries saved by 1.4 have no source: they read as from the only phone.
            fun fromJson(json: String): Entry? = runCatching {
                val o = JSONObject(json)
                Entry(
                    o.getString("title"), o.getString("number"), o.getString("kind"), o.getString("time"), o.getString("key"),
                    o.optString("source", ""), o.optString("sourceId", ""), o.optString("text", ""), o.optString("app", ""),
                )
            }.getOrNull()

            fun of(call: RemoteCall, timeText: String, source: String = "") =
                Entry(call.title, call.number, call.kind.name, timeText, call.contactKey, source, call.phoneId, app = call.app)

            fun of(message: RemoteMessage, timeText: String, source: String = "") =
                Entry(message.title, message.number, MESSAGE_KIND, timeText, message.contactKey, source, message.phoneId, message.text)
        }
    }

    /**
     * Which of the newly downloaded calls to announce: by [mode], and only recent ones (today and
     * yesterday), so a sheet that gets old calls added later doesn't set off a pile of notifications.
     */
    fun worthAlerting(added: List<RemoteCall>, mode: AlertMode, today: LocalDate = LocalDate.now()): List<RemoteCall> =
        added.filter { call ->
            val recent = call.date == null || !call.date.isBefore(today.minusDays(1))
            val wanted = when (mode) {
                AlertMode.OFF -> false
                AlertMode.ALL -> true
                AlertMode.MISSED -> call.kind == Kind.MISSED || call.kind == Kind.REJECTED
            }
            recent && wanted
        }

    /** Which new messages to announce: received ones from today and yesterday, when [enabled]. */
    fun worthAlertingMessages(added: List<RemoteMessage>, enabled: Boolean, today: LocalDate = LocalDate.now()): List<RemoteMessage> =
        if (!enabled) emptyList()
        else added.filter { m -> !m.sent && (m.date == null || !m.date.isBefore(today.minusDays(1))) }

    /** Title of a message notification, e.g. "Priya Nair" or "3 new messages". */
    fun messageTitle(entries: List<Entry>): String =
        if (entries.size == 1) entries.first().title else "${entries.size} new messages"

    /** Title of the notification, e.g. "Missed call · Priya Nair" or "3 missed calls". */
    fun title(entries: List<Entry>): String {
        val allMissed = entries.all { it.kind == Kind.MISSED.name || it.kind == Kind.REJECTED.name }
        return when {
            entries.size == 1 -> {
                val call = if (entries.first().app.isEmpty()) "call" else entries.first().app + " call"
                (if (allMissed) "Missed " else "New ") + call + " · " + entries.first().title
            }
            allMissed -> "${entries.size} missed calls"
            else -> "${entries.size} new calls"
        }
    }

    fun canNotify(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /**
     * Adds [calls] to the calls not seen yet and shows them in one notification. [sourceLabel] names
     * the phone a call came from (empty when the receiver follows only one phone).
     */
    fun notify(context: Context, calls: List<RemoteCall>, timeText: (RemoteCall) -> String, sourceLabel: (RemoteCall) -> String = { "" }) {
        if (calls.isEmpty()) return
        val settings = Settings(context)
        val entries = (calls.map { Entry.of(it, timeText(it), sourceLabel(it)) } + settings.pendingAlerts.mapNotNull(Entry::fromJson))
            .take(MAX_KEPT)
        settings.pendingAlerts = entries.map { it.toJson() }
        if (!canNotify(context)) return
        createChannels(context)

        val first = entries.first()
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF2F5BEA.toInt())
            .setContentTitle(title(entries))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setNumber(entries.size)
        if (entries.size == 1) {
            builder.setContentText(first.detail)
                .setContentIntent(openApp(context, first.contactKey))
            if (first.number.count { it.isDigit() } >= 3) {
                builder.addAction(0, "Call back", PendingIntent.getActivity(
                    context, 1,
                    Intent(
                        if (settings.directCall && Actions.canCallDirectly(context)) Intent.ACTION_CALL else Intent.ACTION_DIAL,
                        Uri.parse("tel:" + Uri.encode(first.number)),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ))
            }
        } else {
            val style = NotificationCompat.InboxStyle()
            entries.take(6).forEach { style.addLine(it.line) }
            if (entries.size > 6) style.setSummaryText("+${entries.size - 6} more")
            builder.setContentText(entries.take(3).joinToString(", ") { it.title })
                .setStyle(style)
                .setContentIntent(openApp(context, null))
        }
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            // Permission taken away in the meantime; the calls stay listed in the app.
        }
    }

    /** Adds [messages] to the messages not seen yet and shows them in one notification. */
    fun notifyMessages(
        context: Context,
        messages: List<RemoteMessage>,
        timeText: (RemoteMessage) -> String,
        sourceLabel: (RemoteMessage) -> String = { "" },
    ) {
        if (messages.isEmpty()) return
        val settings = Settings(context)
        val entries = (messages.map { Entry.of(it, timeText(it), sourceLabel(it)) } + settings.pendingMessageAlerts.mapNotNull(Entry::fromJson))
            .take(MAX_KEPT)
        settings.pendingMessageAlerts = entries.map { it.toJson() }
        if (!canNotify(context)) return
        createChannels(context)

        val first = entries.first()
        val builder = NotificationCompat.Builder(context, MESSAGE_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF2F5BEA.toInt())
            .setContentTitle(messageTitle(entries))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setNumber(entries.size)
        if (entries.size == 1) {
            val detail = listOf(first.time, first.source.ifEmpty { null }).filterNotNull().joinToString(" · ")
            builder.setContentText(first.text)
                .setSubText(detail)
                .setStyle(NotificationCompat.BigTextStyle().bigText(first.text))
                .setContentIntent(openApp(context, first.contactKey, messages = true))
            if (first.number.count { it.isDigit() } >= 3) {
                builder.addAction(0, "Reply", PendingIntent.getActivity(
                    context, 4,
                    Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(first.number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ))
            }
        } else {
            val style = NotificationCompat.InboxStyle()
            entries.take(6).forEach { style.addLine("${it.title}: ${it.text}") }
            if (entries.size > 6) style.setSummaryText("+${entries.size - 6} more")
            builder.setContentText(entries.take(3).joinToString(", ") { it.title })
                .setStyle(style)
                .setContentIntent(openApp(context, null, messages = true))
        }
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        try {
            NotificationManagerCompat.from(context).notify(MESSAGE_NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            // Permission taken away in the meantime; the messages stay listed in the app.
        }
    }

    /** The user has seen the messages: forget the announced ones and remove their notification. */
    fun clearMessages(context: Context) {
        val settings = Settings(context)
        if (settings.pendingMessageAlerts.isNotEmpty()) settings.pendingMessageAlerts = emptyList()
        NotificationManagerCompat.from(context).cancel(MESSAGE_NOTIFICATION_ID)
    }

    /** The user has seen the call log: forget the announced calls and remove the notification. */
    fun clear(context: Context) {
        val settings = Settings(context)
        if (settings.pendingAlerts.isNotEmpty()) settings.pendingAlerts = emptyList()
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private fun openApp(context: Context, contactKey: String?, messages: Boolean = false): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (contactKey != null) intent.putExtra(MainActivity.EXTRA_CONTACT, contactKey)
        if (messages) intent.putExtra(MainActivity.EXTRA_MESSAGES, true)
        val code = (if (contactKey == null) 2 else 3) + if (messages) 10 else 0
        return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun createChannels(context: Context) {
        val calls = NotificationChannel(CHANNEL, "New calls", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Missed or new calls from the shared sheet"
        }
        val messages = NotificationChannel(MESSAGE_CHANNEL, "New messages", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Text messages received by the host phones"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(calls, messages))
    }
}
