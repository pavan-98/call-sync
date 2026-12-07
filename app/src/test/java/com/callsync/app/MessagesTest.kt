package com.callsync.app

import com.callsync.app.data.CallRecord
import com.callsync.app.data.CallTypes
import com.callsync.app.data.MessageRecord
import com.callsync.app.data.MessageTypes
import com.callsync.app.data.Phones
import com.callsync.app.data.Source
import com.callsync.app.export.CsvExporter
import com.callsync.app.export.XlsxExporter
import com.callsync.app.notify.Alerts
import com.callsync.app.remote.CsvParser
import com.callsync.app.remote.MessageTable
import com.callsync.app.remote.SheetTable
import com.callsync.app.sync.SheetsUploader
import com.callsync.app.ui.Block
import com.callsync.app.ui.Markdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.zip.ZipInputStream

/** 1.6.0: text messages, and one sheet shared by several host phones. */
class MessagesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val link = "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-AAAA/edit"
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private val messages = listOf(
        MessageRecord(at(2026, 12, 3, 10, 15), "+919876543210", "Ravi", MessageTypes.RECEIVED, "Reached, call me"),
        MessageRecord(at(2026, 12, 3, 10, 20), "+919876543210", "Ravi", MessageTypes.SENT, "Line 1\nLine \"2\" & <3>"),
    )

    // ---- Receiver: reading sheets ----

    @Test
    fun oldSheetHasNoPhoneColumns() {
        val rows = CsvParser.parse(
            "\"Date\",\"Time\",\"Type\",\"Number\",\"Name\",\"Duration (sec)\",\"ID\"\n" +
                "\"2026-12-03\",\"09:00:00\",\"Missed\",\"9000000001\",\"Ravi\",\"0\",\"1\"\n",
        )
        val call = SheetTable.toCalls(rows, "s").single()
        assertEquals("", call.phoneKey)
        assertEquals("", call.phoneName)
        assertEquals("s", call.phoneId)
    }

    @Test
    fun sharedSheetRowsCarryTheirPhone() {
        val rows = CsvParser.parse(
            "\"Date\",\"Time\",\"Type\",\"Number\",\"Name\",\"Duration (sec)\",\"ID\",\"Phone\",\"Phone ID\"\n" +
                "\"2026-12-03\",\"09:00:00\",\"Missed\",\"9000000001\",\"Ravi\",\"0\",\"1\",\"Shop\",\"pa\"\n" +
                "\"2026-12-03\",\"10:00:00\",\"Incoming\",\"9000000002\",\"\",\"30\",\"1\",\"Home\",\"pb\"\n" +
                "\"2026-12-02\",\"10:00:00\",\"Incoming\",\"9000000003\",\"\",\"30\",\"7\",\"\",\"\"\n",
        )
        val calls = SheetTable.toCalls(rows, "s")
        assertEquals(listOf("pb", "pa", ""), calls.map { it.phoneKey })
        assertEquals(listOf("Home", "Shop", ""), calls.map { it.phoneName })
        // The same ID from two phones is two different calls.
        assertNotEquals(calls[0].uid, calls[1].uid)
    }

    @Test
    fun phoneMeansTheNumberInHandMadeSheets() {
        val rows = CsvParser.parse("\"Date\",\"Phone\",\"Name\"\n\"2026-12-03\",\"9000000001\",\"Ravi\"\n")
        val call = SheetTable.toCalls(rows).single()
        assertEquals("9000000001", call.number)
        assertEquals("", call.phoneName)
    }

    @Test
    fun messagesTabIsReadByHeaderName() {
        val rows = CsvParser.parse(
            "\"Date\",\"Time\",\"Day\",\"Type\",\"Number\",\"Name\",\"Message\",\"ID\",\"Phone\",\"Phone ID\",\"Notes\"\n" +
                "\"2026-12-03\",\"10:15:00\",\"Thu\",\"Received\",\"9000000001\",\"Ravi\",\"Hello, there\",\"m1\",\"Shop\",\"pa\",\"x\"\n" +
                "\"2026-12-03\",\"10:20:00\",\"Thu\",\"Sent\",\"9000000001\",\"Ravi\",\"'=1+1\",\"m2\",\"Shop\",\"pa\",\"\"\n",
        )
        val list = MessageTable.toMessages(rows, "s").sortedWith(MessageTable.NEWEST_FIRST)
        assertEquals(listOf("=1+1", "Hello, there"), list.map { it.text })
        assertEquals(listOf(true, false), list.map { it.sent })
        assertEquals(listOf("pa", "pa"), list.map { it.phoneKey })
        assertEquals("Ravi", list.first().title)
        assertEquals(LocalDate.of(2026, 12, 3), list.first().date)
    }

    @Test(expected = MessageTable.NotMessagesException::class)
    fun callTabIsNotAMessagesTab() {
        // Google returns the first tab when a sheet has no Messages tab.
        MessageTable.toMessages(CsvParser.parse("\"Date\",\"Number\",\"Name\"\n\"2026-12-03\",\"1\",\"R\"\n"))
    }

    // ---- Receiver: phones in a shared sheet ----

    private fun groups(vararg found: Pair<String, String>) =
        found.map { (key, name) -> com.callsync.app.data.PhoneGroups.Group(key, name, setOf(key)) }

    @Test
    fun sheetWithOnePhoneStaysOnePhone() {
        val shop = Source("a", "Shop", link, 2)
        val after = Source.withPhones(shop, groups("pa" to "Galaxy"), listOf(shop))
        assertFalse(after.shared)
        assertEquals(listOf(com.callsync.app.data.Phone("a", "a", null, "Shop", 2)), Phones.of(listOf(after)))
    }

    @Test
    fun sharedSheetIsSplitIntoPhones() {
        val shop = Source("a", "Shop", link, 0)
        val other = Source("b", "Home", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-BBBB/edit", 1)
        val all = listOf(shop, other)
        val after = Source.withPhones(shop, groups("pa" to "Shop", "pb" to "Home", "pc" to "Office"), all)
        assertTrue(after.shared)
        val phones = Phones.of(listOf(after, other))
        // The first keeps the sheet's name; "Home" is taken, so the second gets a default name; colours don't repeat.
        assertEquals(listOf("Shop", "Phone 3", "Office", "Home"), phones.map { it.label })
        assertEquals(phones.size, phones.map { it.colorIndex }.distinct().size)
        assertEquals(listOf("a/pa", "a/pb", "a/pc", "b"), phones.map { it.id })
        assertEquals("a/pb", Phones.idFor(after, "a", "pb"))
        assertEquals("b", Phones.idFor(other, "b", "pz"))

        // Renamed phones keep their names on the next download; a phone whose rows are gone is dropped.
        val renamed = after.copy(phones = after.phones.map { if (it.key == "pb") it.copy(label = "Counter", named = true) else it })
        val again = Source.withPhones(renamed, groups("pa" to "Shop", "pb" to "Home"), listOf(renamed, other))
        assertEquals(listOf("Shop", "Counter"), again.phones.map { it.label })
    }

    @Test
    fun sourcesWithPhonesRoundTripAndOldJsonStillReads() {
        val s = Source("a", "Shop", link, 1, "sheet=Call%20Records", 5L, 4L,
            phones = listOf(Source.SharedPhone("pa", "Shop", 1), Source.SharedPhone("pb", "Home", 2)),
            messagesTab = true, messagesCheckedAt = 9L)
        assertEquals(listOf(s), Source.listFromJson(Source.listToJson(listOf(s))))
        val old = Source.listFromJson("""[{"id":"x","label":"X","link":"l","color":2}]""").single()
        assertEquals(emptyList<Source.SharedPhone>(), old.phones)
        assertFalse(old.messagesTab)
    }

    // ---- Notifications ----

    @Test
    fun onlyRecentReceivedMessagesAreAnnounced() {
        val rows = CsvParser.parse(
            "\"Date\",\"Time\",\"Type\",\"Number\",\"Message\"\n" +
                "\"2026-12-06\",\"10:00:00\",\"Received\",\"1\",\"new\"\n" +
                "\"2026-12-06\",\"10:01:00\",\"Sent\",\"1\",\"mine\"\n" +
                "\"2026-11-01\",\"10:00:00\",\"Received\",\"1\",\"old\"\n",
        )
        val added = MessageTable.toMessages(rows)
        val today = LocalDate.of(2026, 12, 6)
        assertEquals(listOf("new"), Alerts.worthAlertingMessages(added, true, today).map { it.text })
        assertEquals(emptyList<Any>(), Alerts.worthAlertingMessages(added, false, today))
    }

    // ---- Host: upload ----

    @Test
    fun messageKeyChangesWithTheText() {
        val a = messages[0]
        assertEquals(a.key, a.copy(name = "Someone").key)
        assertNotEquals(a.key, a.copy(body = "Other").key)
        assertNotEquals(a.key, a.copy(type = MessageTypes.SENT).key)
        assertTrue(a.key.startsWith("m"))
    }

    @Test
    fun uploadBodyNamesThePhoneAndTheKindOfEachRow() {
        val call = CallRecord(at(2026, 12, 3, 9, 0), "+919000000001", "", CallTypes.MISSED, 0)
        val body = SheetsUploader.body(SheetsUploader.Phone("Shop", "pabc"), listOf(call), messages, zone)
        assertEquals("Shop", body.getString("phone"))
        assertEquals("pabc", body.getString("phoneId"))
        val rows = body.getJSONArray("rows")
        assertEquals(3, rows.length())
        assertEquals("call", rows.getJSONObject(0).getString("kind"))
        assertEquals(call.key, rows.getJSONObject(0).getString("id"))
        assertEquals("Missed", rows.getJSONObject(0).getString("Type"))
        val m = rows.getJSONObject(2)
        assertEquals("message", m.getString("kind"))
        assertEquals("Sent", m.getString("Type"))
        assertEquals("Line 1\nLine \"2\" & <3>", m.getString("Message"))
    }

    @Test
    fun replyVersionDefaultsToTheOldScript() {
        assertEquals(SheetsUploader.Reply(3, 1), SheetsUploader.parse("""{"ok":true,"added":3}"""))
        assertEquals(SheetsUploader.Reply(2, 2), SheetsUploader.parse("""{"ok":true,"added":2,"version":2}"""))
        assertTrue(runCatching { SheetsUploader.parse("""{"ok":false,"error":"bad token","version":2}""") }.exceptionOrNull() is IOException)
        assertTrue(runCatching { SheetsUploader.parse("<html>Sign in</html>") }.exceptionOrNull() is IOException)
    }

    // ---- File export ----

    @Test
    fun csvAddsAMessagesTable() {
        val out = ByteArrayOutputStream()
        CsvExporter.write(emptyList(), out, zone, messages)
        val text = out.toString(Charsets.UTF_8.name()).removePrefix("﻿")
        val lines = text.split("\r\n")
        assertEquals("", lines[1])
        assertEquals("Date,Time,Day,Type,Number,Name,Message", lines[2])
        assertEquals("2026-12-03,10:15:00,Thu,Received,+919876543210,Ravi,\"Reached, call me\"", lines[3])
        assertTrue(text.contains("\"Line 1\nLine \"\"2\"\" & <3>\""))

        // Without messages the file is as before.
        val plain = ByteArrayOutputStream()
        CsvExporter.write(emptyList(), plain, zone)
        assertFalse(plain.toString(Charsets.UTF_8.name()).contains("Message"))
    }

    @Test
    fun xlsxHasAMessagesSheetOnlyWithMessages() {
        fun entries(msgs: List<MessageRecord>): Map<String, String> {
            val out = ByteArrayOutputStream()
            XlsxExporter.write(emptyList(), out, zone, msgs)
            val map = mutableMapOf<String, String>()
            ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    map[e.name] = zip.readBytes().toString(Charsets.UTF_8)
                }
            }
            return map
        }
        val with = entries(messages)
        assertTrue(with.getValue("xl/workbook.xml").contains("""<sheet name="Messages" sheetId="3" r:id="rId3"/>"""))
        assertTrue(with.getValue("xl/_rels/workbook.xml.rels").contains("""Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles""""))
        assertTrue(with.getValue("[Content_Types].xml").contains("/xl/worksheets/sheet3.xml"))
        assertTrue(with.getValue("xl/worksheets/sheet3.xml").contains("Line &quot;2&quot; &amp; &lt;3&gt;"))

        val without = entries(emptyList())
        assertFalse("xl/worksheets/sheet3.xml" in without)
        assertFalse(without.getValue("xl/workbook.xml").contains("Messages"))
        assertFalse(without.getValue("[Content_Types].xml").contains("sheet3"))
    }

    // ---- Setup guide ----

    @Test
    fun guideNumberedStepsAreParsed() {
        val blocks = Markdown.parse("## Setup\n\n1. Open the sheet.\n2. Paste the **script**.\n\nDone.\n")
        assertEquals(
            listOf(Block.Version("Setup"), Block.Numbered(1, "Open the sheet."), Block.Numbered(2, "Paste the **script**."), Block.Paragraph("Done.")),
            blocks,
        )
    }
}
