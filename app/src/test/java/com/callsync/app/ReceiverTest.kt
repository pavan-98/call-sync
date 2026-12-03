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
}
