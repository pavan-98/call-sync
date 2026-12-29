package com.callsync.app.diag

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * The app's log: what every sync, download and background run did, kept inside the app until the user
 * saves it from Settings → Save diagnostic log. Never log phone numbers, contact names or message texts.
 * Does nothing until [start] (so code using it can run in unit tests).
 */
object AppLog {
    const val HOST = "host"
    const val RECEIVER = "receiver"
    const val NETWORK = "network"
    const val WORK = "background"
    const val APP = "app"

    @Volatile private var file: LogFile? = null

    fun start(context: Context) {
        if (file == null) file = LogFile(dir(context))
    }

    fun dir(context: Context) = File(context.filesDir, "logs")

    fun read(): String = file?.read().orEmpty()

    fun i(area: String, message: String) = write('I', area, message)

    /** Something that can explain missing calls, though the app carries on. */
    fun w(area: String, message: String, e: Throwable? = null) = write('W', area, message + describe(e))

    fun e(area: String, message: String, e: Throwable? = null) = write('E', area, message + describe(e))

    fun crash(e: Throwable) {
        val stack = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()
        write('E', APP, "The app crashed\n" + stack.trim())
    }

    private fun write(level: Char, area: String, message: String) {
        file?.append(LogFile.line(level, area, message))
    }

    /** ": IOException: message (at SheetDownloader.kt:85)", with its causes. */
    private fun describe(e: Throwable?): String = buildString {
        var x = e
        var depth = 0
        while (x != null && depth < 3) {
            append(if (depth == 0) ": " else ", caused by ")
            append(x.javaClass.simpleName)
            x.message?.let { append(": ").append(it) }
            x.stackTrace.firstOrNull { it.className.startsWith("com.callsync.app") }
                ?.let { append(" (at ${it.fileName}:${it.lineNumber})") }
            x = x.cause.takeIf { it !== x }
            depth++
        }
    }
}
