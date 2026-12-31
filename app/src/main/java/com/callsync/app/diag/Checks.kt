package com.callsync.app.diag

import com.callsync.app.remote.RemoteCall
import com.callsync.app.remote.RemoteMessage
import java.time.LocalDate

/**
 * Turns what is known about this phone into plain sentences about what looks wrong. They are the first
 * thing in the saved log, and shown when it is saved. Plain Kotlin, so every check is tested on the JVM.
 *
 * Each covers a way in which calls can stop arriving without the app showing an error.
 */
object Checks {
    private const val HOUR = 3_600_000L
    private const val OLD_VERSIONS = "Phones with Call Sync 1.6.1 or older skip new calls and messages because of it: update them."

    /** What the script answered while the log was being saved: its [reply], or what went wrong. */
    data class ScriptAnswer(val ok: Boolean, val error: String = "", val callRows: Int? = null)

    data class Host(
        val now: Long,
        val callLogAllowed: Boolean,
        val sheetsUrl: String,
        val autoSync: Boolean,
        /** Hours between two automatic uploads. */
        val uploadEveryHours: Long,
        val lastSyncAt: Long,
        val lastSyncOk: Boolean,
        val lastSyncMessage: String,
        /** The newest call in Android's own call log, not counting ones dated in the future; null if it is empty. */
        val newestInCallLog: Long?,
        /** The same for the calls Call Sync has stored. */
        val newestStored: Long,
        /** Stored calls and messages dated in the future. */
        val futureCalls: Int,
        val futureMessages: Int,
        val storedCalls: Int,
        val pendingCalls: Int,
        val messagesOn: Boolean,
        val smsAllowed: Boolean,
        val pendingMessages: Int,
        /** Null when it wasn't asked (no URL). */
        val script: ScriptAnswer?,
        val backgroundRestricted: Boolean,
        val uploadQueued: Boolean,
        /** Recording WhatsApp calls is turned on; Android allows it; and the calls that wait for a newer script. */
        val whatsAppOn: Boolean = false,
        val notificationsAllowed: Boolean = true,
        val appCallsWaitForScript: Int = 0,
    )

    fun host(s: Host): List<String> = buildList {
        if (!s.callLogAllowed) add("Call Sync isn't allowed to read the call log, so no new calls are recorded.")
        val url = s.sheetsUrl.substringBefore('?')
        when {
            s.sheetsUrl.isEmpty() ->
                add("No Google Sheets URL is set on this phone. Syncs only update the file on this phone; nothing reaches receivers.")
            url.contains("docs.google.com") ->
                add("The Google Sheets URL is the sheet's own link. It has to be the script's web app URL, which ends in /exec.")
            !url.endsWith("/exec") -> add("The Google Sheets URL doesn't end in /exec, so it isn't the script's published web app.")
        }
        if (s.script != null && !s.script.ok) add("The Google Sheets script didn't answer properly: ${s.script.error}")
        if (s.futureCalls > 0) add("${count(s.futureCalls, "stored call")} dated in the future: this phone's clock was wrong once. $OLD_VERSIONS")
        if (s.messagesOn && s.futureMessages > 0) {
            add("${count(s.futureMessages, "stored message")} dated in the future: this phone's clock was wrong once. $OLD_VERSIONS")
        }
        if (s.newestInCallLog != null && s.newestInCallLog > s.newestStored) {
            add("The newest call in the phone's call log hasn't been read by Call Sync yet: no sync has run since that call.")
        }
        if (s.sheetsUrl.isNotEmpty()) {
            if (s.pendingCalls > 0) add("${count(s.pendingCalls, "call")} waiting to be uploaded.")
            if (s.messagesOn && s.pendingMessages > 0) add("${count(s.pendingMessages, "message")} waiting to be uploaded.")
            val uploaded = s.storedCalls - s.pendingCalls
            if (s.script?.callRows != null && s.script.callRows < uploaded) {
                add(
                    "This phone has uploaded $uploaded calls, but the sheet the script writes to has only ${s.script.callRows}. " +
                        "Rows were deleted, or the calls went to another sheet. Uploaded calls aren't sent again by themselves.",
                )
            }
        }
        if (s.messagesOn && !s.smsAllowed) add("Text messages are turned on, but Android doesn't allow Call Sync to read them.")
        if (s.whatsAppOn && !s.notificationsAllowed) {
            add("Recording WhatsApp calls is turned on, but Call Sync has no notification access, so none are recorded.")
        }
        if (s.appCallsWaitForScript > 0) {
            add("${count(s.appCallsWaitForScript, "WhatsApp call")} not uploaded because the Google Sheets script is an older version: update it.")
        }
        if (!s.autoSync) {
            add("Automatic updates are off: calls are only uploaded when Sync now is tapped.")
        } else {
            if (!s.uploadQueued) add("The automatic upload isn't queued in Android. Turn Update automatically off and on again.")
            val late = maxOf(2 * s.uploadEveryHours, 6L) * HOUR // Android may pause it for hours at night
            if (s.lastSyncAt > 0 && s.now - s.lastSyncAt > late) {
                add("The last sync was ${(s.now - s.lastSyncAt) / HOUR} hours ago, though automatic updates are on: Android is holding them back.")
            }
        }
        if (s.backgroundRestricted) add("Android's battery settings stop Call Sync from working in the background. Set its battery usage to Unrestricted.")
        if (s.lastSyncAt > 0 && !s.lastSyncOk) add("The last sync had a problem: ${s.lastSyncMessage}")
    }

    data class Sheet(
        /** "Sheet #1a2b3c4d", as in the log. */
        val name: String,
        val today: LocalDate,
        /** What went wrong with the usual update (what the Sync button does), or null. */
        val updateError: String?,
        /** What went wrong when the whole sheet was read for comparison, or null. */
        val fullError: String?,
        /** What this phone has after the update. */
        val calls: List<RemoteCall>,
        val messages: List<RemoteMessage>,
        /** What the whole sheet has; null if it couldn't be read. Messages are null without a Messages tab. */
        val sheetCalls: List<RemoteCall>?,
        val sheetMessages: List<RemoteMessage>?,
    )

    fun sheet(s: Sheet): List<String> = buildList {
        if (s.updateError != null) add("${s.name} couldn't be updated: ${s.updateError}")
        if (s.fullError != null && s.fullError != s.updateError) add("${s.name} couldn't be read in full: ${s.fullError}")
        val calls = s.sheetCalls
        if (calls != null) {
            val have = s.calls.mapTo(HashSet()) { it.id }
            val missing = calls.filter { it.id !in have }
            if (missing.isNotEmpty()) {
                add("${s.name} has ${plural(missing.size, "call")} that a normal sync didn't bring to this phone, the newest from ${missing.first().dateText}.")
            }
            if (calls.isEmpty()) add("${s.name} has no calls: the host hasn't uploaded any to it.")
            // One day ahead can be a host in another time zone.
            val newest = calls.mapNotNull { it.date }.maxOrNull()
            if (newest != null && newest > s.today.plusDays(1)) {
                add("${s.name} has a call dated $newest, in the future: the host's clock was wrong once. It is listed above today's calls. $OLD_VERSIONS")
            }
            val past = calls.mapNotNull { it.date }.filter { it <= s.today }.maxOrNull()
            if (past != null && past < s.today.minusDays(1)) {
                add("The newest call in ${s.name} is from $past. If the host has had calls since, they never reached this sheet: save a log on the host phone too.")
            }
            val undated = calls.count { it.date == null }
            if (undated > 0) add("${count(undated, "call")} in ${s.name} without a readable date: they are listed at the very end of the call log.")
        }
        if (s.sheetMessages != null) {
            val have = s.messages.mapTo(HashSet()) { it.id }
            val missing = s.sheetMessages.count { it.id !in have }
            if (missing > 0) add("${s.name} has ${plural(missing, "message")} that a normal sync didn't bring to this phone.")
        }
    }

    private fun plural(n: Int, what: String) = "$n $what" + if (n == 1) "" else "s"

    private fun count(n: Int, what: String) = plural(n, what) + if (n == 1) " is" else " are"
}
