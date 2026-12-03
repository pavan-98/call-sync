package com.callsync.app.remote

import android.content.Context
import com.callsync.app.data.Settings
import java.io.File

/** Receiver side: downloads the shared sheet and keeps the last copy so the list works offline. */
class ReceiverRepository(context: Context) {
    private val settings = Settings(context)
    private val cache = File(context.filesDir, "receiver/calls.csv")

    fun cached(): List<RemoteCall> =
        runCatching { SheetTable.toCalls(CsvParser.parse(cache.readText())) }.getOrDefault(emptyList())

    /** Downloads the sheet in [link]; on success saves it, remembers the link and returns the calls. */
    fun refresh(link: String): List<RemoteCall> {
        val ref = SheetRef.parse(link)
            ?: throw IllegalArgumentException("That isn't a Google Sheets link. Copy it from Share → Copy link in Google Sheets.")
        val result = SheetDownloader.fetch(ref)
        cache.parentFile?.mkdirs()
        val tmp = File(cache.parentFile, "calls.tmp")
        tmp.writeText(result.csv)
        tmp.renameTo(cache)
        if (settings.receiverSheetLink != link.trim()) settings.receiverSheetLink = link
        settings.receiverLastFetch = System.currentTimeMillis()
        return result.calls
    }

    fun clear() {
        cache.delete()
        settings.receiverSheetLink = ""
        settings.receiverLastFetch = 0L
    }
}
