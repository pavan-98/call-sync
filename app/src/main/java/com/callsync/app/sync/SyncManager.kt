package com.callsync.app.sync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.callsync.app.data.CallDatabase
import com.callsync.app.data.CallLogReader
import com.callsync.app.data.CallRecord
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
 *  1. copy new calls from the phone's call log into the local database,
 *  2. rewrite the single export file (complete history) inside the app,
 *  3. copy it over the file in the folder the user picked,
 *  4. optionally append new calls to Google Sheets.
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

        // Frequent syncs usually find nothing new: then the file (and the copy in the folder) is already current.
        val existing = File(exportDir(ctx), settings.fileName)
        val folderCurrent = settings.folderUri == null || settings.documentUri != null
        val local = if (added == 0 && existing.exists() && folderCurrent) {
            null
        } else {
            writeLocalFile(ctx, settings.format, settings.fileName, db.all())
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
                var uploaded = 0
                while (true) {
                    val batch = db.pendingUpload(500)
                    if (batch.isEmpty()) break
                    uploaded += SheetsUploader.upload(settings.sheetsUrl, batch.map { it.second })
                    db.markUploaded(batch.map { it.first })
                }
                parts += "Google Sheets +$uploaded"
            } catch (e: Exception) {
                ok = false
                retryable = true
                parts += "Google Sheets upload failed (${e.message}); will retry"
            }
        }
        return Result(ok, parts.joinToString(" · ").replaceFirstChar { it.uppercase() }, retryable)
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

        fun writeLocalFile(context: Context, format: ExportFormat, name: String, records: List<CallRecord>): File {
            val dir = exportDir(context)
            val tmp = File(dir, "$name.tmp")
            tmp.outputStream().use { out ->
                when (format) {
                    ExportFormat.CSV -> CsvExporter.write(records, out)
                    ExportFormat.XLSX -> XlsxExporter.write(records, out)
                    ExportFormat.PDF -> PdfExporter.write(records, out)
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
