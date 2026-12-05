package com.callsync.app

import com.callsync.app.data.Source
import com.callsync.app.notify.Alerts
import com.callsync.app.remote.CsvParser
import com.callsync.app.remote.SheetTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Receivers following several host phones, each with its own sheet. */
class MultiPhoneTest {
    private val sheetA = "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-AAAA/edit?usp=sharing"
    private val sheetB = "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-BBBB/edit"

    private fun source(id: String, label: String, link: String, color: Int = 0) = Source(id, label, link, color)

    @Test
    fun sourcesRoundTripThroughJson() {
        val sources = listOf(
            Source("a1", "Shop", sheetA, 1, "sheet=Call%20Records", 111L, 222L),
            Source("b2", "Home \"main\"", sheetB, 3),
        )
        assertEquals(sources, Source.listFromJson(Source.listToJson(sources)))
        assertEquals(emptyList<Source>(), Source.listFromJson(null))
        assertEquals(emptyList<Source>(), Source.listFromJson("not json"))
        // An entry without the required fields is skipped, the rest are kept.
        assertEquals(listOf("x"), Source.listFromJson("""[{"label":"No id"},{"id":"x","label":"X","link":"l"}]""").map { it.id })
    }

    @Test
    fun defaultNamesAndColours() {
        assertEquals("Phone 1", Source.defaultLabel(emptyList()))
        val one = listOf(source("a", "Phone 1", sheetA, color = 0))
        assertEquals("Phone 2", Source.defaultLabel(one))
        assertEquals(1, Source.freeColor(one))
        // "Phone 2" is taken by a renamed phone: the next free name is used.
        val two = listOf(source("a", "Shop", sheetA, color = 1), source("b", "Phone 2", sheetB, color = 0))
        assertEquals("Phone 3", Source.defaultLabel(two))
        assertEquals(2, Source.freeColor(two))
        assertTrue(Source.COLORS > Source.MAX)
        assertEquals(3, Source.MAX)
    }

    @Test
    fun sameSheetIsADuplicateWhateverTheLink() {
        val sources = listOf(source("a", "Shop", sheetA))
        val sameSheetOtherLink = "https://docs.google.com/spreadsheets/u/1/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-AAAA/view#gid=0"
        assertEquals("a", Source.duplicateOf(sources, sameSheetOtherLink)?.id)
        assertNull(Source.duplicateOf(sources, sheetB))
        // Changing a phone's own link to the same sheet isn't a duplicate.
        assertNull(Source.duplicateOf(sources, sameSheetOtherLink, exceptId = "a"))
        assertNull(Source.duplicateOf(sources, "not a link"))
    }

    @Test
    fun callsFromSeveralPhonesCombineNewestFirst() {
        val header = "\"Date\",\"Time\",\"Type\",\"Number\",\"Name\",\"Duration (sec)\",\"ID\"\n"
        val shop = SheetTable.toCalls(CsvParser.parse(header +
            "\"2026-12-03\",\"09:00:00\",\"Incoming\",\"9000000001\",\"Ravi\",\"10\",\"1\"\n" +
            "\"2026-12-01\",\"18:00:00\",\"Missed\",\"9000000002\",\"\",\"0\",\"2\"\n"), "shop")
        val home = SheetTable.toCalls(CsvParser.parse(header +
            "\"2026-12-03\",\"12:30:00\",\"Outgoing\",\"9000000003\",\"Mom\",\"60\",\"1\"\n" +
            "\"2026-12-02\",\"08:15:00\",\"Incoming\",\"9000000001\",\"Ravi\",\"5\",\"2\"\n"), "home")

        val all = SheetTable.combine(listOf(shop, home))
        assertEquals(listOf("home", "shop", "home", "shop"), all.map { it.sourceId })
        assertEquals(listOf("12:30:00", "09:00:00", "08:15:00", "18:00:00"), all.map { it.timeText })
        // Both sheets use the IDs 1 and 2; the phone keeps them apart.
        assertEquals(4, all.map { it.uid }.toSet().size)
        assertNotEquals(shop.first().uid, home.last().uid)
        // Contact history spans phones.
        assertEquals(2, all.count { it.contactKey == shop.first().contactKey })
        assertEquals(shop, SheetTable.combine(listOf(shop)))
        assertEquals(emptyList<Any>(), SheetTable.combine(emptyList()))
    }

    @Test
    fun notificationsNameThePhone() {
        val entry = Alerts.Entry("Ravi", "9000000001", "MISSED", "Today, 09:00", "k", source = "Shop", sourceId = "shop")
        assertEquals("Today, 09:00 · 9000000001 · Shop", entry.detail)
        assertEquals("Ravi · Today, 09:00 · Shop", entry.line)
        assertEquals(entry, Alerts.Entry.fromJson(entry.toJson()))

        // One phone: no phone name.
        val single = Alerts.Entry("9000000001", "9000000001", "MISSED", "Today, 09:00", "k")
        assertEquals("Today, 09:00", single.detail)
        assertEquals("9000000001 · Today, 09:00", single.line)

        // Saved by version 1.4, before phones had names.
        val old = Alerts.Entry.fromJson("""{"title":"Ravi","number":"9000000001","kind":"MISSED","time":"Today, 09:00","key":"k"}""")
        assertEquals("", old?.source)
        assertEquals("Today, 09:00 · 9000000001", old?.detail)
    }
}
