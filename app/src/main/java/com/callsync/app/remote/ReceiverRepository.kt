package com.callsync.app.remote

import android.content.Context
import com.callsync.app.data.Settings
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/** Receiver side: downloads the shared sheet and keeps the last copy so the list works offline. */
class ReceiverRepository(context: Context) {
    private val settings = Settings(context)
    private val cache = File(context.filesDir, "receiver/calls.csv")

    /** The calls after a download; [added] are the ones that weren't in the list before (empty on a first download). */
    class Refresh(val calls: List<RemoteCall>, val added: List<RemoteCall>, val full: Boolean)

    fun cached(): List<RemoteCall> =
        runCatching { SheetTable.toCalls(CsvParser.parse(cache.readText())) }.getOrDefault(emptyList())

    /**
     * Downloads the sheet in [link]; on success saves it, remembers the link and returns the calls.
     * Usually only the last few days are downloaded ([Incremental]); the whole sheet is downloaded for a
     * new link, once a day, with [forceFull], or whenever the short download isn't possible.
     */
    fun refresh(link: String, forceFull: Boolean = false): Refresh = synchronized(LOCK) {
        val ref = SheetRef.parse(link)
            ?: throw IllegalArgumentException("That isn't a Google Sheets link. Copy it from Share → Copy link in Google Sheets.")
        val sameSheet = settings.receiverSheetLink == link.trim()
        val cachedRows = if (sameSheet) runCatching { CsvParser.parse(cache.readText()) }.getOrDefault(emptyList()) else emptyList()
        val before = runCatching { SheetTable.toCalls(cachedRows).mapTo(HashSet()) { it.id } }.getOrDefault(emptySet())

        val now = System.currentTimeMillis()
        val fullDue = now - settings.receiverLastFullFetch > TimeUnit.HOURS.toMillis(24)
        var csv: String? = null
        if (!forceFull && sameSheet && !fullDue && settings.receiverTabParam.isNotEmpty()) {
            csv = Incremental.plan(cachedRows)?.let { plan -> recent(ref, cachedRows, plan) }
        }
        val calls: List<RemoteCall>
        val full = csv == null
        if (csv == null) {
            val result = SheetDownloader.fetch(ref)
            csv = result.csv
            calls = result.calls
            settings.receiverTabParam = result.tabParam
            settings.receiverLastFullFetch = now
        } else {
            calls = SheetTable.toCalls(CsvParser.parse(csv))
        }

        cache.parentFile?.mkdirs()
        val tmp = File(cache.parentFile, "calls.tmp")
        tmp.writeText(csv)
        tmp.renameTo(cache)
        if (!sameSheet) settings.receiverSheetLink = link
        settings.receiverLastFetch = now

        val added = if (before.isEmpty()) emptyList() else calls.filter { it.id !in before }
        Refresh(calls, added, full)
    }

    /** The cached list updated with the last days from the sheet, or null to download everything instead. */
    private fun recent(ref: SheetRef, cachedRows: List<List<String>>, plan: Incremental.Plan): String? = try {
        val fetched = CsvParser.parse(SheetDownloader.fetchQuery(ref, settings.receiverTabParam, Incremental.query(plan)))
        Incremental.merge(cachedRows, fetched, plan)?.let(CsvWriter::write)
    } catch (e: UnknownHostException) {
        throw e // offline: a full download won't work either
    } catch (e: SocketTimeoutException) {
        throw e
    } catch (e: Exception) {
        null
    }

    fun clear() = synchronized(LOCK) {
        cache.delete()
        settings.receiverSheetLink = ""
        settings.receiverLastFetch = 0L
        settings.receiverLastFullFetch = 0L
        settings.receiverTabParam = ""
        settings.pendingAlerts = emptyList()
    }

    private companion object {
        /** The app and the background check never download at the same time. */
        val LOCK = Any()
    }
}
