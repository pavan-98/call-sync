package com.callsync.app

import com.callsync.app.data.CallRecord
import com.callsync.app.data.CallTypes
import com.callsync.app.data.DaySummary
import com.callsync.app.export.CsvExporter
import com.callsync.app.export.XlsxExporter
import com.callsync.app.sync.SyncScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.zip.ZipInputStream

class ExportersTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private val records = listOf(
        CallRecord(at(2026, 12, 3, 10, 15), "+919876543210", "Ravi, Kumar", CallTypes.INCOMING, 125),
        CallRecord(at(2026, 12, 3, 9, 0), "+919000000001", "", CallTypes.MISSED, 0),
        CallRecord(at(2026, 12, 2, 18, 30), "+919000000002", "Asha \"Mom\" & <Co>", CallTypes.OUTGOING, 3725),
    )

    @Test
    fun csvHasHeaderAndEscapesValues() {
        val out = ByteArrayOutputStream()
        CsvExporter.write(records, out, zone)
        val lines = out.toString(Charsets.UTF_8.name()).removePrefix("\uFEFF").split("\r\n")
        assertEquals("Date,Time,Day,Type,Number,Name,Duration,Duration (sec),App", lines[0])
        assertEquals("2026-12-03,10:15:00,Thu,Incoming,+919876543210,\"Ravi, Kumar\",0:02:05,125,", lines[1])
        assertEquals("2026-12-02,18:30:00,Wed,Outgoing,+919000000002,\"Asha \"\"Mom\"\" & <Co>\",1:02:05,3725,", lines[3])
    }

    @Test
    fun xlsxContainsBothSheetsWithEscapedXml() {
        val out = ByteArrayOutputStream()
        XlsxExporter.write(records, out, zone)
        System.getenv("XLSX_OUT")?.let { File(it).writeBytes(out.toByteArray()) }
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                entries[e.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertTrue(entries.keys.containsAll(listOf("[Content_Types].xml", "xl/workbook.xml", "xl/worksheets/sheet1.xml", "xl/worksheets/sheet2.xml")))
        val sheet1 = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet1.contains("Asha &quot;Mom&quot; &amp; &lt;Co&gt;"))
        assertTrue(sheet1.contains("<t xml:space=\"preserve\">+919876543210</t>"))
        assertTrue(sheet1.contains("<autoFilter ref=\"A1:I4\"/>"))
    }

    @Test
    fun dailySummaryGroupsByLocalDay() {
        val s = DaySummary.of(records, zone)
        assertEquals(2, s.size)
        assertEquals(LocalDate.of(2026, 12, 3), s[0].day)
        assertEquals(2, s[0].total)
        assertEquals(1, s[0].missed)
        assertEquals(125L, s[0].talkSec)
    }

    @Test
    fun columnNames() {
        assertEquals("A", XlsxExporter.colName(0))
        assertEquals("Z", XlsxExporter.colName(25))
        assertEquals("AA", XlsxExporter.colName(26))
    }

    @Test
    fun nextRunIsTodayOrTomorrow() {
        val now = ZonedDateTime.of(2026, 12, 3, 22, 0, 0, 0, zone)
        assertEquals(Duration.ofMinutes(110), SyncScheduler.delayUntil(23, 50, now))
        assertEquals(Duration.ofHours(23), SyncScheduler.delayUntil(21, 0, now))
    }
}
