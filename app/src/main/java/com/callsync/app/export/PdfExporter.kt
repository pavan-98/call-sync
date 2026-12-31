package com.callsync.app.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.callsync.app.data.CallRecord
import com.callsync.app.data.CallTypes
import com.callsync.app.data.Columns
import com.callsync.app.data.DaySummary
import com.callsync.app.data.MessageRecord
import com.callsync.app.data.MessageTypes
import java.io.OutputStream
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A4 PDF report: calls grouped by day (newest first), each day headed by its totals. With messages,
 * a "Text messages" section follows, also grouped by day.
 */
object PdfExporter {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 36f
    private const val ROW_H = 16f
    private const val DAY_H = 24f
    private const val TEXT_LINE_H = 11f
    /** Longer messages are cut off after this many lines. */
    private const val MAX_TEXT_LINES = 12

    private val DAY_TITLE = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)
    private val GENERATED = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)

    private data class Col(val title: String, val x: Float, val width: Float)

    private val cols = listOf(
        Col("Time", MARGIN, 48f),
        Col("Type", MARGIN + 48f, 120f),
        Col("Number", MARGIN + 168f, 110f),
        Col("Name", MARGIN + 278f, 185f),
        Col("Duration", MARGIN + 463f, 60f),
    )
    private val messageCols = cols.take(4)

    fun write(
        records: List<CallRecord>,
        out: OutputStream,
        zone: ZoneId = ZoneId.systemDefault(),
        messages: List<MessageRecord> = emptyList(),
    ) {
        val doc = PdfDocument()
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 16f; typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8f; color = Color.DKGRAY }
        val header = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; typeface = Typeface.DEFAULT_BOLD; color = Color.DKGRAY }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; color = Color.BLACK }
        val missed = Paint(body).apply { color = Color.rgb(0xC6, 0x28, 0x28) }
        val dayText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; typeface = Typeface.DEFAULT_BOLD; color = Color.rgb(0x0D, 0x2A, 0x80) }
        val dayFill = Paint().apply { color = Color.rgb(0xDC, 0xE6, 0xFF) }
        val line = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.5f }

        val generated = "Generated ${ZonedDateTime.now(zone).format(GENERATED)} · ${records.size} calls" +
            if (messages.isNotEmpty()) " · ${messages.size} messages" else ""
        // What the pages being drawn show: the calls, then the messages.
        var pageTitle = "Call Records"
        var pageCols = cols
        var pageNo = 0
        var page: PdfDocument.Page? = null
        lateinit var canvas: Canvas
        var y = 0f

        fun finishPage() {
            page?.let { doc.finishPage(it) }
            page = null
        }

        fun newPage() {
            finishPage()
            pageNo++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
            page = p
            canvas = p.canvas
            y = MARGIN + 14f
            canvas.drawText(pageTitle, MARGIN, y, title)
            canvas.drawText(generated, PAGE_W - MARGIN - small.measureText(generated), y, small)
            y += 18f
            for (c in pageCols) canvas.drawText(c.title, c.x, y, header)
            y += 5f
            canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, line)
            y += 4f
            val footer = "Page $pageNo"
            canvas.drawText(footer, PAGE_W - MARGIN - small.measureText(footer), PAGE_H - MARGIN / 2, small)
        }

        fun ensureSpace(h: Float) {
            if (page == null || y + h > PAGE_H - MARGIN) newPage()
        }

        newPage()
        if (records.isEmpty()) {
            y += ROW_H
            canvas.drawText("No calls recorded yet.", MARGIN, y, body)
        }

        val byDay = records.sortedByDescending { it.date }.groupBy { it.dateTime(zone).toLocalDate() }
        val summaries = DaySummary.of(records, zone).associateBy { it.day }
        for ((day, calls) in byDay) {
            ensureSpace(DAY_H + ROW_H)
            val s = summaries.getValue(day)
            y += 4f
            canvas.drawRect(MARGIN, y, PAGE_W - MARGIN, y + DAY_H - 6f, dayFill)
            val label = "${day.format(DAY_TITLE)}   ·   ${s.total} calls  ·  In ${s.incoming}  ·  Out ${s.outgoing}  ·  " +
                "Missed ${s.missed}  ·  Talk ${Columns.formatDuration(s.talkSec)}"
            canvas.drawText(fit(label, PAGE_W - 2 * MARGIN - 8f, dayText), MARGIN + 4f, y + 12.5f, dayText)
            y += DAY_H

            for (r in calls) {
                ensureSpace(ROW_H)
                val dt = r.dateTime(zone)
                val paint = if (r.type == CallTypes.MISSED) missed else body
                val values = listOf(
                    dt.format(Columns.TIME),
                    listOf(CallTypes.label(r.type), r.app).filter { it.isNotEmpty() }.joinToString(" · "),
                    r.number,
                    r.name,
                    Columns.formatDuration(r.durationSec),
                )
                y += ROW_H - 4f
                values.forEachIndexed { i, v -> canvas.drawText(fit(v, cols[i].width - 6f, paint), cols[i].x, y, paint) }
                y += 4f
                canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, line)
            }
        }

        if (messages.isNotEmpty()) {
            pageTitle = "Text messages"
            pageCols = messageCols
            newPage()
            val sent = Paint(body).apply { color = Color.rgb(0x15, 0x65, 0xC0) }
            val textX = cols[1].x
            val textWidth = PAGE_W - MARGIN - textX
            val messagesByDay = messages.sortedByDescending { it.date }.groupBy { it.dateTime(zone).toLocalDate() }
            for ((day, list) in messagesByDay) {
                ensureSpace(DAY_H + ROW_H + TEXT_LINE_H)
                y += 4f
                canvas.drawRect(MARGIN, y, PAGE_W - MARGIN, y + DAY_H - 6f, dayFill)
                val received = list.count { it.type == MessageTypes.RECEIVED }
                val label = "${day.format(DAY_TITLE)}   ·   ${list.size} messages  ·  Received $received  ·  Sent ${list.size - received}"
                canvas.drawText(fit(label, PAGE_W - 2 * MARGIN - 8f, dayText), MARGIN + 4f, y + 12.5f, dayText)
                y += DAY_H

                for (m in list) {
                    val lines = wrap(m.body, textWidth, body)
                    ensureSpace(ROW_H + lines.size * TEXT_LINE_H)
                    val paint = if (m.type == MessageTypes.SENT) sent else body
                    val values = listOf(m.dateTime(zone).format(Columns.TIME), MessageTypes.label(m.type), m.number, m.name)
                    y += ROW_H - 4f
                    values.forEachIndexed { i, v -> canvas.drawText(fit(v, messageCols[i].width - 6f, paint), messageCols[i].x, y, paint) }
                    for (text in lines) {
                        y += TEXT_LINE_H
                        canvas.drawText(text, textX, y, body)
                    }
                    y += 4f
                    canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, line)
                }
            }
        }
        finishPage()
        doc.writeTo(out)
        doc.close()
        out.flush()
    }

    /** [text] broken into lines that fit [maxWidth] (at most [MAX_TEXT_LINES]; the last one ends in "…" if cut). */
    private fun wrap(text: String, maxWidth: Float, paint: Paint): List<String> {
        val lines = ArrayList<String>()
        for (paragraph in text.replace("\r", "").split('\n')) {
            var current = ""
            for (word in paragraph.split(' ')) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = candidate
                    continue
                }
                if (current.isNotEmpty()) lines += current
                // A word wider than the line (e.g. a long link) is split.
                var rest = word
                while (paint.measureText(rest) > maxWidth && rest.length > 1) {
                    var end = rest.length
                    while (end > 1 && paint.measureText(rest, 0, end) > maxWidth) end--
                    lines += rest.substring(0, end)
                    rest = rest.substring(end)
                }
                current = rest
            }
            lines += current
        }
        while (lines.size > 1 && lines.last().isBlank()) lines.removeAt(lines.size - 1)
        if (lines.size <= MAX_TEXT_LINES) return lines
        return lines.take(MAX_TEXT_LINES - 1) + fit(lines[MAX_TEXT_LINES - 1] + "…", maxWidth, paint)
    }

    private fun fit(text: String, maxWidth: Float, paint: Paint): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 0 && paint.measureText(text, 0, end) + paint.measureText("…") > maxWidth) end--
        return text.substring(0, end) + "…"
    }
}
