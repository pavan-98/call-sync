package com.callsync.app.appcalls

import com.callsync.app.data.CallTypes
import java.util.Locale

/**
 * What one notification of a calling app shows, as far as it matters for calls. Plain Kotlin, so
 * recognising calls is tested on the JVM; made from the real notification in [WhatsAppCallListener].
 */
data class CallNote(
    /** Android's key of the notification. */
    val key: String,
    /** The app as written in the sheet's App column, e.g. "WhatsApp". */
    val app: String,
    val title: String = "",
    val text: String = "",
    /** The caller named by Android's call notification style (Android 12 and later), or "". */
    val person: String = "",
    /** Notification.category, e.g. "call" or "msg". */
    val category: String = "",
    /** Notification.EXTRA_CALL_TYPE: 1 = ringing, 2 = going on, 3 = screened; 0 = not said. */
    val callType: Int = 0,
    val video: Boolean = false,
    /** It counts up the call's length, from [since]. */
    val timer: Boolean = false,
    val since: Long = 0L,
    val ongoing: Boolean = false,
    /** It opens over the lock screen, as only a ringing call does. */
    val fullScreen: Boolean = false,
)

/** A finished call. [name] is as the app shows the person: a contact's name, or a number. */
data class AppCall(
    val app: String,
    val video: Boolean,
    val start: Long,
    /** One of [CallTypes]. */
    val type: Int,
    val durationSec: Long,
    val name: String,
) {
    /** The App column: "WhatsApp" or "WhatsApp video". */
    val label: String get() = if (video) "$app video" else app
}

/** What a notification says about a call. English texts are used where Android's own fields don't say it. */
enum class CallState {
    RINGING, DIALING, ACTIVE, MISSED;

    companion object {
        private val MISSED_TEXT = Regex("""missed (group )?(voice |video )?call( (at|from) .*)?""")
        private val INCOMING_TEXT = Regex("""incoming (group )?(voice |video )?call.*""")
        private val ONGOING_TEXT = Regex("""ongoing (group )?(voice |video )?call.*""")
        private val DIALING_TEXT = Regex("""(outgoing (group )?(voice |video )?call.*|(calling|ringing|connecting)\W*)""")

        /** Null when [note] isn't about a call. */
        fun of(note: CallNote): CallState? {
            if (note.category == "msg") return null // a chat: its text can be anything, even "Missed call"
            val texts = listOf(note.title, note.text).map { CallText.clean(it).lowercase(Locale.ROOT) }
            fun says(r: Regex) = texts.any { r.matches(it) }
            if (says(MISSED_TEXT)) return MISSED
            val live = note.ongoing || note.fullScreen
            val call = note.callType > 0 || (live && (note.category == "call" || says(INCOMING_TEXT) || says(ONGOING_TEXT)))
            return when {
                !call -> null
                note.callType == 1 || note.callType == 3 -> RINGING
                note.timer || says(ONGOING_TEXT) -> ACTIVE
                says(INCOMING_TEXT) || (note.fullScreen && note.callType == 0) -> RINGING
                else -> DIALING
            }
        }

        /** Whether [text] is one of the texts above instead of a person. */
        fun isStateText(text: String): Boolean = CallText.clean(text).lowercase(Locale.ROOT).let { t ->
            listOf(MISSED_TEXT, INCOMING_TEXT, ONGOING_TEXT, DIALING_TEXT).any { it.matches(t) }
        }
    }
}

object CallText {
    /** Invisible marks WhatsApp puts around names and numbers to keep their writing direction. */
    private val MARKS = Regex("[\u200B-\u200F\u202A-\u202E\u2060-\u2069\uFEFF]")
    private val WORDS = setOf(
        "incoming", "outgoing", "ongoing", "missed", "voice", "video", "group", "call", "calls", "calling", "ringing",
        "connecting", "reconnecting", "connected", "answered", "declined", "ended", "busy", "hold", "on", "tap", "to", "return", "join", "whatsapp",
    )

    fun clean(s: String): String = s.replace(MARKS, "").replace('\u00A0', ' ').trim()

    /** [name] if it is a phone number, e.g. "+91 98765 43210" (WhatsApp shows it for people not in the contacts). */
    fun asNumber(name: String): String? =
        name.takeIf { n -> n.count { it.isDigit() } >= 7 && n.all { it.isDigit() || it in "+-() ." } }

    /** [text] for the log: only words that describe calls are kept, so no name or number gets in. */
    fun forLog(text: String): String = clean(text).split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ") { word ->
        val bare = word.lowercase(Locale.ROOT).trim { !it.isLetterOrDigit() }
        if (bare in WORDS) bare else "*"
    }.ifEmpty { "(empty)" }
}

/**
 * Follows a calling app's notifications and tells which calls there were. A call is over once all its
 * notifications have been gone for [SETTLE_MS]: WhatsApp replaces the ringing notification with the one of
 * the running call, so for a moment there can be none.
 *
 * - First seen ringing: incoming; missed if it never got past ringing.
 * - First seen otherwise: outgoing; no duration if nobody answered.
 */
class AppCallTracker {
    private class Call(val app: String, val start: Long, val incoming: Boolean) {
        var name = ""
        var video = false
        val keys = HashSet<String>()
        var answeredAt = 0L
        /** When its last notification went away; 0 while it has one. */
        var goneAt = 0L
        /** Another call that rings meanwhile and took over the notification (call waiting). */
        var behind: Call? = null
    }

    private val calls = ArrayList<Call>()

    /** Whether a call is going on (or just ended and isn't settled yet). */
    val busy: Boolean get() = calls.isNotEmpty()

    /** A notification appeared or changed. Returns a missed call that only this notification tells about. */
    fun posted(note: CallNote, now: Long): AppCall? {
        val state = CallState.of(note)
        if (state == null) {
            removed(note.key, now)
            return null
        }
        val name = personOf(note)
        if (state == CallState.MISSED) {
            // The call rang on this phone: it is recorded once its own notifications are gone.
            if (calls.any { it.incoming && it.answeredAt == 0L && same(it.name, name) }) return null
            val at = if (note.since in (now - DAY_MS)..now) note.since else now
            return AppCall(note.app, isVideo(note), at, CallTypes.MISSED, 0, name)
        }

        val call = find(note, state, name) ?: start(note, state, name, now)
        calls.forEach { if (it !== call && it.keys.remove(note.key) && it.keys.isEmpty()) wait(it, call, now) }
        call.keys += note.key
        call.goneAt = 0L
        call.behind = null
        if (call.name.isEmpty()) call.name = name
        call.video = call.video || isVideo(note)
        // An incoming call that stops ringing without going away was answered.
        val answered = state == CallState.ACTIVE || (state == CallState.DIALING && call.incoming)
        if (answered && call.answeredAt == 0L) {
            val timed = note.timer && note.since in (call.start - SETTLE_MS)..now
            call.answeredAt = if (timed) note.since else now
            // Answering a second call ends the first one.
            release(call, now)
        }
        return null
    }

    /** A notification went away. The call it belonged to is over unless another appears soon (see [settle]). */
    fun removed(key: String, now: Long) {
        calls.forEach { if (it.keys.remove(key) && it.keys.isEmpty()) it.goneAt = now }
    }

    /** After (re)connecting to Android: forget notifications that went away unseen. */
    fun keepOnly(keys: Set<String>, now: Long) {
        calls.flatMap { it.keys }.filter { it !in keys }.forEach { removed(it, now) }
    }

    /** The calls that are over by now, to be called [SETTLE_MS] after [removed]. */
    fun settle(now: Long): List<AppCall> {
        val done = ArrayList<AppCall>()
        // Repeated, as a call waiting behind another starts to settle when that one is done.
        while (true) {
            val call = calls.firstOrNull { it.goneAt > 0 && now - it.goneAt >= SETTLE_MS } ?: return done
            calls -= call
            release(call, call.goneAt)
            done += AppCall(
                app = call.app,
                video = call.video,
                start = call.start,
                type = if (!call.incoming) CallTypes.OUTGOING else if (call.answeredAt > 0) CallTypes.INCOMING else CallTypes.MISSED,
                durationSec = if (call.answeredAt > 0) ((call.goneAt - call.answeredAt) / 1000).coerceAtLeast(0) else 0,
                name = call.name,
            )
        }
    }

    private fun find(note: CallNote, state: CallState, name: String): Call? {
        // Dialling right after an answered call ended is a new call, not the old one going on.
        val mine = calls.filter { it.app == note.app && !(state == CallState.DIALING && it.answeredAt > 0 && it.goneAt > 0) }
        mine.firstOrNull { note.key in it.keys && same(it.name, name) }?.let { return it }
        // The person in a running call's notification can change (someone joins the call); a ringing one is another call.
        if (state != CallState.RINGING) {
            mine.firstOrNull { same(it.name, name) }?.let { return it }
            mine.firstOrNull { note.key in it.keys }?.let { return it }
            return null
        }
        return mine.firstOrNull { it.answeredAt == 0L && it.incoming && same(it.name, name) }
    }

    private fun start(note: CallNote, state: CallState, name: String, now: Long): Call {
        // Seen for the first time while already running: its timer says when it began.
        val at = if (state == CallState.ACTIVE && note.timer && note.since in (now - DAY_MS)..now) note.since else now
        return Call(note.app, at, incoming = state == CallState.RINGING).also { it.name = name; calls += it }
    }

    /** [call]'s notification now shows [other]: it goes on behind it if [other] is only ringing, else it is over. */
    private fun wait(call: Call, other: Call, now: Long) {
        if (call.answeredAt > 0 && other.answeredAt == 0L) call.behind = other else call.goneAt = now
    }

    private fun release(other: Call, now: Long) {
        calls.forEach { if (it.behind === other) { it.behind = null; it.goneAt = now } }
    }

    private fun personOf(note: CallNote): String =
        listOf(note.person, note.title, note.text).map(CallText::clean)
            .firstOrNull { it.isNotEmpty() && it != note.app && it != "WhatsApp" && !CallState.isStateText(it) }.orEmpty()

    private fun isVideo(note: CallNote) =
        note.video || listOf(note.title, note.text).any { CallState.isStateText(it) && it.contains("video", ignoreCase = true) }

    /** An empty name can be anyone: a notification that doesn't say who it is about. */
    private fun same(a: String, b: String) = a.isEmpty() || b.isEmpty() || a == b

    companion object {
        const val SETTLE_MS = 3_000L
        private const val DAY_MS = 86_400_000L
    }
}
