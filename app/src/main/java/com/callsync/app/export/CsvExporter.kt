package com.callsync.app.export

import com.callsync.app.data.CallRecord
import com.callsync.app.data.Columns
import com.callsync.app.data.MessageColumns
import com.callsync.app.data.MessageRecord
import java.io.OutputStream
import java.time.ZoneId

/** Every call in one table; with [messages], an empty line and a second table with the text messages follow. */
object CsvExporter {
    fun write(
        records: List<CallRecord>,
        out: OutputStream,
        zone: ZoneId = ZoneId.systemDefault(),
        messages: List<MessageRecord> = emptyList(),
    ) {
        val w = out.bufferedWriter(Charsets.UTF_8)
        // Byte-order mark so Excel opens non-English contact names correctly.
        w.write("\uFEFF")
        w.write(Columns.HEADERS.joinToString(",") { escape(it) })
        w.write("\r\n")
        for (r in records) {
            w.write(Columns.cells(r, zone).joinToString(",") { escape(it.toString()) })
            w.write("\r\n")
        }
        if (messages.isNotEmpty()) {
            w.write("\r\n")
            w.write(MessageColumns.HEADERS.joinToString(",") { escape(it) })
            w.write("\r\n")
            for (m in messages) {
                w.write(MessageColumns.cells(m, zone).joinToString(",") { escape(it.toString()) })
                w.write("\r\n")
            }
        }
        w.flush()
    }

    internal fun escape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
}
