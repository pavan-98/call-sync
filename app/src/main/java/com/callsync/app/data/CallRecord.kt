package com.callsync.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One entry from the phone's call log. Plain Kotlin so exporters can be unit-tested on the JVM. */
data class CallRecord(
    /** Start of the call, epoch milliseconds. */
    val date: Long,
    val number: String,
    val name: String,
    /** One of the [CallTypes] values (same numbers as android.provider.CallLog.Calls.TYPE). */
    val type: Int,
    val durationSec: Long,
    /** The app the call was made with, e.g. "WhatsApp" or "WhatsApp video"; empty for a phone call. */
    val app: String = "",
) {
    /** Stable id used to avoid duplicates (in the local database and in Google Sheets). */
    val key: String get() = "${date}_$number"

    fun dateTime(zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(date).atZone(zone)
}

object CallTypes {
    const val INCOMING = 1
    const val OUTGOING = 2
    const val MISSED = 3
    const val VOICEMAIL = 4
    const val REJECTED = 5
    const val BLOCKED = 6
    const val ANSWERED_EXTERNALLY = 7

    fun label(type: Int): String = when (type) {
        INCOMING -> "Incoming"
        OUTGOING -> "Outgoing"
        MISSED -> "Missed"
        VOICEMAIL -> "Voicemail"
        REJECTED -> "Rejected"
        BLOCKED -> "Blocked"
        ANSWERED_EXTERNALLY -> "Answered elsewhere"
        else -> "Other"
    }
}

/** Column layout shared by every export format and the Google Sheets upload. */
object Columns {
    val HEADERS = listOf("Date", "Time", "Day", "Type", "Number", "Name", "Duration", "Duration (sec)", "App")

    val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
    val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)

    /** Cell values in [HEADERS] order. Strings stay strings; the seconds are a number. */
    fun cells(r: CallRecord, zone: ZoneId): List<Any> {
        val dt = r.dateTime(zone)
        return listOf(
            dt.format(DATE),
            dt.format(TIME),
            dt.format(DAY),
            CallTypes.label(r.type),
            r.number,
            r.name,
            formatDuration(r.durationSec),
            r.durationSec,
            r.app,
        )
    }

    fun formatDuration(sec: Long): String =
        String.format(Locale.US, "%d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
}

/** Per-day totals, used for the Excel "Daily Summary" sheet and the PDF day headers. */
data class DaySummary(
    val day: LocalDate,
    val total: Int,
    val incoming: Int,
    val outgoing: Int,
    val missed: Int,
    val rejected: Int,
    val talkSec: Long,
) {
    companion object {
        val HEADERS = listOf("Date", "Day", "Total calls", "Incoming", "Outgoing", "Missed", "Rejected / blocked", "Talk time", "Talk time (sec)")

        /** Groups records by local day, newest day first. */
        fun of(records: List<CallRecord>, zone: ZoneId): List<DaySummary> =
            records.groupBy { it.dateTime(zone).toLocalDate() }
                .map { (day, calls) ->
                    DaySummary(
                        day = day,
                        total = calls.size,
                        incoming = calls.count { it.type == CallTypes.INCOMING || it.type == CallTypes.ANSWERED_EXTERNALLY },
                        outgoing = calls.count { it.type == CallTypes.OUTGOING },
                        missed = calls.count { it.type == CallTypes.MISSED },
                        rejected = calls.count { it.type == CallTypes.REJECTED || it.type == CallTypes.BLOCKED },
                        talkSec = calls.sumOf { it.durationSec },
                    )
                }
                .sortedByDescending { it.day }
    }

    fun cells(): List<Any> = listOf(
        day.format(Columns.DATE),
        day.format(Columns.DAY),
        total, incoming, outgoing, missed, rejected,
        Columns.formatDuration(talkSec),
        talkSec,
    )
}
