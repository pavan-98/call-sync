package com.callsync.app.remote

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/** One row of the shared sheet, shown exactly as the host recorded it (no time-zone conversion). */
data class RemoteCall(
    val dateText: String,
    val timeText: String,
    val type: String,
    val number: String,
    val name: String,
    val durationText: String,
    val durationSec: Long,
    /** Parsed date for grouping; null if the sheet's date couldn't be read. */
    val date: LocalDate?,
    val time: LocalTime?,
    /** The sheet's ID column, or date, time and number when there is none. */
    val id: String = "$dateText|$timeText|$number",
    /** The sheet (Source.id) this call came from; empty outside the receiver. */
    val sourceId: String = "",
    /** The sheet's Phone ID column: which host phone uploaded it, in a sheet shared by several. Empty in older sheets. */
    val phoneKey: String = "",
    /** The sheet's Phone column: the host's own name for itself. */
    val phoneName: String = "",
    /** The phone shown in the app (see [com.callsync.app.data.Phones]); set when the calls are loaded. */
    val phoneId: String = sourceId,
    /** The sheet's App column: "WhatsApp" or "WhatsApp video"; empty for phone calls and in older sheets. */
    val app: String = "",
) {
    /** Unique across phones: two sheets, or two phones in one sheet, can use the same IDs. */
    val uid: String get() = "$sourceId|$phoneKey|$id"

    val kind: Kind = Kind.of(type)

    /** Numbers the dialer can use: at least 3 digits and nothing like "Private / unknown". */
    val dialable: Boolean = number.count { it.isDigit() } >= 3 && number.all { it.isDigit() || it in "+*#-() ." }

    val title: String get() = name.ifBlank { number }

    /**
     * Same value for every call with this person, however the number was written. A WhatsApp call can
     * have a name only: then the name tells people apart.
     */
    val contactKey: String
        get() = if (app.isNotEmpty() && name.isNotBlank() && number.none { it.isDigit() }) "name:" + name.trim().lowercase(Locale.ROOT)
        else com.callsync.app.contact.PhoneNumbers.key(number)

    enum class Kind {
        INCOMING, OUTGOING, MISSED, REJECTED, OTHER;

        companion object {
            fun of(type: String): Kind = when (type.trim().lowercase(Locale.ROOT)) {
                "incoming", "answered elsewhere" -> INCOMING
                "outgoing" -> OUTGOING
                "missed" -> MISSED
                "rejected", "blocked" -> REJECTED
                else -> OTHER
            }
        }
    }
}

/** Turns the sheet's rows into calls, finding columns by their header names. */
object SheetTable {
    class MissingColumnsException : Exception("This sheet doesn't look like a Call Sync sheet (no Number column).")

    private val DATE_FORMATS = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("d/M/yyyy"),
        DateTimeFormatter.ofPattern("M/d/yyyy"),
        DateTimeFormatter.ofPattern("d-M-yyyy"),
    )
    internal val TIME_FORMAT = DateTimeFormatterBuilder().parseCaseInsensitive()
        .appendPattern("H:mm[:ss]").toFormatter(Locale.US)

    /** Newest first: by date, then time. */
    val NEWEST_FIRST: Comparator<RemoteCall> = compareByDescending<RemoteCall> { it.date }.thenByDescending { it.time }

    /** Newest calls first, each tagged with the phone ([sourceId]) whose sheet it came from. */
    fun toCalls(rows: List<List<String>>, sourceId: String = ""): List<RemoteCall> {
        if (rows.isEmpty()) throw MissingColumnsException()
        val header = rows.first().map { it.trim().lowercase(Locale.ROOT) }
        fun col(vararg names: String): Int = names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } } ?: -1

        val number = col("number", "phone", "phone number")
        if (number < 0) throw MissingColumnsException()
        val date = col("date")
        val time = col("time")
        val type = col("type")
        val name = col("name", "contact")
        val duration = col("duration")
        val durationSec = col("duration (sec)", "duration sec", "seconds")
        val id = col("id")
        val phoneKey = col("phone id")
        // Only next to "ID", as in Call Sync's own sheets: a sheet made by hand can use "App" for anything.
        val app = if (id >= 0) col("app") else -1
        // "Phone" can also mean the number in sheets made by hand; it names the host only next to "Phone ID".
        val phoneName = if (phoneKey >= 0) header.indexOf("phone").takeIf { it != number } ?: -1 else -1

        fun List<String>.at(i: Int) = if (i in indices) this[i].trim() else ""

        return rows.drop(1)
            .filter { r -> r.any { it.isNotBlank() } }
            .map { r ->
                val dateText = r.at(date)
                val timeText = r.at(time)
                val sec = r.at(durationSec).toDoubleOrNull()?.toLong() ?: parseDuration(r.at(duration))
                RemoteCall(
                    dateText = dateText,
                    timeText = timeText,
                    type = r.at(type),
                    number = r.at(number),
                    name = r.at(name),
                    durationText = r.at(duration).ifBlank { formatDuration(sec) },
                    durationSec = sec,
                    date = parseDate(dateText),
                    time = runCatching { LocalTime.parse(timeText, TIME_FORMAT) }.getOrNull(),
                    id = r.at(id).ifBlank { "$dateText|$timeText|${r.at(number)}" },
                    sourceId = sourceId,
                    phoneKey = r.at(phoneKey),
                    phoneName = r.at(phoneName),
                    app = r.at(app),
                )
            }
            .sortedWith(NEWEST_FIRST)
    }

    /** The calls of several phones in one list, newest first. Equal times keep the phones' order. */
    fun combine(lists: List<List<RemoteCall>>): List<RemoteCall> = when (lists.size) {
        0 -> emptyList()
        1 -> lists.first()
        else -> lists.flatten().sortedWith(NEWEST_FIRST)
    }

    internal fun parseDate(text: String): LocalDate? =
        DATE_FORMATS.firstNotNullOfOrNull { f -> runCatching { LocalDate.parse(text, f) }.getOrNull() }

    private fun parseDuration(text: String): Long {
        val parts = text.split(":").map { it.trim().toLongOrNull() ?: return 0 }
        return parts.fold(0L) { acc, p -> acc * 60 + p }
    }

    fun formatDuration(sec: Long): String =
        if (sec >= 3600) String.format(Locale.US, "%d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
        else String.format(Locale.US, "%d:%02d", sec / 60, sec % 60)
}
