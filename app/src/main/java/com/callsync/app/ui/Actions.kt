package com.callsync.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.callsync.app.contact.PhoneNumbers
import com.callsync.app.data.Messenger
import com.callsync.app.data.Settings
import java.io.File

/** Things the call log can do with a number, by handing over to the phone's own apps. */
object Actions {
    /**
     * Calls the number. With "Call directly" on and the phone permission granted the call starts at once;
     * otherwise the phone app opens with the number filled in and the user presses call.
     */
    fun dial(context: Context, number: String) {
        val uri = Uri.parse("tel:" + Uri.encode(number))
        if (Settings(context).directCall && canCallDirectly(context)) {
            try {
                context.startActivity(Intent(Intent.ACTION_CALL, uri))
                return
            } catch (e: SecurityException) {
                // Permission was taken away in the meantime: fall back to the dialer.
            } catch (e: ActivityNotFoundException) {
                // No app handles direct calls: fall back to the dialer.
            }
        }
        start(context, Intent(Intent.ACTION_DIAL, uri), "No phone app found")
    }

    fun canCallDirectly(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    fun sms(context: Context, number: String, text: String = "") {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)))
        if (text.isNotEmpty()) intent.putExtra("sms_body", text)
        start(context, intent, "No messaging app found")
    }

    fun whatsapp(context: Context, number: String, text: String = "") {
        val digits = PhoneNumbers.whatsappDigits(number, Settings(context).countryCode)
        if (digits == null) {
            toast(context, "Set your country code in Settings to use WhatsApp with this number.")
            return
        }
        val url = "https://wa.me/$digits" + if (text.isNotEmpty()) "?text=" + Uri.encode(text) else ""
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)), "WhatsApp isn't installed")
    }

    fun message(context: Context, messenger: Messenger, number: String, text: String = "") = when (messenger) {
        Messenger.SMS -> sms(context, number, text)
        Messenger.WHATSAPP -> whatsapp(context, number, text)
    }

    fun copy(context: Context, number: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("Phone number", number))
        // Android 13+ shows its own confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) toast(context, "Number copied")
    }

    fun share(context: Context, number: String, name: String) {
        val text = if (name.isBlank()) number else "$name: $number"
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        start(context, Intent.createChooser(send, "Share number"), "No app to share with")
    }

    fun addContact(context: Context, number: String, name: String) {
        val intent = Intent(ContactsContract.Intents.Insert.ACTION)
            .setType(ContactsContract.RawContacts.CONTENT_TYPE)
            .putExtra(ContactsContract.Intents.Insert.PHONE, number)
        if (name.isNotBlank()) intent.putExtra(ContactsContract.Intents.Insert.NAME, name)
        start(context, intent, "No contacts app found")
    }

    fun openUrl(context: Context, url: String) =
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)), "No browser found")

    /**
     * Opens Android's installer for a downloaded update. If Call Sync may not install apps yet, the
     * installer asks for that itself in a pop-up and then carries on with the install.
     */
    fun installApk(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        start(context, intent, "Couldn't open the installer")
    }

    /** Sends the saved diagnostic log through an app the user picks (e-mail, WhatsApp, Drive…). */
    fun shareLog(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri) // lets the app picker read it too
        start(context, Intent.createChooser(send, "Share diagnostic log"), "No app to share with")
    }

    /** Android's notification settings for this app. */
    fun openNotificationSettings(context: Context) = start(
        context,
        Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        "Open Settings → Apps → Call Sync → Notifications",
    )

    /** Android's switch for notification access: Call Sync's own page on Android 11 and later, else the list of apps. */
    fun openNotificationAccess(context: Context) {
        val list = Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 30) {
            val own = Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    AndroidSettings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    com.callsync.app.appcalls.WhatsAppCallListener.component(context).flattenToString(),
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(own)
                return
            } catch (e: ActivityNotFoundException) {
                // Some phones don't have that page: open the list.
            } catch (e: SecurityException) {
                // The same.
            }
        }
        start(context, list, "Open Settings and search for Notification access")
    }

    /** Android's page for this app, where permissions can be allowed. */
    fun openAppSettings(context: Context) = start(
        context,
        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        "Open Settings → Apps → Call Sync → Permissions",
    )

    private fun start(context: Context, intent: Intent, failMessage: String) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast(context, failMessage)
        } catch (e: SecurityException) {
            toast(context, failMessage)
        }
    }

    private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}
