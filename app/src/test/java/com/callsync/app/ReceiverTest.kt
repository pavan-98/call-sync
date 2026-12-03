package com.callsync.app

import com.callsync.app.remote.CsvParser
import com.callsync.app.remote.RemoteCall.Kind
import com.callsync.app.remote.SheetDownloader
import com.callsync.app.remote.SheetRef
import com.callsync.app.remote.SheetTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.LocalDate

class ReceiverTest {
    private val id = "1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-ABCD"

    @Test
    fun parsesShareLinks() {
        assertEquals(SheetRef(id), SheetRef.parse("https://docs.google.com/spreadsheets/d/$id/edit?usp=drivesdk"))
        assertEquals(SheetRef(id, "123"), SheetRef.parse("  https://docs.google.com/spreadsheets/d/$id/edit#gid=123 "))
        assertEquals(SheetRef(id), SheetRef.parse("https://docs.google.com/spreadsheets/u/1/d/$id/view"))
        assertEquals(SheetRef(id), SheetRef.parse(id))
        assertNull(SheetRef.parse("https://script.google.com/macros/s/abc/exec"))
        assertNull(SheetRef.parse("hello"))
    }

    @Test
    fun parsesQuotedCsv() {
        val rows = CsvParser.parse("\"a\",\"b, c\",\"say \"\"hi\"\"\"\r\n1,\"two\nlines\",\r\n")
        assertEquals(listOf(listOf("a", "b, c", "say \"hi\""), listOf("1", "two\nlines", "")), rows)
    }

    @Test
    fun mapsColumnsByHeaderNameNewestFirst() {
        val csv = """
            "Name","Number","Type","Time","Date","Duration","Duration (sec)","ID"
            "Ravi","+919876543210","Incoming","09:05:00","2026-12-02","0:01:05","65","x"
            "","Private / unknown","Missed","18:30:00","2026-12-03","0:00:00","0","y"
            "Mom","9000000002","Outgoing","08:00:00","2026-12-03","1:00:00","3600","z"
        """.trimIndent()
        val calls = SheetTable.toCalls(CsvParser.parse(csv))
        assertEquals(listOf("Private / unknown", "9000000002", "+919876543210"), calls.map { it.number })
        assertEquals(LocalDate.of(2026, 12, 3), calls[0].date)
        assertEquals(Kind.MISSED, calls[0].kind)
        assertFalse(calls[0].dialable)
        assertTrue(calls[1].dialable)
        assertEquals("Mom", calls[1].title)
        assertEquals(3600L, calls[1].durationSec)
        assertEquals("Private / unknown", calls[0].title)
    }

    @Test(expected = SheetTable.MissingColumnsException::class)
    fun rejectsEmptyTab() {
        SheetTable.toCalls(CsvParser.parse(""))
    }

    /** Live check against a real sheet: SHEET_LINK=<share link> ./gradlew testDebugUnitTest */
    @Test
    fun downloadsRealSheet() {
        val link = System.getenv("SHEET_LINK")
        assumeTrue(!link.isNullOrBlank())
        val result = SheetDownloader.fetch(SheetRef.parse(link!!)!!)
        println("Downloaded ${result.calls.size} calls; newest ${result.calls.first().dateText} ${result.calls.first().timeText}")
        println("Kinds: " + result.calls.groupingBy { it.kind }.eachCount())
        println("Dialable: ${result.calls.count { it.dialable }}, with date parsed: ${result.calls.count { it.date != null }}")
        assertTrue(result.calls.isNotEmpty())
    }

    /** Live check: the short download merged into an older copy gives the same calls as a full download. */
    @Test
    fun incrementalMatchesFullOnRealSheet() {
        val link = System.getenv("SHEET_LINK")
        assumeTrue(!link.isNullOrBlank())
        val ref = SheetRef.parse(link!!)!!
        val full = SheetDownloader.fetch(ref)
        val rows = CsvParser.parse(full.csv)
        val plan = com.callsync.app.remote.Incremental.plan(rows)!!
        // Pretend the cache is older: drop the last days, then catch up with a short download.
        val stale = listOf(rows.first()) + rows.drop(1).filter { it[plan.dateColumn] < plan.since }
        val stalePlan = com.callsync.app.remote.Incremental.plan(stale)!!
        val recent = SheetDownloader.fetchQuery(ref, full.tabParam, com.callsync.app.remote.Incremental.query(stalePlan))
        val merged = com.callsync.app.remote.Incremental.merge(stale, CsvParser.parse(recent), stalePlan)!!
        println("Full ${full.csv.length} bytes, short ${recent.length} bytes, since ${stalePlan.since}")
        assertEquals(
            SheetTable.toCalls(rows).map { it.id }.sorted(),
            SheetTable.toCalls(merged).map { it.id }.sorted(),
        )
    }
}
