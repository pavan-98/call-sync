package com.callsync.app

import com.callsync.app.diag.Checks
import com.callsync.app.diag.LogFile
import com.callsync.app.diag.Redact
import com.callsync.app.diag.SheetTag
import com.callsync.app.remote.RemoteCall
import com.callsync.app.remote.SheetTable
import com.callsync.app.sync.SheetsUploader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.LocalDateTime

class DiagnosticsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val day = 24 * 3_600_000L
    private val now = 1_798_000_000_000L

    // ---- The log file ----

    @Test
    fun logKeepsTheNewestLinesAndStaysSmall() {
        val dir = tmp.newFolder("logs")
        val log = LogFile(dir, maxBytes = 1_000)
        repeat(500) { log.append("line $it") }
        val lines = log.read().trim().lines()
        assertEquals("line 499", lines.last())
        assertFalse("line 0" in lines)
        assertEquals("in order, none missing", (500 - lines.size until 500).map { "line $it" }, lines)
        assertTrue(dir.listFiles()!!.sumOf { it.length() } <= 2_100)
    }

    @Test
    fun loggingNeverFails() {
        val notAFolder = tmp.newFile("file")
        LogFile(notAFolder).append("lost")
        assertEquals("", LogFile(notAFolder).read())
    }

    @Test
    fun lineFormat() = assertEquals(
        "2026-12-29 10:11:12.123 W [host] hello",
        LogFile.line('W', "host", "hello", LocalDateTime.of(2026, 12, 29, 10, 11, 12, 123_000_000)),
    )

    // ---- What must not be in it ----

    @Test
    fun linksTokensAndNumbersAreTakenOut() {
        val sheet = "1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789"
        val cases = mapOf(
            "https://script.google.com/macros/s/AKfycbSecret/exec?token=mango42 failed" to "https://script.google.com/(hidden) failed",
            "https://script.google.com/a/macros/shop.example/s/AKfycbSecret/exec" to "https://script.google.com/(hidden)",
            "at https://script.googleusercontent.com/macros/echo?user_content_key=abc" to "at https://script.google.com/(hidden)",
            "https://docs.google.com/spreadsheets/d/$sheet/gviz/tq?x=1" to "https://docs.google.com/spreadsheets/d/(sheet #c8811a56)/gviz/tq?x=1",
            "x?token=mango42&y" to "x?token=(hidden)&y",
            "signed in as shop.owner@example.com." to "signed in as (e-mail).",
            "call 1798000000000_+919876543210 or 9876543210, +91 98765 43210" to "call (number)_(number) or (number), (number)",
        )
        cases.forEach { (input, expected) -> assertEquals(expected, Redact.text(input)) }
    }

    @Test
    fun datesIdsAndCountsStay() {
        val line = "2026-12-29 10:11:12.123 +05:30 sheet #12345678, phone p123456789, 104857 rows, +3 calls, 2026-12-27"
        assertEquals(line, Redact.text(line))
    }

    @Test
    fun googlesErrorPageAsText() = assertEquals(
        "Error TypeError: Cannot read \"x\"",
        Redact.page("<html><head><style>.a{b:c}</style><title>Error</title><script>var a=1;</script></head><body><p>TypeError:&nbsp;Cannot read &quot;x&quot;</p></body></html>"),
    )

    // ---- Host and script agree on the sheet ----

    @Test
    fun sheetTagIsTheScriptsOne() =
        assertEquals("#c8811a56", SheetTag.of("1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789")) // the same as in code.test.js

    @Test
    fun repliesWithAndWithoutSheetDetails() {
        val new = SheetsUploader.parse("""{"ok":true,"added":2,"version":2,"callRows":120,"messageRows":7,"sheet":"#c8811a56"}""")
        assertEquals(SheetsUploader.Reply(2, 2, "#c8811a56", 120, 7), new)
        assertEquals("added 2, script version 2, sheet #c8811a56 now has 120 call rows and 7 message rows", new.describe())
        val old = SheetsUploader.parse("""{"ok":true,"added":2}""")
        assertEquals(SheetsUploader.Reply(2, 1), old)
        assertNull(old.sheet)
    }

    // ---- Host checks ----

    private val healthyHost = Checks.Host(
        now = now, callLogAllowed = true, sheetsUrl = "https://script.google.com/macros/s/x/exec?token=a", autoSync = true, uploadEveryHours = 0,
        lastSyncAt = now - 600_000, lastSyncOk = true, lastSyncMessage = "", newestInCallLog = now - day, newestStored = now - day,
        storedCalls = 100, pendingCalls = 0, messagesOn = true, smsAllowed = true, newestStoredMessage = now - day, pendingMessages = 0,
        script = Checks.ScriptAnswer(ok = true, callRows = 100), backgroundRestricted = false, uploadQueued = true,
    )

    private fun hostFinding(s: Checks.Host, text: String) {
        val found = Checks.host(s)
        assertEquals(found.toString(), 1, found.size)
        assertTrue(found.toString(), found.single().contains(text))
    }

    @Test
    fun healthyHostHasNoFindings() = assertEquals(emptyList<String>(), Checks.host(healthyHost))

    @Test
    fun hostProblemsThatShowNoErrorInTheApp() {
        hostFinding(healthyHost.copy(sheetsUrl = "", script = null, pendingCalls = 100), "No Google Sheets URL is set")
        hostFinding(healthyHost.copy(newestStored = now + 30 * day), "dated in the future")
        hostFinding(healthyHost.copy(newestStoredMessage = now + 30 * day), "stored message is dated in the future")
        hostFinding(healthyHost.copy(script = Checks.ScriptAnswer(ok = true, callRows = 12)), "uploaded 100 calls, but the sheet the script writes to has only 12")
        hostFinding(healthyHost.copy(newestInCallLog = now - 1_000), "hasn't been read by Call Sync yet")
        hostFinding(healthyHost.copy(lastSyncAt = now - 9 * 3_600_000L), "9 hours ago")
        hostFinding(healthyHost.copy(uploadQueued = false), "isn't queued")
        hostFinding(healthyHost.copy(autoSync = false), "Automatic updates are off")
        hostFinding(healthyHost.copy(backgroundRestricted = true), "battery settings")
        hostFinding(healthyHost.copy(pendingCalls = 1), "1 call is waiting")
    }

    @Test
    fun wrongUrls() {
        hostFinding(healthyHost.copy(sheetsUrl = "https://script.google.com/macros/s/x/dev"), "doesn't end in /exec")
        hostFinding(healthyHost.copy(sheetsUrl = "https://docs.google.com/spreadsheets/d/x/edit"), "the sheet's own link")
        hostFinding(healthyHost.copy(script = Checks.ScriptAnswer(false, "wrong token")), "wrong token")
    }

    // ---- Receiver checks ----

    private val today = LocalDate.of(2026, 12, 29)

    private fun calls(vararg idsAndDates: Pair<String, String>): List<RemoteCall> =
        SheetTable.toCalls(listOf(listOf("Date", "Time", "Number", "ID")) + idsAndDates.map { (id, date) -> listOf(date, "10:00:00", "555", id) })

    private fun sheet(here: List<RemoteCall>, inSheet: List<RemoteCall>?) =
        Checks.Sheet("Sheet #c8811a56", today, null, null, here, emptyList(), inSheet, null)

    private fun sheetFinding(s: Checks.Sheet, text: String) {
        val found = Checks.sheet(s)
        assertEquals(found.toString(), 1, found.size)
        assertTrue(found.toString(), found.single().contains(text))
    }

    @Test
    fun receiverChecks() {
        val upToDate = calls("a" to "2026-12-27", "b" to "2026-12-28")
        assertEquals(emptyList<String>(), Checks.sheet(sheet(upToDate, upToDate)))
        sheetFinding(sheet(upToDate, calls("a" to "2026-12-27", "b" to "2026-12-28", "c" to "2026-12-29")), "has 1 call that a normal sync didn't bring to this phone, the newest from 2026-12-29")
        val old = calls("a" to "2026-12-20")
        sheetFinding(sheet(old, old), "from 2026-12-20")
        val future = upToDate + calls("f" to "2030-01-01")
        sheetFinding(sheet(future, future), "dated 2030-01-01, in the future")
        val undated = upToDate + calls("u" to "")
        sheetFinding(sheet(undated, undated), "without a readable date")
        sheetFinding(sheet(emptyList(), emptyList()), "has no calls")
        // The same problem isn't told twice.
        sheetFinding(sheet(upToDate, null).copy(updateError = "not shared", fullError = "not shared"), "couldn't be updated: not shared")
    }
}
