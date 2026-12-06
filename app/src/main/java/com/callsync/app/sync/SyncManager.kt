package com.callsync.app.sync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.callsync.app.data.CallDatabase
import com.callsync.app.data.CallLogReader
import com.callsync.app.contact.PhoneNumbers
import com.callsync.app.data.CallRecord
import com.callsync.app.data.MessageRecord
import com.callsync.app.data.SmsReader
import com.callsync.app.data.Settings
import com.callsync.app.export.CsvExporter
import com.callsync.app.export.ExportFormat
import com.callsync.app.export.PdfExporter
import com.callsync.app.export.XlsxExporter
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * One sync run:
 *  1. copy new calls from the phone's call log (and, when turned on, new text messages) into the local database,
 *  2. rewrite the single export file (complete history) inside the app,
 *  3. copy it over the file in the folder the user picked,
 *  4. optionally append new calls (and text messages) to Google Sheets.
 */
class SyncManager(context: Context) {
    private val ctx = context.applicationContext
    private val settings = Settings(ctx)
    private val db = CallDatabase.get(ctx)

    data class Result(val ok: Boolean, val message: String, val retryable: Boolean = false)

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    /** One sync at a time across the app (the regular upload, the after-call upload and "Sync now"). */
    fun sync(): Result = synchronized(LOCK) {
        val result = runCatching { doSync() }.getOrElse { Result(false, "Sync failed: ${it.message ?: it.javaClass.simpleName}") }
        settings.lastSyncAt = System.currentTimeMillis()
        settings.lastSyncOk = result.ok
        settings.lastSyncMessage = result.message
        result
    }

    private fun doSync(): Result {
        if (!hasPermission()) return Result(false, "Call log permission not granted. Open the app and allow it.")

        // Re-read a 2-day overlap so nothing is missed; duplicates are ignored by the database.
        val since = (db.latestDate() - TimeUnit.DAYS.toMillis(2)).coerceAtLeast(0L)
        val added = db.insertAll(CallLogReader.readSince(ctx, since))
        val total = db.count()
        val parts = mutableListOf("$added new call${if (added == 1) "" else "s"}, $total total")
        var ok = true
        var retryable = false

        // Text messages, when they go to the sheet or into the file.
        val readMessages = settings.wantsMessages && SmsReader.hasPermission(ctx)
        var addedMessages = 0
        if (readMessages) {
            val messagesSince = (db.latestMessageDate() - TimeUnit.DAYS.toMillis(2)).coerceAtLeast(0L)
            val names = db.callNames()
            addedMessages = db.insertMessages(SmsReader.readSince(ctx, messagesSince)) { number -> names[PhoneNumbers.key(number)].orEmpty() }
            parts += "$addedMessages new message${if (addedMessages == 1) "" else "s"}"
        } else if (settings.wantsMessages) {
            ok = false
            parts += "text messages not allowed: turn them on again on the main screen"
        }

        // Frequent syncs usually find nothing new: then the file (and the copy in the folder) is already current.
        val existing = File(exportDir(ctx), settings.fileName)
        val folderCurrent = settings.folderUri == null || settings.documentUri != null
        val fileMessages = settings.fileIncludesMessages && readMessages
        val nothingNew = added == 0 && (addedMessages == 0 || !fileMessages)
        val local = if (nothingNew && existing.exists() && folderCurrent) {
            null
        } else {
            writeLocalFile(ctx, settings.format, settings.fileName, db.all(), if (fileMessages) db.allMessages() else emptyList())
        }

        if (local != null) settings.folderUri?.let { folder ->
            try {
                copyToFolder(Uri.parse(folder), local)
                parts += "saved ${local.name}"
            } catch (e: Exception) {
                ok = false
                settings.documentUri = null // look the file up again next time
                parts += "could not save to folder (${e.message}) — choose the folder again"
            }
        }

        if (settings.sheetsUrl.isNotEmpty()) {
            try {
                parts += upload(readMessages && settings.syncMessages)
            } catch (e: Exception) {
                ok = false
                retryable = true
                parts += "Google Sheets upload failed (${e.message}); will retry"
            }
        }
        return Result(ok, parts.joinToString(" · ").replaceFirstChar { it.uppercase() }, retryable)
    }

    /**
     * Sends new calls (and messages, with [messages] on and a script that stores them) to Google
     * Sheets; returns what to show, e.g. "Google Sheets +3 calls, +1 message".
     */
    private fun upload(messages: Boolean): String {
        val url = settings.sheetsUrl
        val phone = SheetsUploader.Phone(settings.phoneName, settings.phoneId)
        var calls = 0
        var sentMessages = 0

        // The script's version decides whether messages can be sent. Asked once, then again now and
        // then while it is the old script (it may have been updated in the meantime).
        val stale = System.currentTimeMillis() - settings.scriptCheckedAt > TimeUnit.HOURS.toMillis(6)
        if (settings.scriptVersion == 0 || (settings.scriptVersion < SheetsUploader.MESSAGES_VERSION && stale)) {
            noteVersion(SheetsUploader.probe(url, phone).version)
        }
        while (true) {
            val batch = db.pendingUpload(500)
            if (batch.isEmpty()) break
            val reply = SheetsUploader.upload(url, phone, batch.map { it.second })
            calls += reply.added
            db.markUploaded(batch.map { it.first })
            noteVersion(reply.version)
        }
        val canSendMessages = settings.scriptVersion >= SheetsUploader.MESSAGES_VERSION
        if (messages && canSendMessages) {
            while (true) {
                val batch = db.pendingMessages(500)
                if (batch.isEmpty()) break
                sentMessages += SheetsUploader.upload(url, phone, emptyList(), batch.map { it.second }).added
                db.markMessagesUploaded(batch.map { it.first })
            }
        }
        return buildString {
            append("Google Sheets +$calls call${if (calls == 1) "" else "s"}")
            if (messages && canSendMessages) append(", +$sentMessages message${if (sentMessages == 1) "" else "s"}")
            if (messages && !canSendMessages) append(" (update the Google Sheets script to upload text messages)")
        }
    }

    /**
     * Remembers the script's version. The first time a version 2 script answers, every call is sent
     * once more: the script then marks the rows the old script stored as this phone's, instead of
     * adding them again, so receivers can tell the phones in a shared sheet apart.
     */
    private fun noteVersion(version: Int) {
        val before = settings.scriptVersion
        settings.scriptVersion = version
        settings.scriptCheckedAt = System.currentTimeMillis()
        if (before < SheetsUploader.MESSAGES_VERSION && version >= SheetsUploader.MESSAGES_VERSION) db.resetUploaded()
    }

    private fun copyToFolder(treeUri: Uri, source: File) {
        val resolver = ctx.contentResolver
        val format = settings.format

        // Reuse the document we created last time; otherwise look it up by name or create it.
        val remembered = settings.documentUri?.let { DocumentFile.fromSingleUri(ctx, Uri.parse(it)) }
        val target = if (remembered != null && remembered.exists()) {
            remembered
        } else {
            val dir = DocumentFile.fromTreeUri(ctx, treeUri)
                ?: throw IOException("folder not available")
            if (!dir.canWrite()) throw IOException("no write access")
            dir.findFile(source.name)
                ?: dir.createFile(format.mimeType, source.name)
                ?: throw IOException("could not create file")
        }
        settings.documentUri = target.uri.toString()

        val out = try {
            resolver.openOutputStream(target.uri, "wt")
        } catch (e: Exception) {
            null
        } ?: resolver.openOutputStream(target.uri, "w")
            ?: throw IOException("could not open file")
        out.use { stream -> source.inputStream().use { it.copyTo(stream) } }
    }

    companion object {
        private val LOCK = Any()

        /** Directory inside the app that holds the latest export (shared through FileProvider). */
        fun exportDir(context: Context): File = File(context.filesDir, "exports").apply { mkdirs() }

        fun localFile(context: Context): File? {
            val s = Settings(context)
            return File(exportDir(context), s.fileName).takeIf { it.exists() }
        }

        fun writeLocalFile(
            context: Context,
            format: ExportFormat,
            name: String,
            records: List<CallRecord>,
            messages: List<MessageRecord> = emptyList(),
        ): File {
            val dir = exportDir(context)
            val tmp = File(dir, "$name.tmp")
            tmp.outputStream().use { out ->
                when (format) {
                    ExportFormat.CSV -> CsvExporter.write(records, out, messages = messages)
                    ExportFormat.XLSX -> XlsxExporter.write(records, out, messages = messages)
                    ExportFormat.PDF -> PdfExporter.write(records, out, messages = messages)
                }
            }
            val file = File(dir, name)
            // Keep only the current file in the export directory.
            dir.listFiles()?.filter { it.name != tmp.name }?.forEach { it.delete() }
            if (!tmp.renameTo(file)) throw IOException("could not write ${file.name}")
            return file
        }
    }
}
