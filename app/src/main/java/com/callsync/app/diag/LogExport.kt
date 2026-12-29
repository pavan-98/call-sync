package com.callsync.app.diag

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.callsync.app.data.Settings
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Saves the diagnostic log as a text file in the phone's Downloads folder, for the user to send on. */
object LogExport {
    /**
     * [file] is a copy inside the app, used for sharing. [error] says why the file isn't in Downloads,
     * if that failed; it can still be shared then.
     */
    class Saved(val file: File, val findings: List<String>, val error: String?)

    /** Android 8 and 9 ask for a permission before an app may write to Downloads; newer versions don't. */
    fun needsPermission(context: Context): Boolean = Build.VERSION.SDK_INT < 29 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

    /** Makes the log (this goes online, see [DiagnosticReport]) and saves it. */
    fun save(context: Context): Saved {
        AppLog.i(AppLog.APP, "Saving the diagnostic log")
        val report = DiagnosticReport.create(context)
        val role = Settings(context).role?.name?.lowercase() ?: "new"
        val name = "CallSync-log-$role-${LocalDateTime.now().format(NAME_TIME)}.txt"
        val dir = File(AppLog.dir(context), "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // only the newest is kept inside the app
        val file = File(dir, name).apply { writeText(report.text) }
        val error = try {
            toDownloads(context, file)
            null
        } catch (e: Exception) {
            AppLog.e(AppLog.APP, "The diagnostic log couldn't be saved to Downloads", e)
            e.message ?: e.javaClass.simpleName
        }
        return Saved(file, report.findings, error)
    }

    private fun toDownloads(context: Context, file: File) {
        if (Build.VERSION.SDK_INT < 29) {
            if (needsPermission(context)) throw IOException("storage access wasn't allowed")
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
            val target = file.copyTo(File(dir, file.name), overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(target.path), arrayOf("text/plain"), null)
            return
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Android didn't create the file")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("could not open the file")).use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private val NAME_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss", Locale.US)
}
