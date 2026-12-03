package com.callsync.app.sync

import com.callsync.app.data.CallRecord
import com.callsync.app.data.Columns
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZoneId

/**
 * Sends calls to a Google Apps Script web app (apps-script/Code.gs), which appends them to a
 * Google Sheet. The script skips calls it already has, so re-sending is harmless.
 */
object SheetsUploader {

    /** Returns how many rows the sheet added. Throws [IOException] on any failure. */
    fun upload(url: String, records: List<CallRecord>, zone: ZoneId = ZoneId.systemDefault()): Int {
        val rows = JSONArray()
        for (r in records) {
            val cells = Columns.cells(r, zone)
            rows.put(JSONObject().apply {
                put("id", r.key)
                Columns.HEADERS.forEachIndexed { i, h -> put(h, cells[i]) }
            })
        }
        val body = JSONObject().put("rows", rows).toString().toByteArray(Charsets.UTF_8)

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
        var text: String
        if (code in 300..399) {
            val location = conn.getHeaderField("Location") ?: throw IOException("Redirect without location")
            conn.disconnect()
            val follow = (URL(location).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 60_000
            }
            code = follow.responseCode
            text = readBody(follow)
            follow.disconnect()
        } else {
            text = readBody(conn)
            conn.disconnect()
        }
        if (code !in 200..299) throw IOException("Google Sheets returned HTTP $code")

        val json = runCatching { JSONObject(text) }.getOrNull()
            ?: throw IOException("Unexpected reply from Google. Deploy the script with access set to \"Anyone\".")
        if (!json.optBoolean("ok")) throw IOException("Google Sheets: " + json.optString("error", "unknown error"))
        return json.optInt("added", 0)
    }

    private fun readBody(conn: HttpURLConnection): String =
        (if (conn.responseCode >= 400) conn.errorStream else conn.inputStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
}
