package com.callsync.app.remote

import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** One row of the sheet's Messages tab, shown exactly as the host recorded it. */
data class RemoteMessage(
    val dateText: String,
    val timeText: String,
    /** "Received" or "Sent". */
    val type: String,
    val number: String,
    val name: String,
    val text: String,
    val date: LocalDate?,
    val time: LocalTime?,
    val id: String = "$dateText|$timeText|$number",
    val sourceId: String = "",
    val phoneKey: String = "",
    val phoneName: String = "",
    val phoneId: String = sourceId,
) {
    val uid: String get() = "$sourceId|$phoneKey|$id"

    val sent: Boolean get() = type.trim().lowercase(Locale.ROOT) == "sent"

    val dialable: Boolean = number.count { it.isDigit() } >= 3 && number.all { it.isDigit() || it in "+*#-() ." }

    val title: String get() = name.ifBlank { number }

    val contactKey: String get() = com.callsync.app.contact.PhoneNumbers.key(number)

    /** The same person as a call, for the actions sheet (call, SMS, WhatsApp, copy…). */
    fun asCall(): RemoteCall = RemoteCall(
        dateText = dateText, timeText = timeText, type = "", number = number, name = name,
        durationText = "", durationSec = 0, date = date, time = time, id = id,
        sourceId = sourceId, phoneKey = phoneKey, phoneName = phoneName, phoneId = phoneId,
    )
}

/** Turns the Messages tab's rows into messages, finding columns by their header names. */
object MessageTable {
    /** The tab isn't a Call Sync Messages tab (Google gives the first tab when a sheet has no Messages tab). */
    class NotMessagesException : Exception("This sheet has no Messages tab.")

    val NEWEST_FIRST: Comparator<RemoteMessage> = compareByDescending<RemoteMessage> { it.date }.thenByDescending { it.time }

    /** Whether [header] (the first row) is a Messages tab. */
    fun isMessages(header: List<String>?): Boolean {
        val h = header.orEmpty().map { it.trim().lowercase(Locale.ROOT) }
        return "message" in h && "number" in h
    }

    fun toMessages(rows: List<List<String>>, sourceId: String = ""): List<RemoteMessage> {
        if (!isMessages(rows.firstOrNull())) throw NotMessagesException()
        val header = rows.first().map { it.trim().lowercase(Locale.ROOT) }
        fun col(name: String) = header.indexOf(name)
        val date = col("date")
        val time = col("time")
        val type = col("type")
        val number = col("number")
        val name = col("name")
        val text = col("message")
        val id = col("id")
        val phoneKey = col("phone id")
        val phoneName = col("phone")

        fun List<String>.at(i: Int) = if (i in indices) this[i].trim() else ""

        return rows.drop(1)
            .filter { r -> r.any { it.isNotBlank() } }
            .map { r ->
                val dateText = r.at(date)
                val timeText = r.at(time)
                // Text starting with "=" is stored with a leading apostrophe; Google usually hides it, but not always.
                val body = (if (text in r.indices) r[text] else "").let { if (it.startsWith("'=")) it.drop(1) else it }
                RemoteMessage(
                    dateText = dateText,
                    timeText = timeText,
                    type = r.at(type),
                    number = r.at(number),
                    name = r.at(name),
                    text = body.trim(),
                    date = SheetTable.parseDate(dateText),
                    time = runCatching { LocalTime.parse(timeText, SheetTable.TIME_FORMAT) }.getOrNull(),
                    id = r.at(id).ifBlank { "$dateText|$timeText|${r.at(number)}" },
                    sourceId = sourceId,
                    phoneKey = r.at(phoneKey),
                    phoneName = r.at(phoneName),
                )
            }
            .sortedWith(NEWEST_FIRST)
    }
}
