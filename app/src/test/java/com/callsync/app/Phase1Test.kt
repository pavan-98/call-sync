package com.callsync.app

import com.callsync.app.data.AlertMode
import com.callsync.app.data.UploadInterval
import com.callsync.app.notify.Alerts
import com.callsync.app.remote.CsvParser
import com.callsync.app.remote.CsvWriter
import com.callsync.app.remote.Incremental
import com.callsync.app.remote.SheetTable
import com.callsync.app.sync.SyncScheduler
import com.callsync.app.ui.DateFilter
import com.callsync.app.ui.DatePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class Phase1Test {
    private val header = listOf("Date", "Time", "Day", "Type", "Number", "Name", "Duration", "Duration (sec)", "ID")
    private fun row(date: String, time: String, type: String, id: String, name: String = "A") =
        listOf(date, time, "", type, "98765000$id", name, "", "10", id)

    @Test fun columnLetters() {
        assertEquals("A", Incremental.columnLetter(0))
        assertEquals("Z", Incremental.columnLetter(25))
        assertEquals("AA", Incremental.columnLetter(26))
        assertEquals("AZ", Incremental.columnLetter(51))
    }

    @Test fun plansFromNewestDateWithOverlap() {
        val plan = Incremental.plan(listOf(header, row("2026-11-28", "10:00", "Incoming", "1"), row("2026-12-03", "09:00", "Missed", "2")), LocalDate.of(2026, 12, 3))!!
        assertEquals("A", plan.columnLetter)
        assertEquals("2026-12-01", plan.since)
        assertEquals("select * where A >= '2026-12-01'", Incremental.query(plan))
    }

    /** A host whose clock was wrong once leaves a row dated in the future; today's calls must still arrive. */
    @Test fun futureDatesDontHideNewCalls() {
        val today = LocalDate.of(2026, 12, 3)
        val cached = listOf(header, row("2026-12-02", "10:00", "Incoming", "1"), row("2027-12-02", "09:00", "Missed", "2"))
        val plan = Incremental.plan(cached, today)!!
        assertEquals("2026-11-30", plan.since)
        // Google sends every row from then on, the future one too: it is kept, once.
        val fetched = cached + listOf(row("2026-12-03", "08:00", "Missed", "3"))
        assertEquals(listOf("1", "2", "3"), Incremental.merge(cached, fetched, plan)!!.drop(1).map { it[8] })
        // Nothing but future dates: read the whole sheet.
        assertNull(Incremental.plan(listOf(header, row("2027-12-02", "09:00", "Missed", "2")), today))
    }

    @Test fun noPlanWithoutIsoDates() {
        assertNull(Incremental.plan(listOf(header)))
        assertNull(Incremental.plan(listOf(header, row("03/12/2026", "09:00", "Missed", "1"))))
        assertNull(Incremental.plan(listOf(listOf("Number"), listOf("123"))))
    }

    @Test fun mergeReplacesRecentDays() {
        val cached = listOf(header, row("2026-11-20", "10:00", "Incoming", "1"), row("2026-12-02", "09:00", "Missed", "2"))
        val plan = Incremental.plan(cached, LocalDate.of(2026, 12, 3))!! // since 2026-11-30
        val fetched = listOf(header, row("2026-12-02", "09:00", "Missed", "2"), row("2026-12-03", "08:00", "Outgoing", "3"))
        val merged = Incremental.merge(cached, fetched, plan)!!
        assertEquals(listOf("1", "2", "3"), merged.drop(1).map { it[8] })
        // Different columns (the sheet changed): download everything instead.
        assertNull(Incremental.merge(cached, listOf(listOf("Number", "Name")), plan))
    }

    @Test fun detectsQueryErrors() {
        assertTrue(Incremental.isError("""{"version":"0.6","reqId":"0","status":"error","errors":[]}"""))
        assertFalse(Incremental.isError("\"Date\",\"Time\"\n"))
    }

    @Test fun csvWriterRoundTrips() {
        val rows = listOf(header, listOf("2026-12-03", "09:00", "Wed", "Missed", "+91 98765", "O\"Brien, Jr", "0:10", "10", "x\ny"))
        assertEquals(rows, CsvParser.parse(CsvWriter.write(rows)))
    }

    @Test fun callIdsComeFromTheIdColumn() {
        val calls = SheetTable.toCalls(listOf(header, row("2026-12-03", "09:00", "Missed", "42")))
        assertEquals("42", calls.single().id)
        val noId = SheetTable.toCalls(listOf(listOf("Date", "Time", "Number"), listOf("2026-12-03", "09:00", "123")))
        assertEquals("2026-12-03|09:00|123", noId.single().id)
    }

    @Test fun alertsOnlyForRecentWantedCalls() {
        val today = LocalDate.of(2026, 12, 3)
        val calls = SheetTable.toCalls(
            listOf(
                header,
                row("2026-12-03", "09:00", "Missed", "1", "Priya"),
                row("2026-12-03", "08:00", "Incoming", "2", "Ravi"),
                row("2026-11-20", "08:00", "Missed", "3", "Old"),
            ),
        )
        assertEquals(listOf("1"), Alerts.worthAlerting(calls, AlertMode.MISSED, today).map { it.id })
        assertEquals(listOf("1", "2"), Alerts.worthAlerting(calls, AlertMode.ALL, today).map { it.id })
        assertTrue(Alerts.worthAlerting(calls, AlertMode.OFF, today).isEmpty())
    }

    @Test fun alertTitles() {
        fun e(kind: String, title: String) = Alerts.Entry(title, "1", kind, "Today", "k")
        assertEquals("Missed call · Priya", Alerts.title(listOf(e("MISSED", "Priya"))))
        assertEquals("2 missed calls", Alerts.title(listOf(e("MISSED", "A"), e("REJECTED", "B"))))
        assertEquals("2 new calls", Alerts.title(listOf(e("MISSED", "A"), e("INCOMING", "B"))))
        assertEquals(e("MISSED", "Priya"), Alerts.Entry.fromJson(e("MISSED", "Priya").toJson()))
    }

    @Test fun dateFilters() {
        val today = LocalDate.of(2026, 12, 3)
        assertTrue(DateFilter().matches(null, today))
        assertTrue(DateFilter(DatePreset.TODAY).matches(today, today))
        assertFalse(DateFilter(DatePreset.TODAY).matches(today.minusDays(1), today))
        assertFalse(DateFilter(DatePreset.TODAY).matches(null, today))
        assertTrue(DateFilter(DatePreset.YESTERDAY).matches(LocalDate.of(2026, 12, 2), today))
        assertTrue(DateFilter(DatePreset.LAST_7).matches(LocalDate.of(2026, 11, 27), today))
        assertFalse(DateFilter(DatePreset.LAST_7).matches(LocalDate.of(2026, 11, 26), today))
        assertTrue(DateFilter(DatePreset.THIS_MONTH).matches(LocalDate.of(2026, 12, 1), today))
        assertFalse(DateFilter(DatePreset.THIS_MONTH).matches(LocalDate.of(2026, 11, 30), today))

        val custom = DateFilter(DatePreset.CUSTOM, LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 2)) // picked backwards
        assertTrue(custom.matches(LocalDate.of(2026, 12, 3), today))
        assertEquals(custom, DateFilter.restore(custom.save()))
        val single = DateFilter(DatePreset.CUSTOM, LocalDate.of(2026, 12, 2), null)
        assertTrue(single.matches(LocalDate.of(2026, 12, 2), today))
        assertFalse(single.matches(LocalDate.of(2026, 12, 3), today))
    }

    @Test fun describesUploadSchedule() {
        assertEquals("Every 30 minutes and after each call", SyncScheduler.describe(UploadInterval.MIN_30, true, 23, 50))
        assertEquals("Once a day at 23:50", SyncScheduler.describe(UploadInterval.DAILY, false, 23, 50))
    }
}
