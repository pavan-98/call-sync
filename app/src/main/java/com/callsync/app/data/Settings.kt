package com.callsync.app.data

import android.content.Context
import androidx.core.content.edit
import com.callsync.app.export.ExportFormat

enum class Role { HOST, RECEIVER }

class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** What this phone does: uploads its own calls (HOST) or shows calls from a shared sheet (RECEIVER). Null until chosen. */
    var role: Role?
        get() = prefs.getString("role", null)?.let { runCatching { Role.valueOf(it) }.getOrNull() }
        set(v) = prefs.edit { putString("role", v?.name) }

    /** Receiver: the Google Sheets share link pasted by the user. */
    var receiverSheetLink: String
        get() = prefs.getString("receiver_link", null).orEmpty()
        set(v) = prefs.edit { putString("receiver_link", v.trim()) }

    /** Receiver: when the sheet was last downloaded successfully. */
    var receiverLastFetch: Long
        get() = prefs.getLong("receiver_last_fetch", 0L)
        set(v) = prefs.edit { putLong("receiver_last_fetch", v) }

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

    var lastSyncAt: Long
        get() = prefs.getLong("last_sync_at", 0L)
        set(v) = prefs.edit { putLong("last_sync_at", v) }

    var lastSyncMessage: String
        get() = prefs.getString("last_sync_message", null).orEmpty()
        set(v) = prefs.edit { putString("last_sync_message", v) }

    var lastSyncOk: Boolean
        get() = prefs.getBoolean("last_sync_ok", true)
        set(v) = prefs.edit { putBoolean("last_sync_ok", v) }

    private fun sanitize(name: String): String =
        name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").ifEmpty { "CallRecords" }
}
