package com.callsync.app.data

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** One text message (SMS) from the phone. Plain Kotlin so exporters can be unit-tested on the JVM. */
data class MessageRecord(
    /** When it was received or sent, epoch milliseconds. */
    val date: Long,
    val number: String,
    /** Contact name, taken from calls with the same number (SMS itself has none). */
    val name: String,
    /** One of the [MessageTypes] values (same numbers as android.provider.Telephony.Sms.MESSAGE_TYPE_*). */
    val type: Int,
    val body: String,
) {
    /**
     * Stable id used to avoid duplicates (in the local database and in Google Sheets). Android's own
     * row id changes when messages are restored on a new phone, so the time, number, direction and
     * text are used instead.
     */
    val key: String get() = "m${date}_${number}_${type}_${Integer.toHexString(body.hashCode())}"

    fun dateTime(zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(date).atZone(zone)
}

object MessageTypes {
    const val RECEIVED = 1
    const val SENT = 2

    fun label(type: Int): String = when (type) {
        RECEIVED -> "Received"
        SENT -> "Sent"
        else -> "Other"
    }
}

/** Column layout for messages, shared by every export format and the Google Sheets upload. */
object MessageColumns {
    val HEADERS = listOf("Date", "Time", "Day", "Type", "Number", "Name", "Message")

    fun cells(m: MessageRecord, zone: ZoneId): List<Any> {
        val dt = m.dateTime(zone)
        return listOf(
            dt.format(Columns.DATE),
            dt.format(Columns.TIME),
            dt.format(Columns.DAY),
            MessageTypes.label(m.type),
            m.number,
            m.name,
            m.body,
        )
    }
}
