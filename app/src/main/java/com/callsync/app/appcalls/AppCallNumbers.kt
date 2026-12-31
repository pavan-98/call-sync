package com.callsync.app.appcalls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.callsync.app.contact.PhoneNumbers
import com.callsync.app.data.CallDatabase
import com.callsync.app.diag.AppLog

/**
 * WhatsApp only shows the name of a saved contact. This finds the number: in the contacts (if allowed),
 * else from phone calls with that name. A name with several numbers is left without one, not guessed.
 */
object AppCallNumbers {
    /** Written as the number when it isn't known, as for a text message without one. */
    const val UNKNOWN = "Unknown"

    /** The entry WhatsApp adds to a contact for calling it; DATA1 is "919876543210@s.whatsapp.net". */
    private const val WHATSAPP_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"

    fun contactsAllowed(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun find(context: Context, name: String): String? {
        if (name.isEmpty()) return null
        if (contactsAllowed(context)) {
            val whatsApp = lookUp(
                context, ContactsContract.Data.CONTENT_URI, ContactsContract.Data.DATA1,
                "${ContactsContract.Data.DISPLAY_NAME} = ? AND ${ContactsContract.Data.MIMETYPE} = ?", arrayOf(name, WHATSAPP_CALL),
            ).mapNotNull(::fromJid)
            single(whatsApp)?.let { return it }
            val phone = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            single(lookUp(context, phone, ContactsContract.CommonDataKinds.Phone.NUMBER, "${ContactsContract.Data.DISPLAY_NAME} = ?", arrayOf(name)))
                ?.let { return it }
        }
        return CallDatabase.get(context).numberOf(name)
    }

    /** "919876543210@s.whatsapp.net" → "+919876543210"; null for anything else, such as a group. */
    fun fromJid(jid: String): String? =
        jid.substringBefore('@').takeIf { d -> jid.endsWith("@s.whatsapp.net") && d.length >= 7 && d.all { it.isDigit() } }?.let { "+$it" }

    /** The one number in [numbers], which may be there several times, written differently. */
    fun single(numbers: List<String>): String? = numbers.firstOrNull()?.takeIf { numbers.distinctBy(PhoneNumbers::key).size == 1 }

    private fun lookUp(context: Context, uri: Uri, column: String, where: String, args: Array<String>): List<String> = runCatching {
        context.contentResolver.query(uri, arrayOf(column), where, args, null)?.use { c ->
            List(c.count) { c.moveToPosition(it); c.getString(0)?.trim().orEmpty() }.filter { it.isNotEmpty() }
        }.orEmpty()
    }.onFailure { AppLog.w(AppLog.HOST, "Couldn't look a number up in the contacts", it) }.getOrDefault(emptyList())
}
