package com.callsync.app.remote

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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
            return null // e.g. Google refusing an unknown tab name
        }
        return csv.takeIf { MessageTable.isMessages(CsvParser.parse(it.substringBefore('\n')).firstOrNull()) }
    }

    /** Downloads only the rows a [query] selects (see [Incremental]); throws if Google rejects the query. */
    fun fetchQuery(ref: SheetRef, tabParam: String, query: String): String {
        val csv = download(ref.id, tabParam, "tq=" + URLEncoder.encode(query, "UTF-8").replace("+", "%20"))
        if (Incremental.isError(csv)) throw IOException("Google Sheets couldn't run the query")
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
        try {
            val code = conn.responseCode
            val type = conn.contentType.orEmpty()
            when {
                code == 404 -> throw NotFoundException()
                code in 300..399 || code == 401 || code == 403 -> throw NotSharedException()
                code !in 200..299 -> throw IOException("Google Sheets returned HTTP $code")
                !type.startsWith("text/csv") -> throw NotSharedException()
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
