package com.callsync.app.export

import com.callsync.app.data.CallRecord
import com.callsync.app.data.Columns
import com.callsync.app.data.DaySummary
import com.callsync.app.data.MessageColumns
import com.callsync.app.data.MessageRecord
import java.io.OutputStream
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes a minimal but valid Office Open XML workbook (.xlsx) without any third-party library.
 * Sheet 1 "Calls" has every call; sheet 2 "Daily Summary" has totals per day; with messages,
 * sheet 3 "Messages" has every text message.
 */
object XlsxExporter {
    private const val MAIN_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    fun write(
        records: List<CallRecord>,
        out: OutputStream,
        zone: ZoneId = ZoneId.systemDefault(),
        messages: List<MessageRecord> = emptyList(),
    ) {
        val calls = listOf(Columns.HEADERS) + records.map { Columns.cells(it, zone) }
        val summary = listOf(DaySummary.HEADERS) + DaySummary.of(records, zone).map { it.cells() }
        val names = buildList {
            add("Calls")
            add("Daily Summary")
            if (messages.isNotEmpty()) add("Messages")
        }

        val zip = ZipOutputStream(out)
        fun entry(name: String, content: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(content.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        entry("[Content_Types].xml", contentTypes(names.size))
        entry("_rels/.rels", rootRels())
        entry("xl/workbook.xml", workbook(names, calls.size))
        entry("xl/_rels/workbook.xml.rels", workbookRels(names.size))
        entry("xl/styles.xml", styles())
        entry("xl/worksheets/sheet1.xml", sheet(calls, listOf(12, 10, 6, 18, 18, 28, 10, 14, 16)))
        entry("xl/worksheets/sheet2.xml", sheet(summary, listOf(12, 6, 12, 10, 10, 10, 18, 11, 15)))
        if (messages.isNotEmpty()) {
            val rows = listOf(MessageColumns.HEADERS) + messages.map { MessageColumns.cells(it, zone) }
            entry("xl/worksheets/sheet3.xml", sheet(rows, listOf(12, 10, 6, 10, 18, 24, 80)))
        }
        zip.finish()
        zip.flush()
    }

    private fun contentTypes(sheets: Int) = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
""" + (1..sheets).joinToString("") {
        """<Override PartName="/xl/worksheets/sheet$it.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
"""
    } + """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""

    private fun rootRels() = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="$REL_NS/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun workbook(names: List<String>, callRows: Int) = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="$MAIN_NS" xmlns:r="$REL_NS">
<sheets>
""" + names.mapIndexed { i, name -> """<sheet name="${xml(name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>
""" }.joinToString("") + """</sheets>
<definedNames><definedName name="_xlnm._FilterDatabase" localSheetId="0" hidden="1">Calls!${'$'}A${'$'}1:${'$'}${XlsxExporter.colName(Columns.HEADERS.size - 1)}${'$'}$callRows</definedName></definedNames>
</workbook>"""

    private fun workbookRels(sheets: Int) = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
""" + (1..sheets).joinToString("") {
        """<Relationship Id="rId$it" Type="$REL_NS/worksheet" Target="worksheets/sheet$it.xml"/>
"""
    } + """<Relationship Id="rId${sheets + 1}" Type="$REL_NS/styles" Target="styles.xml"/>
</Relationships>"""

    private fun styles() = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="$MAIN_NS">
<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts>
<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFDCE6FF"/><bgColor indexed="64"/></patternFill></fill></fills>
<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/></cellXfs>
<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
</styleSheet>"""

    private fun sheet(rows: List<List<Any>>, widths: List<Int>): String {
        val lastCol = colName(rows.first().size - 1)
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""").append('\n')
        sb.append("""<worksheet xmlns="$MAIN_NS">""")
        sb.append("""<dimension ref="A1:$lastCol${rows.size}"/>""")
        sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        sb.append("<cols>")
        widths.forEachIndexed { i, w -> sb.append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""") }
        sb.append("</cols><sheetData>")
        rows.forEachIndexed { r, row ->
            val rowNum = r + 1
            sb.append("""<row r="$rowNum">""")
            row.forEachIndexed { c, value ->
                val ref = colName(c) + rowNum
                val style = if (r == 0) """ s="1"""" else ""
                when (value) {
                    is Number -> sb.append("""<c r="$ref"$style><v>$value</v></c>""")
                    else -> sb.append("""<c r="$ref" t="inlineStr"$style><is><t xml:space="preserve">${xml(value.toString())}</t></is></c>""")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData>")
        sb.append("""<autoFilter ref="A1:$lastCol${rows.size}"/>""")
        sb.append("</worksheet>")
        return sb.toString()
    }

    internal fun colName(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A' + rem))
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    internal fun xml(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when {
                ch == '&' -> sb.append("&amp;")
                ch == '<' -> sb.append("&lt;")
                ch == '>' -> sb.append("&gt;")
                ch == '"' -> sb.append("&quot;")
                ch == '\t' || ch == '\n' || ch == '\r' -> sb.append(ch)
                ch < ' ' || ch == '￾' || ch == '￿' -> Unit // not allowed in XML 1.0
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
