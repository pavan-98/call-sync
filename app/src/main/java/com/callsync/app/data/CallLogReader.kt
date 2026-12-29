package com.callsync.app.data

import android.content.Context
import android.provider.CallLog
import com.callsync.app.diag.AppLog

object CallLogReader {
    /** When the newest call up to [notAfter] in the phone's own call log was, or null if there is none or it can't be read. */
    fun newest(context: Context, notAfter: Long): Long? = context.contentResolver
        .query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.DATE), "${CallLog.Calls.DATE} <= ?", arrayOf(notAfter.toString()), "${CallLog.Calls.DATE} DESC")
        ?.use { if (it.moveToFirst()) it.getLong(0) else null }

    /** Reads calls from the phone's call log that started at or after [sinceMillis]. */
    fun readSince(context: Context, sinceMillis: Long): List<CallRecord> {
        val projection = arrayOf(
            CallLog.Calls.DATE,
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DURATION,
        )
        val cursor = context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            "${CallLog.Calls.DATE} >= ?",
            arrayOf(sinceMillis.toString()),
            "${CallLog.Calls.DATE} ASC",
        ) ?: run {
            AppLog.w(AppLog.HOST, "Android gave no answer when asked for the call log")
            return emptyList()
        }

        return cursor.use { c ->
            val list = ArrayList<CallRecord>(c.count)
            while (c.moveToNext()) {
                val number = c.getString(1)?.trim().orEmpty()
                list += CallRecord(
                    date = c.getLong(0),
                    number = number.ifEmpty { "Private / unknown" },
                    name = c.getString(2)?.trim().orEmpty(),
                    type = c.getInt(3),
                    durationSec = c.getLong(4),
                )
            }
            list
        }
    }
}
