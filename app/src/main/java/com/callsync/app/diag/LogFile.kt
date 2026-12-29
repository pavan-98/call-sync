package com.callsync.app.diag

import java.io.File
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A text log that never grows past about twice [maxBytes]: when log.txt is full it becomes log.1.txt
 * (replacing the older one) and a new log.txt is started. Plain Kotlin, so it is tested on the JVM.
 * A problem with writing (e.g. no space left) is ignored: logging must never break a sync.
 */
class LogFile(private val dir: File, private val maxBytes: Long = 1_000_000L) {
    private val current = File(dir, "log.txt")
    private val previous = File(dir, "log.1.txt")

    @Synchronized
    fun append(line: String) {
        runCatching {
            dir.mkdirs()
            if (current.length() >= maxBytes) {
                previous.delete()
                current.renameTo(previous)
            }
            current.appendText(line + "\n")
        }
    }

    /** Everything still kept, oldest first. */
    @Synchronized
    fun read(): String = listOf(previous, current)
        .joinToString("") { f -> if (f.exists()) runCatching { f.readText() }.getOrDefault("") else "" }

    companion object {
        private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

        fun line(level: Char, area: String, message: String, at: LocalDateTime = LocalDateTime.now()): String =
            "${at.format(TIME)} $level [$area] ${Redact.text(message)}"
    }
}

/**
 * Takes out what a log must not contain, as it is meant to be sent to someone else: links that give
 * access to the sheet or the script, tokens, e-mail addresses and phone numbers. Call Sync doesn't log
 * numbers, names or message texts in the first place; this covers what comes in error messages.
 */
object Redact {
    private val SCRIPT = Regex("""script\.google(?:usercontent)?\.com/[^\s"'<>]*""")
    private val SHEET = Regex("""(spreadsheets/(?:u/\d+/)?d/(?:e/)?)([A-Za-z0-9_-]{20,})""")
    private val TOKEN = Regex("""(token=)[^\s&"'<>]+""", RegexOption.IGNORE_CASE)
    private val EMAIL = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")

    /** Seven or more digits that aren't part of an ID ("p1234567", "#12345678"). */
    private val NUMBER = Regex("""(?<![A-Za-z0-9#])(?:\+\d[\d ()-]{5,}\d|\d{7,})(?![A-Za-z0-9])""")

    fun text(s: String): String = s
        .replace(SCRIPT, "script.google.com/(hidden)")
        .replace(SHEET) { it.groupValues[1] + "(sheet ${SheetTag.of(it.groupValues[2])})" }
        .replace(TOKEN, "$1(hidden)")
        .replace(EMAIL, "(e-mail)")
        .replace(NUMBER, "(number)")

    /** The readable text of a web page, e.g. the error page Google sends instead of the script's reply. */
    fun page(html: String, max: Int = 300): String {
        val text = html
            .replace(Regex("""(?is)<(script|style)\b.*?</\1>"""), " ")
            .replace(Regex("""<[^>]*>"""), " ")
            .replace("&nbsp;", " ").replace("&#39;", "'").replace("&quot;", "\"").replace("&amp;", "&")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return text(if (text.length > max) text.take(max) + "…" else text)
    }
}

/**
 * A short code for a Google Sheet, made from its ID but not leading back to it. The script answers
 * with the code of the sheet it writes to (sheetTag_ in Code.gs) and receivers log the code of the
 * sheet they read, so two logs show whether host and receiver use the same sheet.
 */
object SheetTag {
    fun of(sheetId: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest("call-sync sheet:$sheetId".toByteArray(Charsets.UTF_8))
        return "#" + hash.joinToString("") { "%02x".format(it) }.take(8)
    }
}
