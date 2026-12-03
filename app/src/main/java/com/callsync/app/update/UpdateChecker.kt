package com.callsync.app.update

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A release published on GitHub. */
data class ReleaseInfo(
    val version: String,
    val notes: String,
    val apkUrl: String?,
    val apkName: String?,
    val apkSize: Long,
    val pageUrl: String,
)

object UpdateChecker {
    const val REPO = "pavan-98/call-sync"
    const val REPO_URL = "https://github.com/$REPO"

    /** Latest published (non-draft, non-pre-release) release. Throws [IOException] on failure. */
    fun latest(): ReleaseInfo {
        val conn = (URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "CallSync-Android")
        }
        try {
            when (val code = conn.responseCode) {
                200 -> Unit
                404 -> throw IOException("No release found on GitHub yet.")
                403, 429 -> throw IOException("GitHub is busy. Try again in a few minutes.")
                else -> throw IOException("GitHub returned HTTP $code")
            }
            return parse(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    fun parse(json: String): ReleaseInfo {
        val o = JSONObject(json)
        val assets = o.optJSONArray("assets")
        var apk: JSONObject? = null
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk", ignoreCase = true)) { apk = a; break }
            }
        }
        return ReleaseInfo(
            version = o.getString("tag_name").removePrefix("v"),
            notes = o.optString("body").trim(),
            apkUrl = apk?.optString("browser_download_url")?.takeIf { it.isNotEmpty() },
            apkName = apk?.optString("name"),
            apkSize = apk?.optLong("size") ?: 0L,
            pageUrl = o.optString("html_url", "$REPO_URL/releases"),
        )
    }

    /** Downloads [url] into [target], reporting progress from 0 to 1. */
    fun download(url: String, target: File, onProgress: (Float) -> Unit) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".part")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "CallSync-Android")
        }
        try {
            if (conn.responseCode !in 200..299) throw IOException("Download failed (HTTP ${conn.responseCode})")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
            if (!tmp.renameTo(target)) throw IOException("Couldn't save the download")
        } finally {
            conn.disconnect()
            tmp.delete()
        }
    }
}
