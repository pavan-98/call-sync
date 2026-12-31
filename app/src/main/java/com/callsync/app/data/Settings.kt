package com.callsync.app.data

import android.content.Context
import androidx.core.content.edit
import com.callsync.app.export.ExportFormat
import org.json.JSONArray

enum class Role { HOST, RECEIVER }

enum class ThemeMode(val label: String) { SYSTEM("System default"), LIGHT("Light"), DARK("Dark") }

/** The look of the app: standard Material 3, or Material 3 Expressive (rounder shapes, bolder titles, springier motion). */
enum class ThemeStyle(val label: String) { STANDARD("Material 3"), EXPRESSIVE("Material 3 Expressive") }

/** How a message is sent from the receiver's call log. */
enum class Messenger(val label: String) { SMS("SMS"), WHATSAPP("WhatsApp") }

/** What swiping a call to the left does. */
enum class SwipeLeftAction(val label: String) {
    OPTIONS("Show message options"),
    SMS("Open SMS"),
    WHATSAPP("Open WhatsApp"),
}

/** Host: how often new calls are uploaded in the background. [minutes] = null means once a day at the chosen time. */
enum class UploadInterval(val label: String, val minutes: Int?) {
    MIN_15("Every 15 minutes", 15),
    MIN_30("Every 30 minutes", 30),
    HOUR("Every hour", 60),
    DAILY("Once a day", null),
}

/** Receiver: how often the sheet is checked in the background. */
enum class CheckInterval(val label: String, val minutes: Int) {
    MIN_15("Every 15 minutes", 15),
    MIN_30("Every 30 minutes", 30),
    HOUR("Every hour", 60),
}

/** Receiver: which new calls raise a notification. */
enum class AlertMode(val label: String) {
    MISSED("Missed calls"),
    ALL("All new calls"),
    OFF("Off"),
}

class Settings(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** What this phone does: uploads its own calls (HOST) or shows calls from a shared sheet (RECEIVER). Null until chosen. */
    var role: Role?
        get() = prefs.getString("role", null)?.let { runCatching { Role.valueOf(it) }.getOrNull() }
        set(v) = prefs.edit { putString("role", v?.name) }

    /** Receiver: the host phones it follows (at most [Source.MAX]), in the order they were added. */
    var receiverSources: List<Source>
        get() = Source.listFromJson(prefs.getString("receiver_sources", null))
        set(v) = prefs.edit { putString("receiver_sources", Source.listToJson(v)) }

    /** Receiver: the phone the call log opens on; empty = all phones together. */
    var receiverDefaultSource: String
        get() = prefs.getString("receiver_default_source", null).orEmpty()
        set(v) = prefs.edit { putString("receiver_default_source", v) }

    /** Receiver: when any phone's sheet was last downloaded successfully. */
    var receiverLastFetch: Long
        get() = prefs.getLong("receiver_last_fetch", 0L)
        set(v) = prefs.edit { putLong("receiver_last_fetch", v) }

    /**
     * Receiver, versions up to 1.4: the one sheet it followed. Only read to move it into
     * [receiverSources] (see ReceiverRepository.migrate), then removed.
     */
    class LegacySheet(val link: String, val tabParam: String, val lastFetch: Long, val lastFullFetch: Long)

    val legacySheet: LegacySheet?
        get() = prefs.getString("receiver_link", null)?.trim()?.takeIf { it.isNotEmpty() }?.let { link ->
            LegacySheet(
                link = link,
                tabParam = prefs.getString("receiver_tab_param", null).orEmpty(),
                lastFetch = prefs.getLong("receiver_last_fetch", 0L),
                lastFullFetch = prefs.getLong("receiver_last_full_fetch", 0L),
            )
        }

    fun clearLegacySheet() = prefs.edit {
        remove("receiver_link")
        remove("receiver_tab_param")
        remove("receiver_last_full_fetch")
    }

    /** Receiver: notify about new calls found by the background check. */
    var alertMode: AlertMode
        get() = enumPref("alert_mode", AlertMode.MISSED)
        set(v) = prefs.edit { putString("alert_mode", v.name) }

    var checkInterval: CheckInterval
        get() = enumPref("check_interval", CheckInterval.MIN_15)
        set(v) = prefs.edit { putString("check_interval", v.name) }

    /** Receiver: notify about new text messages (received ones) found by the background check. */
    var messageAlerts: Boolean
        get() = prefs.getBoolean("message_alerts", true)
        set(v) = prefs.edit { putBoolean("message_alerts", v) }

    /** Receiver: messages announced since the app was last opened, one line each (newest first). */
    var pendingMessageAlerts: List<String>
        get() = prefs.getString("pending_message_alerts", null)?.let { json ->
            runCatching { JSONArray(json).let { a -> List(a.length()) { a.getString(it) } } }.getOrNull()
        }.orEmpty()
        set(v) = prefs.edit { putString("pending_message_alerts", JSONArray(v).toString()) }

    /** Whether the first-start welcome (with the setup steps) has been shown. */
    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) = prefs.edit { putBoolean("onboarded", v) }

    /** Receiver: whether the notification permission has been asked for once (so it isn't asked again and again). */
    var askedNotificationPermission: Boolean
        get() = prefs.getBoolean("asked_notification_permission", false)
        set(v) = prefs.edit { putBoolean("asked_notification_permission", v) }

    /** Receiver: calls announced since the app was last opened, one line each (newest first). */
    var pendingAlerts: List<String>
        get() = prefs.getString("pending_alerts", null)?.let { json ->
            runCatching { JSONArray(json).let { a -> List(a.length()) { a.getString(it) } } }.getOrNull()
        }.orEmpty()
        set(v) = prefs.edit { putString("pending_alerts", JSONArray(v).toString()) }

    var theme: ThemeMode
        get() = enumPref("theme", ThemeMode.SYSTEM)
        set(v) = prefs.edit { putString("theme", v.name) }

    var themeStyle: ThemeStyle
        get() = enumPref("theme_style", ThemeStyle.STANDARD)
        set(v) = prefs.edit { putString("theme_style", v.name) }

    /** Receiver: download new calls when the app is opened. */
    var receiverSyncOnOpen: Boolean
        get() = prefs.getBoolean("receiver_sync_on_open", true)
        set(v) = prefs.edit { putBoolean("receiver_sync_on_open", v) }

    /** Receiver: swipe right to call, swipe left to message. */
    var swipeActions: Boolean
        get() = prefs.getBoolean("swipe_actions", true)
        set(v) = prefs.edit { putBoolean("swipe_actions", v) }

    /** Receiver: start calls straight away (needs the phone permission) instead of opening the dialer. */
    var directCall: Boolean
        get() = prefs.getBoolean("direct_call", false)
        set(v) = prefs.edit { putBoolean("direct_call", v) }

    var swipeLeftAction: SwipeLeftAction
        get() = enumPref("swipe_left", SwipeLeftAction.OPTIONS)
        set(v) = prefs.edit { putString("swipe_left", v.name) }

    /** Last messenger chosen in the message options. */
    var messenger: Messenger
        get() = enumPref("messenger", Messenger.SMS)
        set(v) = prefs.edit { putString("messenger", v.name) }

    /** Country calling code (e.g. "+91") added to local numbers for WhatsApp. Empty = not set. */
    var countryCode: String
        get() = prefs.getString("country_code", null).orEmpty()
        set(v) = prefs.edit { putString("country_code", v.trim()) }

    val hasCountryCode: Boolean get() = prefs.contains("country_code")

    /** Ready-made messages offered in the message options. */
    var quickTexts: List<String>
        get() = prefs.getString("quick_texts", null)?.let { json ->
            runCatching { JSONArray(json).let { a -> List(a.length()) { a.getString(it) } } }.getOrNull()
        } ?: DEFAULT_QUICK_TEXTS
        set(v) = prefs.edit { putString("quick_texts", JSONArray(v.map { it.trim() }.filter { it.isNotEmpty() }).toString()) }

    fun resetQuickTexts() = prefs.edit { remove("quick_texts") }

    var autoUpdateCheck: Boolean
        get() = prefs.getBoolean("auto_update_check", true)
        set(v) = prefs.edit { putBoolean("auto_update_check", v) }

    var lastUpdateCheck: Long
        get() = prefs.getLong("last_update_check", 0L)
        set(v) = prefs.edit { putLong("last_update_check", v) }

    private inline fun <reified T : Enum<T>> enumPref(key: String, default: T): T =
        prefs.getString(key, null)?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default

    /** Folder picked with the system file picker (a tree URI), or null to keep the file inside the app only. */
    var folderUri: String?
        get() = prefs.getString("folder_uri", null)
        set(v) = prefs.edit { putString("folder_uri", v); remove("document_uri") }

    /** The document created inside [folderUri]; remembered so the same file is overwritten every day. */
    var documentUri: String?
        get() = prefs.getString("document_uri", null)
        set(v) = prefs.edit { putString("document_uri", v) }

    var format: ExportFormat
        get() = runCatching { ExportFormat.valueOf(prefs.getString("format", null)!!) }.getOrDefault(ExportFormat.XLSX)
        set(v) = prefs.edit { putString("format", v.name); remove("document_uri") }

    var fileBaseName: String
        get() = prefs.getString("file_name", null) ?: "CallRecords"
        set(v) = prefs.edit { putString("file_name", v); remove("document_uri") }

    val fileName: String get() = "${sanitize(fileBaseName)}.${format.extension}"

    var autoSync: Boolean
        get() = prefs.getBoolean("auto_sync", true)
        set(v) = prefs.edit { putBoolean("auto_sync", v) }

    var uploadInterval: UploadInterval
        get() = enumPref("upload_interval", UploadInterval.MIN_30)
        set(v) = prefs.edit { putString("upload_interval", v.name) }

    /** Host: also upload shortly after each call ends (Android tells the app when the call log changes). */
    var uploadAfterCall: Boolean
        get() = prefs.getBoolean("upload_after_call", true)
        set(v) = prefs.edit { putBoolean("upload_after_call", v) }

    var syncHour: Int
        get() = prefs.getInt("sync_hour", 23)
        set(v) = prefs.edit { putInt("sync_hour", v) }

    var syncMinute: Int
        get() = prefs.getInt("sync_minute", 50)
        set(v) = prefs.edit { putInt("sync_minute", v) }

    /** Google Apps Script web-app URL (see apps-script/Code.gs). Empty = no upload. */
    var sheetsUrl: String
        get() = prefs.getString("sheets_url", null).orEmpty()
        set(v) = prefs.edit { putString("sheets_url", v.trim()) }

    /** Host: this phone's name in the sheet's Phone column, so several phones can share one sheet. */
    var phoneName: String
        get() = prefs.getString("phone_name", null)?.trim()?.ifEmpty { null } ?: defaultPhoneName()
        set(v) = prefs.edit { putString("phone_name", v.trim()) }

    /**
     * Host: written next to every row in the sheet, so receivers keep this phone's calls together. It
     * stays the same when the phone is renamed. Made once, from Android's id for this app on this device
     * (hashed), so it also stays the same after reinstalling the app or clearing its data. Phones that
     * already have one keep it. Can be changed to carry on as another install of the same phone.
     */
    var phoneId: String
        get() = prefs.getString("phone_id", null) ?: devicePhoneId().also { id -> prefs.edit { putString("phone_id", id) } }
        set(v) = prefs.edit { putString("phone_id", v.trim()) }

    private fun devicePhoneId(): String {
        val androidId = runCatching {
            android.provider.Settings.Secure.getString(appContext.contentResolver, android.provider.Settings.Secure.ANDROID_ID)
        }.getOrNull()?.trim().orEmpty()
        return PhoneIds.fromDevice(androidId) ?: PhoneIds.random()
    }

    /** Host: also read text messages and upload them to the Google Sheet. */
    var syncMessages: Boolean
        get() = prefs.getBoolean("sync_messages", false)
        set(v) = prefs.edit { putBoolean("sync_messages", v) }

    /** Host: whether the "Also sync text messages?" question has been answered. */
    var askedMessages: Boolean
        get() = prefs.getBoolean("asked_messages", false)
        set(v) = prefs.edit { putBoolean("asked_messages", v) }

    /** Host: also record WhatsApp calls, from WhatsApp's notifications (needs notification access). */
    var syncWhatsAppCalls: Boolean
        get() = prefs.getBoolean("sync_whatsapp_calls", false)
        set(v) = prefs.edit { putBoolean("sync_whatsapp_calls", v) }

    /** Host: how many calls made with other apps the file holds. More in the database: write the file again. */
    var fileAppCalls: Int
        get() = prefs.getInt("file_app_calls", 0)
        set(v) = prefs.edit { putInt("file_app_calls", v) }

    /** Host: when Android last connected Call Sync to the notifications; 0 = never. */
    var notificationsConnectedAt: Long
        get() = prefs.getLong("notifications_connected_at", 0L)
        set(v) = prefs.edit { putLong("notifications_connected_at", v) }

    /** Host: put the text messages in the Excel, CSV or PDF file too. */
    var fileIncludesMessages: Boolean
        get() = prefs.getBoolean("file_includes_messages", false)
        set(v) = prefs.edit { putBoolean("file_includes_messages", v) }

    /** Host: the version of the Google Sheets script, from its last reply; 0 = not known yet. */
    var scriptVersion: Int
        get() = prefs.getInt("script_version", 0)
        set(v) = prefs.edit { putInt("script_version", v) }

    /** Host: when [scriptVersion] was last asked for. */
    var scriptCheckedAt: Long
        get() = prefs.getLong("script_checked_at", 0L)
        set(v) = prefs.edit { putLong("script_checked_at", v) }

    /**
     * Host: whether the whole call log was read once more after updating to 1.6.2. Before, a call dated in
     * the future made syncs skip new calls; this brings back the ones Android still has.
     */
    var callsReread: Boolean
        get() = prefs.getBoolean("calls_reread", false)
        set(v) = prefs.edit { putBoolean("calls_reread", v) }

    /** Host: the same for text messages. */
    var messagesReread: Boolean
        get() = prefs.getBoolean("messages_reread", false)
        set(v) = prefs.edit { putBoolean("messages_reread", v) }

    /** Host: messages are read when they go to the sheet or into the file (and Android allows it). */
    val wantsMessages: Boolean get() = syncMessages || fileIncludesMessages

    var lastSyncAt: Long
        get() = prefs.getLong("last_sync_at", 0L)
        set(v) = prefs.edit { putLong("last_sync_at", v) }

    var lastSyncMessage: String
        get() = prefs.getString("last_sync_message", null).orEmpty()
        set(v) = prefs.edit { putString("last_sync_message", v) }

    var lastSyncOk: Boolean
        get() = prefs.getBoolean("last_sync_ok", true)
        set(v) = prefs.edit { putBoolean("last_sync_ok", v) }

    private fun defaultPhoneName(): String {
        val model = android.os.Build.MODEL?.trim().orEmpty()
        val maker = android.os.Build.MANUFACTURER?.trim().orEmpty()
        return when {
            model.isEmpty() -> "My phone"
            maker.isEmpty() || model.startsWith(maker, ignoreCase = true) -> model
            else -> maker.replaceFirstChar { it.uppercase() } + " " + model
        }
    }

    private fun sanitize(name: String): String =
        name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").ifEmpty { "CallRecords" }

    companion object {
        val DEFAULT_QUICK_TEXTS = listOf(
            "Sorry, I missed your call. I'll call you back soon.",
            "I'm busy right now. I'll call you later.",
            "Please call me when you're free.",
            "Can you send me the details here?",
        )
    }
}
