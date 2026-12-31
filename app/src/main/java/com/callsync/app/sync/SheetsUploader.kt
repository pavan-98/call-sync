package com.callsync.app.sync

import com.callsync.app.data.CallRecord
import com.callsync.app.data.Columns
import com.callsync.app.data.MessageColumns
import com.callsync.app.data.MessageRecord
import com.callsync.app.diag.AppLog
import com.callsync.app.diag.Redact
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZoneId

/**
 * Sends calls and messages to a Google Apps Script web app (apps-script/Code.gs), which appends them
 * to a Google Sheet. The script skips rows it already has, so re-sending is harmless.
 *
 * Works with every script: version 1 (calls only, one phone per sheet) ignores the phone and is
 * never sent messages; version 2 also stores which phone each row came from, and messages; version 3
 * also stores the app of a call, so only it is sent WhatsApp calls.
 */
object SheetsUploader {

    /** The first script that stores messages and the phone of each row. */
    const val MESSAGES_VERSION = 2

    /** The first script with an App column. Older ones would store a WhatsApp call as if it were a phone call. */
    const val APP_CALLS_VERSION = 3

    /** [added] rows were new in the sheet; [version] is the script's version (1 for the old script, which doesn't say). */
    data class Reply(
        val added: Int,
        val version: Int,
        /** Which sheet the script writes to (see SheetTag), and how many rows it has now; null from scripts that don't say. */
        val sheet: String? = null,
        val callRows: Int? = null,
        val messageRows: Int? = null,
    ) {
        /** For the log. */
        fun describe(): String = "added $added, script version $version" +
            (if (sheet != null) ", sheet $sheet" else "") +
            (if (callRows != null) " now has $callRows call rows and ${messageRows ?: 0} message rows" else "")
    }

    /** Who is sending: written into every row by script version 2. */
    data class Phone(val name: String, val id: String)

    /** Sends [calls] and [messages]; throws [IOException] on any failure. Send messages only to a version 2 script. */
    fun upload(
        url: String,
        phone: Phone,
        calls: List<CallRecord>,
        messages: List<MessageRecord> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Reply = parse(post(url, body(phone, calls, messages, zone).toString()))

    /** Asks the script for its version without adding anything (an upload with no rows). */
    fun probe(url: String, phone: Phone): Reply = upload(url, phone, emptyList())

    /** The JSON sent to the script. */
    fun body(phone: Phone, calls: List<CallRecord>, messages: List<MessageRecord>, zone: ZoneId): JSONObject {
        val rows = JSONArray()
        for (r in calls) {
            val cells = Columns.cells(r, zone)
            rows.put(JSONObject().apply {
                put("kind", "call")
                put("id", r.key)
                Columns.HEADERS.forEachIndexed { i, h -> put(h, cells[i]) }
            })
        }
        for (m in messages) {
            val cells = MessageColumns.cells(m, zone)
            rows.put(JSONObject().apply {
                put("kind", "message")
                put("id", m.key)
                MessageColumns.HEADERS.forEachIndexed { i, h -> put(h, cells[i]) }
            })
        }
        return JSONObject().put("phone", phone.name).put("phoneId", phone.id).put("rows", rows)
    }

    /** Reads the script's reply; throws [IOException] if it reports an error or isn't the script at all. */
    fun parse(text: String): Reply {
        val json = runCatching { JSONObject(text) }.getOrNull()
            ?: run {
                AppLog.e(AppLog.NETWORK, "Upload: the reply isn't the script's. Google's page says: \"${Redact.page(text)}\"")
                throw IOException("Unexpected reply from Google. Deploy the script with access set to \"Anyone\".")
            }
        if (!json.optBoolean("ok")) throw IOException("Google Sheets: " + json.optString("error", "unknown error"))
        return Reply(
            added = json.optInt("added", 0),
            version = json.optInt("version", 1),
            sheet = json.optString("sheet").ifEmpty { null },
            callRows = if (json.has("callRows")) json.optInt("callRows") else null,
            messageRows = if (json.has("messageRows")) json.optInt("messageRows") else null,
        )
    }

    private fun post(url: String, json: String): String {
        val body = json.toByteArray(Charsets.UTF_8)
        val started = System.currentTimeMillis()
        // Apps Script answers a POST with a redirect to the actual response, so follow it by hand.
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 30_000
            readTimeout = 60_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        conn.outputStream.use { it.write(body) }
        var code = conn.responseCode
        var steps = "HTTP $code"
        val text: String
        if (code in 300..399) {
            val location = conn.getHeaderField("Location") ?: throw IOException("Redirect without location")
            conn.disconnect()
            val follow = (URL(location).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 60_000
            }
            code = follow.responseCode
            // Google answers from script.googleusercontent.com; accounts.google.com means it wants a sign-in.
            steps += " → ${follow.url.host} HTTP $code"
            text = readBody(follow)
            follow.disconnect()
        } else {
            text = readBody(conn)
            conn.disconnect()
        }
        AppLog.i(AppLog.NETWORK, "Upload: sent ${body.size / 1024 + 1} KB, $steps, ${text.length} characters back, ${System.currentTimeMillis() - started} ms")
        if (code !in 200..299) {
            AppLog.e(AppLog.NETWORK, "Upload refused with HTTP $code. Google's page says: \"${Redact.page(text)}\"")
            throw IOException("Google Sheets returned HTTP $code")
        }
        return text
    }

    private fun readBody(conn: HttpURLConnection): String =
        (if (conn.responseCode >= 400) conn.errorStream else conn.inputStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
}
