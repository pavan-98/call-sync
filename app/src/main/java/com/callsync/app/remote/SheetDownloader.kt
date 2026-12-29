package com.callsync.app.remote

import com.callsync.app.data.Columns
import com.callsync.app.data.MessageColumns
import com.callsync.app.diag.AppLog
import com.callsync.app.diag.Redact
import com.callsync.app.diag.SheetTag
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Downloads a Google Sheet tab as CSV through Google's public "gviz" endpoint, which works without
 * signing in when the sheet is shared as "Anyone with the link can view".
 */
object SheetDownloader {
    const val TAB_NAME = "Call Records"
    const val MESSAGES_TAB_NAME = "Messages"
    val MESSAGES_TAB_PARAM = "sheet=" + URLEncoder.encode(MESSAGES_TAB_NAME, "UTF-8").replace("+", "%20")

    class NotSharedException : IOException(
        "Google didn't share this sheet. In Google Sheets tap Share and set General access to \"Anyone with the link\" (Viewer)."
    )

    class NotFoundException : IOException("Sheet not found. Check the link.")

    /**
     * Downloads the whole sheet; returns the CSV and the calls, newest first. Tries the "Call Records"
     * tab, then the tab in the link, then the first tab, and reports which one worked.
     */
    fun fetch(ref: SheetRef): FetchResult {
        val attempts = buildList {
            add("sheet=" + URLEncoder.encode(TAB_NAME, "UTF-8").replace("+", "%20"))
            ref.gid?.let { add("gid=$it") }
            add("")
        }.distinct()

        var lastError: Exception? = null
        for (tab in attempts) {
            val csv = download(ref.id, tab)
            try {
                return FetchResult(csv, SheetTable.toCalls(CsvParser.parse(csv)), tab)
            } catch (e: SheetTable.MissingColumnsException) {
                lastError = e // empty or different tab: try the next one
                AppLog.w(AppLog.RECEIVER, "Sheet ${SheetTag.of(ref.id)}: \"${tab.ifEmpty { "first tab" }}\" has no Number column (first row: ${headerOf(csv)})")
            }
        }
        throw lastError ?: SheetTable.MissingColumnsException()
    }

    class FetchResult(val csv: String, val calls: List<RemoteCall>, val tabParam: String)

    /**
     * The whole Messages tab as CSV, or null if the sheet has none (older script, or messages never
     * sent). Google answers a missing tab with the first tab instead, so the header is checked.
     */
    fun fetchMessages(ref: SheetRef): String? {
        val csv = try {
            download(ref.id, MESSAGES_TAB_PARAM)
        } catch (e: NotSharedException) {
            throw e
        } catch (e: NotFoundException) {
            throw e
        } catch (e: java.net.UnknownHostException) {
            throw e
        } catch (e: java.net.SocketTimeoutException) {
            throw e
        } catch (e: IOException) {
            AppLog.w(AppLog.RECEIVER, "Sheet ${SheetTag.of(ref.id)}: the Messages tab couldn't be read, so it counts as missing", e)
            return null // e.g. Google refusing an unknown tab name
        }
        return csv.takeIf { MessageTable.isMessages(CsvParser.parse(it.substringBefore('\n')).firstOrNull()) }
    }

    /** The column names for the log. Only names Call Sync knows: another tab's first row could hold anything. */
    private fun headerOf(csv: String): String = CsvParser.parse(csv.substringBefore('\n')).firstOrNull().orEmpty()
        .joinToString(", ") { h -> if (h.trim().lowercase(Locale.ROOT) in KNOWN_HEADERS) h.trim() else "?" }.ifEmpty { "empty" }

    private val KNOWN_HEADERS = (Columns.HEADERS + MessageColumns.HEADERS + listOf("ID", "Phone", "Phone ID")).map { it.lowercase(Locale.ROOT) }.toSet()

    /** Downloads only the rows a [query] selects (see [Incremental]); throws if Google rejects the query. */
    fun fetchQuery(ref: SheetRef, tabParam: String, query: String): String {
        val csv = download(ref.id, tabParam, "tq=" + URLEncoder.encode(query, "UTF-8").replace("+", "%20"))
        if (Incremental.isError(csv)) {
            AppLog.w(AppLog.NETWORK, "Google rejected the query for recent rows: ${Redact.page(csv)}")
            throw IOException("Google Sheets couldn't run the query")
        }
        return csv
    }

    private fun download(id: String, tabParam: String, extra: String = ""): String {
        val query = listOf("tqx=out:csv", "headers=1", tabParam, extra, "nocache=${System.currentTimeMillis()}")
            .filter { it.isNotEmpty() }.joinToString("&")
        val url = URL("https://docs.google.com/spreadsheets/d/$id/gviz/tq?$query")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = false
            setRequestProperty("Cache-Control", "no-cache")
        }
        val started = System.currentTimeMillis()
        try {
            val code = conn.responseCode
            val type = conn.contentType.orEmpty()
            if (code !in 200..299 || !type.startsWith("text/csv")) {
                val sentTo = conn.getHeaderField("Location")?.let { runCatching { URL(it).host }.getOrNull() }
                AppLog.e(
                    AppLog.NETWORK,
                    "Download of sheet ${SheetTag.of(id)} ($tabParam) refused: HTTP $code, ${type.ifEmpty { "no content type" }}" +
                        if (sentTo != null) ", sent to $sentTo" else "",
                )
            }
            when {
                code == 404 -> throw NotFoundException()
                code in 300..399 || code == 401 || code == 403 -> throw NotSharedException()
                code !in 200..299 -> throw IOException("Google Sheets returned HTTP $code")
                !type.startsWith("text/csv") -> throw NotSharedException()
            }
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            AppLog.i(
                AppLog.NETWORK,
                "Downloaded sheet ${SheetTag.of(id)} (${tabParam.ifEmpty { "first tab" }}${if (extra.isEmpty()) "" else ", recent days"}): " +
                    "${text.length} characters, ${System.currentTimeMillis() - started} ms",
            )
            return text
        } finally {
            conn.disconnect()
        }
    }
}
