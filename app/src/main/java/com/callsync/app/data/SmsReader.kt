package com.callsync.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.callsync.app.diag.AppLog

/** Host: reads text messages (received and sent SMS) from the phone. */
object SmsReader {
    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /** Permissions asked for when messages are turned on: reading them, and hearing about new ones straight away. */
    val PERMISSIONS = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    /** Received and sent messages at or after [sinceMillis], oldest first. Names are left empty. */
    fun readSince(context: Context, sinceMillis: Long): List<MessageRecord> {
        if (!hasPermission(context)) return emptyList()
        val projection = arrayOf(Telephony.Sms.DATE, Telephony.Sms.ADDRESS, Telephony.Sms.TYPE, Telephony.Sms.BODY)
        val cursor = runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                "${Telephony.Sms.DATE} >= ? AND ${Telephony.Sms.TYPE} IN (?, ?)",
                arrayOf(sinceMillis.toString(), MessageTypes.RECEIVED.toString(), MessageTypes.SENT.toString()),
                "${Telephony.Sms.DATE} ASC",
            )
        }.onFailure { AppLog.w(AppLog.HOST, "Couldn't read the text messages", it) }.getOrNull() ?: return emptyList()

        return cursor.use { c ->
            val list = ArrayList<MessageRecord>(c.count)
            while (c.moveToNext()) {
                val number = c.getString(1)?.trim().orEmpty()
                list += MessageRecord(
                    date = c.getLong(0),
                    number = number.ifEmpty { "Unknown" },
                    name = "",
                    type = c.getInt(2),
                    body = c.getString(3).orEmpty(),
                )
            }
            list
        }
    }
}
