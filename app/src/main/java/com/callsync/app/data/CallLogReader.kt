package com.callsync.app.data

import android.content.Context
import android.provider.CallLog

object CallLogReader {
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
        ) ?: return emptyList()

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
