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
import com.callsync.app.diag.AppLog
import com.callsync.app.export.CsvExporter
import com.callsync.app.export.ExportFormat
import com.callsync.app.export.PdfExporter
import com.callsync.app.export.XlsxExporter
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * One sync run:
 *  1. copy new calls from the phone's call log (and, when turned on, new text messages) into the local database
 *     (WhatsApp calls are put there as they end, by [com.callsync.app.appcalls.WhatsAppCallListener]),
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

    /**
     * One sync at a time across the app (the regular upload, the after-call upload and "Sync now").
     * [reason] is what started it, for the log.
     */
    fun sync(reason: String): Result = synchronized(LOCK) {
        val started = System.currentTimeMillis()
        AppLog.i(AppLog.HOST, "Sync started ($reason)")
        val result = runCatching { doSync() }.getOrElse {
            AppLog.e(AppLog.HOST, "Sync stopped by an error", it)
            Result(false, "Sync failed: ${it.message ?: it.javaClass.simpleName}")
        }
        val summary = "Sync finished in ${System.currentTimeMillis() - started} ms, shown as: ${result.message}"
        if (result.ok) AppLog.i(AppLog.HOST, summary) else AppLog.w(AppLog.HOST, summary)
        settings.lastSyncAt = System.currentTimeMillis()
        settings.lastSyncOk = result.ok
        settings.lastSyncMessage = result.message
        result
    }

    private fun doSync(): Result {
        if (!hasPermission()) return Result(false, "Call log permission not granted. Open the app and allow it.")

        // Re-read a 2-day overlap so nothing is missed; duplicates are ignored by the database.
        val now = System.currentTimeMillis()
        val newestStored = db.latestDate(now)
        val since = if (settings.callsReread) (newestStored - TimeUnit.DAYS.toMillis(2)).coerceAtLeast(0L) else 0L
        val read = CallLogReader.readSince(ctx, since)
        val added = db.insertAll(read)
        if (read.isNotEmpty()) settings.callsReread = true
        val total = db.count()
        AppLog.i(
            AppLog.HOST,
            "Call log read ${if (since == 0L) "in full" else "from " + time(since)}: ${read.size} calls, newest ${time(read.maxOfOrNull { it.date })}, $added new. " +
                "Stored: $total, newest before this sync ${time(newestStored)}, ${db.pendingCount()} waiting to be uploaded",
        )
        // WhatsApp calls stored since the file was last written.
        val appCalls = db.appCallCount()
        val newAppCalls = (appCalls - settings.fileAppCalls).coerceAtLeast(0)
        val newCalls = added + newAppCalls
        val parts = mutableListOf("$newCalls new call${if (newCalls == 1) "" else "s"}, $total total")
        var ok = true
        var retryable = false

        // Text messages, when they go to the sheet or into the file.
        val readMessages = settings.wantsMessages && SmsReader.hasPermission(ctx)
        var addedMessages = 0
        if (readMessages) {
            val messagesSince = if (settings.messagesReread) (db.latestMessageDate(now) - TimeUnit.DAYS.toMillis(2)).coerceAtLeast(0L) else 0L
            val names = db.callNames()
            val readSms = SmsReader.readSince(ctx, messagesSince)
            addedMessages = db.insertMessages(readSms) { number -> names[PhoneNumbers.key(number)].orEmpty() }
            if (readSms.isNotEmpty()) settings.messagesReread = true
            AppLog.i(
                AppLog.HOST,
                "Messages read ${if (messagesSince == 0L) "in full" else "from " + time(messagesSince)}: ${readSms.size}, newest ${time(readSms.maxOfOrNull { it.date })}, " +
                    "$addedMessages new, ${db.pendingMessageCount()} waiting to be uploaded",
            )
            parts += "$addedMessages new message${if (addedMessages == 1) "" else "s"}"
        } else if (settings.wantsMessages) {
            ok = false
            parts += "text messages not allowed: turn them on again on the main screen"
        }

        // Frequent syncs usually find nothing new: then the file (and the copy in the folder) is already current.
        val existing = File(exportDir(ctx), settings.fileName)
        val folderCurrent = settings.folderUri == null || settings.documentUri != null
        val fileMessages = settings.fileIncludesMessages && readMessages
        val nothingNew = added == 0 && appCalls == settings.fileAppCalls && (addedMessages == 0 || !fileMessages)
        val local = if (nothingNew && existing.exists() && folderCurrent) {
            null
        } else {
            writeLocalFile(ctx, settings.format, settings.fileName, db.all(), if (fileMessages) db.allMessages() else emptyList())
                .also { settings.fileAppCalls = appCalls }
        }

        if (local != null) settings.folderUri?.let { folder ->
            try {
                copyToFolder(Uri.parse(folder), local)
                parts += "saved ${local.name}"
            } catch (e: Exception) {
                AppLog.w(AppLog.HOST, "Couldn't save the file to the chosen folder", e)
                ok = false
                settings.documentUri = null // look the file up again next time
                parts += "could not save to folder (${e.message}) — choose the folder again"
            }
        }

        if (settings.sheetsUrl.isNotEmpty()) {
            try {
                parts += upload(readMessages && settings.syncMessages)
            } catch (e: Exception) {
                AppLog.e(AppLog.HOST, "Upload to Google Sheets failed, ${db.pendingCount()} calls and ${db.pendingMessageCount()} messages still waiting", e)
                ok = false
                retryable = true
                parts += "Google Sheets upload failed (${e.message}); will retry"
            }
        } else {
            AppLog.w(AppLog.HOST, "No Google Sheets URL is set: nothing was uploaded, so receivers get nothing")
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
        val appCallsWait = db.pendingAppCallCount() > 0 && settings.scriptVersion < SheetsUploader.APP_CALLS_VERSION
        if (settings.scriptVersion == 0 || (settings.scriptVersion < SheetsUploader.MESSAGES_VERSION && stale) || appCallsWait) {
            val reply = SheetsUploader.probe(url, phone)
            AppLog.i(AppLog.HOST, "Asked the script for its version: ${reply.describe()}")
            noteVersion(reply.version)
        }
        while (true) {
            // WhatsApp calls wait for a script that can tell them from phone calls.
            val batch = db.pendingUpload(500, appCalls = settings.scriptVersion >= SheetsUploader.APP_CALLS_VERSION)
            if (batch.isEmpty()) break
            val reply = SheetsUploader.upload(url, phone, batch.map { it.second })
            logUpload("calls", batch.map { it.second.date }, reply)
            calls += reply.added
            db.markUploaded(batch.map { it.first })
            noteVersion(reply.version)
        }
        val canSendMessages = settings.scriptVersion >= SheetsUploader.MESSAGES_VERSION
        if (messages && canSendMessages) {
            while (true) {
                val batch = db.pendingMessages(500)
                if (batch.isEmpty()) break
                val reply = SheetsUploader.upload(url, phone, emptyList(), batch.map { it.second })
                logUpload("messages", batch.map { it.second.date }, reply)
                sentMessages += reply.added
                db.markMessagesUploaded(batch.map { it.first })
            }
        }
        return buildString {
            append("Google Sheets +$calls call${if (calls == 1) "" else "s"}")
            if (messages && canSendMessages) append(", +$sentMessages message${if (sentMessages == 1) "" else "s"}")
            if (messages && !canSendMessages) append(" (update the Google Sheets script to upload text messages)")
            val waiting = if (settings.scriptVersion < SheetsUploader.APP_CALLS_VERSION) db.pendingAppCallCount() else 0
            if (waiting > 0) append(" ($waiting WhatsApp call${if (waiting == 1) "" else "s"} waiting: update the Google Sheets script to upload them)")
        }
    }

    private fun logUpload(what: String, dates: List<Long>, reply: SheetsUploader.Reply) {
        val skipped = dates.size - reply.added
        AppLog.i(
            AppLog.HOST,
            "Uploaded ${dates.size} $what as ${settings.phoneId}, from ${time(dates.minOrNull())} to ${time(dates.maxOrNull())}: ${reply.describe()}" +
                if (skipped > 0) ", $skipped were in the sheet already" else "",
        )
    }

    private fun time(millis: Long?): String =
        if (millis == null || millis <= 0L) "none" else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(TIME)

    /**
     * Remembers the script's version. The first time a version 2 script answers, every call is sent
     * once more: the script then marks the rows the old script stored as this phone's, instead of
     * adding them again, so receivers can tell the phones in a shared sheet apart.
     */
    private fun noteVersion(version: Int) {
        val before = settings.scriptVersion
        settings.scriptVersion = version
        settings.scriptCheckedAt = System.currentTimeMillis()
        if (before < SheetsUploader.MESSAGES_VERSION && version >= SheetsUploader.MESSAGES_VERSION) {
            AppLog.i(AppLog.HOST, "Script version $version seen for the first time: every call is sent once more")
            db.resetUploaded()
        }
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
        private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)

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
