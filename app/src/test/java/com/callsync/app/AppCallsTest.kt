package com.callsync.app

import com.callsync.app.appcalls.AppCall
import com.callsync.app.appcalls.AppCallNumbers
import com.callsync.app.appcalls.AppCallTracker
import com.callsync.app.appcalls.CallNote
import com.callsync.app.appcalls.CallState
import com.callsync.app.appcalls.CallText
import com.callsync.app.data.CallRecord
import com.callsync.app.data.CallTypes
import com.callsync.app.diag.Checks
import com.callsync.app.export.CsvExporter
import com.callsync.app.notify.Alerts
import com.callsync.app.remote.CsvParser
import com.callsync.app.remote.SheetTable
import com.callsync.app.sync.SheetsUploader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.ZoneId

/** 1.7.0: WhatsApp calls, recognised from WhatsApp's notifications. */
class AppCallsTest {
    private val t0 = 1_800_000_000_000L
    private val tracker = AppCallTracker()
    private val done = mutableListOf<AppCall>()

    /** Runs [action] at [sec] seconds after the start, settling what is over by then, as the listener does. */
    private fun at(sec: Int, action: (Long) -> AppCall?) {
        val now = t0 + sec * 1000L
        done += tracker.settle(now)
        action(now)?.let { done += it }
    }

    private fun post(sec: Int, note: CallNote) = at(sec) { tracker.posted(note, it) }
    private fun remove(sec: Int, key: String = "call") = at(sec) { tracker.removed(key, it); null }
    private fun end(sec: Int = 10_000): List<AppCall> { at(sec) { null }; assertFalse(tracker.busy); return done }

    private fun note(text: String, who: String = "Ravi", key: String = "call", type: Int = 0, full: Boolean = false, timerFrom: Int? = null, video: Boolean = false) =
        CallNote(key, "WhatsApp", who, text, category = "call", callType = type, fullScreen = full, ongoing = true, video = video,
            timer = timerFrom != null, since = t0 + (timerFrom ?: 0) * 1000L)

    private fun AppCall.short() = listOf(CallTypes.label(type), name, (start - t0) / 1000, durationSec, label)

    // ---- One call ----

    @Test
    fun answeredIncomingCall() {
        post(0, note("Incoming voice call", type = 1, full = true))
        remove(8) // the ringing notification makes place for the running call's
        post(9, note("Ongoing voice call", key = "running", type = 2, timerFrom = 8))
        post(30, note("Ongoing voice call", key = "running", type = 2, timerFrom = 8))
        remove(68, "running")
        assertEquals(listOf(listOf<Any>("Incoming", "Ravi", 0L, 60L, "WhatsApp")), end().map { it.short() })
    }

    @Test
    fun unansweredIncomingCallIsMissedAndAnnouncedOnce() {
        post(0, note("Incoming video call", type = 1))
        // WhatsApp's "Missed call" comes before or after the ringing one goes away.
        post(30, CallNote("missed", "WhatsApp", "Missed video call", "Ravi", since = t0 + 30_000))
        remove(30)
        post(31, CallNote("missed", "WhatsApp", "Ravi", "Missed video call", since = t0 + 30_000))
        assertEquals(listOf(listOf<Any>("Missed", "Ravi", 0L, 0L, "WhatsApp video")), end().map { it.short() })
    }

    @Test
    fun missedWhileOfflineIsTakenFromTheMissedNotification() {
        post(100, CallNote("missed", "WhatsApp", "Missed voice call", "+91 98765 43210", since = t0 + 40_000))
        assertEquals(listOf(listOf<Any>("Missed", "+91 98765 43210", 40L, 0L, "WhatsApp")), end().map { it.short() })
    }

    @Test
    fun outgoingCallAnsweredAndNot() {
        post(0, note("Calling…", type = 2))
        post(3, note("Ringing…", type = 2))
        post(10, note("Ongoing video call", type = 2, timerFrom = 10))
        remove(55)
        // Again right away, not answered.
        post(56, note("Calling…", type = 2))
        remove(80)
        assertEquals(
            listOf(listOf<Any>("Outgoing", "Ravi", 0L, 45L, "WhatsApp video"), listOf<Any>("Outgoing", "Ravi", 56L, 0L, "WhatsApp")),
            end().map { it.short() },
        )
    }

    @Test
    fun callInAnotherLanguageIsRecognisedByAndroidsOwnFields() {
        post(0, note("इनकमिंग वॉइस कॉल", type = 1))
        post(5, note("जारी वॉइस कॉल", type = 2, timerFrom = 5))
        remove(25)
        assertEquals(listOf(listOf<Any>("Incoming", "Ravi", 0L, 20L, "WhatsApp")), end().map { it.short() })
    }

    // ---- Two calls ----

    @Test
    fun callWaitingDeclinedKeepsTheFirstCall() {
        post(0, note("Calling…", type = 2))
        post(5, note("Ongoing voice call", type = 2, timerFrom = 5))
        post(60, note("Incoming voice call", who = "Asha", type = 1))
        post(75, note("Ongoing voice call", type = 2, timerFrom = 5))
        remove(105)
        assertEquals(
            listOf(listOf<Any>("Missed", "Asha", 60L, 0L, "WhatsApp"), listOf<Any>("Outgoing", "Ravi", 0L, 100L, "WhatsApp")),
            end().map { it.short() },
        )
    }

    @Test
    fun callWaitingAnsweredEndsTheFirstCall() {
        post(0, note("Calling…", type = 2))
        post(5, note("Ongoing voice call", type = 2, timerFrom = 5))
        post(60, note("Incoming voice call", who = "Asha", type = 1))
        post(65, note("Ongoing voice call", who = "Asha", type = 2, timerFrom = 65))
        remove(95)
        assertEquals(
            listOf(listOf<Any>("Outgoing", "Ravi", 0L, 60L, "WhatsApp"), listOf<Any>("Incoming", "Asha", 60L, 30L, "WhatsApp")),
            end().map { it.short() },
        )
    }

    @Test
    fun someoneJoiningTheCallIsStillOneCall() {
        post(0, note("Incoming voice call", type = 1))
        post(5, note("Ongoing voice call", type = 2, timerFrom = 5))
        post(50, note("Ongoing group call", who = "Ravi & Asha", type = 2, timerFrom = 5))
        remove(65)
        assertEquals(listOf(listOf<Any>("Incoming", "Ravi", 0L, 60L, "WhatsApp")), end().map { it.short() })
    }

    @Test
    fun callThatEndedWhileDisconnectedIsClosed() {
        post(0, note("Calling…", type = 2))
        post(5, note("Ongoing voice call", type = 2, timerFrom = 5))
        at(25) { tracker.keepOnly(emptySet(), it); null }
        assertEquals(listOf(20L), end().map { it.durationSec })
    }

    // ---- What isn't a call ----

    @Test
    fun messagesAndOtherNotificationsAreNotCalls() {
        fun state(n: CallNote) = CallState.of(n)
        assertNull(state(CallNote("k", "WhatsApp", "Ravi", "Missed voice call", category = "msg")))
        assertNull(state(CallNote("k", "WhatsApp", "Ravi", "I missed your call", category = "")))
        assertNull(state(CallNote("k", "WhatsApp", "Ravi", "Incoming call tomorrow?", category = "")))
        assertNull(state(CallNote("k", "WhatsApp", "Checking for new messages", "", ongoing = true)))
        assertNull(state(CallNote("k", "WhatsApp", "Voice message", "0:12", category = "transport", ongoing = true)))
        // Several missed calls don't say who called when; each was recorded on its own.
        assertNull(state(CallNote("k", "WhatsApp", "2 missed voice calls", "Ravi, Asha")))
        post(0, CallNote("k", "WhatsApp", "Ravi", "Hello", category = "msg"))
        assertEquals(emptyList<AppCall>(), end())
    }

    @Test
    fun logHasNoNames() {
        assertEquals("incoming voice call * * *", CallText.forLog("Incoming voice call from Ravi Kumar"))
        assertEquals("* * *", CallText.forLog("+91 98765 43210"))
        assertEquals("(empty)", CallText.forLog(" "))
    }

    @Test
    fun numbersAndNames() {
        assertEquals("+91 98765 43210", CallText.asNumber(CallText.clean("\u202A+91\u00A098765\u00A043210\u202C")))
        assertNull(CallText.asNumber("Shop 24x7"))
        assertNull(CallText.asNumber("Ravi 98765 43210"))
        assertEquals("+919876543210", AppCallNumbers.fromJid("919876543210@s.whatsapp.net"))
        assertNull(AppCallNumbers.fromJid("12036304@g.us"))
        assertEquals("98765 43210", AppCallNumbers.single(listOf("98765 43210", "+919876543210")))
        assertNull(AppCallNumbers.single(listOf("9876543210", "9000000001")))
        assertNull(AppCallNumbers.single(emptyList()))
    }

    // ---- File, sheet and receiver ----

    private val zone = ZoneId.of("Asia/Kolkata")
    private val whatsApp = CallRecord(t0, "+919876543210", "Ravi", CallTypes.INCOMING, 60, "WhatsApp video")
    private val phoneCall = CallRecord(t0, "+919876543210", "Ravi", CallTypes.MISSED, 0)

    @Test
    fun appIsTheLastColumnOfFileAndUpload() {
        val out = ByteArrayOutputStream()
        CsvExporter.write(listOf(whatsApp, phoneCall), out, zone)
        val lines = out.toString("UTF-8").trim().split("\r\n")
        assertTrue(lines[0].endsWith(",App"))
        assertTrue(lines[1].endsWith(",60,WhatsApp video"))
        assertTrue(lines[2].endsWith(",0,"))
        val rows = SheetsUploader.body(SheetsUploader.Phone("Shop", "p1"), listOf(whatsApp, phoneCall), emptyList(), zone).getJSONArray("rows")
        assertEquals("WhatsApp video", rows.getJSONObject(0).getString("App"))
        assertEquals("", rows.getJSONObject(1).getString("App"))
        assertEquals("Incoming", rows.getJSONObject(0).getString("Type"))
    }

    private fun sheet(vararg rows: String) =
        SheetTable.toCalls(CsvParser.parse("Date,Time,Type,Number,Name,Duration (sec),ID,Phone,Phone ID,App\n" + rows.joinToString("\n")), "s")

    @Test
    fun receiverReadsTheApp() {
        val calls = sheet(
            "2026-12-03,10:00:00,Missed,+919876543210,Ravi,0,1,Shop,p1,WhatsApp",
            "2026-12-03,09:00:00,Missed,98765 43210,Ravi,0,2,Shop,p1,",
        )
        assertEquals(listOf("WhatsApp", ""), calls.map { it.app })
        assertEquals("one person", calls[0].contactKey, calls[1].contactKey)
        assertEquals("", SheetTable.toCalls(CsvParser.parse("Date,Number,App\n2026-12-03,1234567,Notes")).single().app)
    }

    @Test
    fun peopleWithoutANumberAreToldApartByName() {
        val calls = sheet(
            "2026-12-03,10:00:00,Missed,Unknown,Ravi 2,0,1,Shop,p1,WhatsApp",
            "2026-12-03,09:00:00,Missed,Unknown,Asha 2,0,2,Shop,p1,WhatsApp",
        )
        assertNotEquals(calls[0].contactKey, calls[1].contactKey)
        assertFalse(calls[0].dialable)
        assertEquals("Ravi 2", calls[0].title)
    }

    @Test
    fun notificationSaysWhatsApp() {
        val call = sheet("2026-12-03,10:00:00,Missed,+919876543210,Ravi,0,1,Shop,p1,WhatsApp").single()
        val entry = Alerts.Entry.of(call, "Today, 10:00")
        assertEquals("Missed WhatsApp call · Ravi", Alerts.title(listOf(entry)))
        assertEquals("Ravi · WhatsApp · Today, 10:00", entry.line)
        assertEquals(entry, Alerts.Entry.fromJson(entry.toJson()))
    }

    @Test
    fun diagnosticFindings() {
        val host = Checks.Host(
            now = t0, callLogAllowed = true, sheetsUrl = "https://script.google.com/macros/s/x/exec", autoSync = true, uploadEveryHours = 0,
            lastSyncAt = t0, lastSyncOk = true, lastSyncMessage = "", newestInCallLog = null, newestStored = 0, futureCalls = 0, futureMessages = 0,
            storedCalls = 1, pendingCalls = 0, messagesOn = false, smsAllowed = true, pendingMessages = 0, script = null,
            backgroundRestricted = false, uploadQueued = true, whatsAppOn = true,
        )
        assertEquals(emptyList<String>(), Checks.host(host))
        assertTrue(Checks.host(host.copy(notificationsAllowed = false)).single().contains("no notification access"))
        assertTrue(Checks.host(host.copy(appCallsWaitForScript = 2)).single().contains("2 WhatsApp calls are not uploaded"))
    }
}
