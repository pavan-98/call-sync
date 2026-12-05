package com.callsync.app.remote

import android.content.Context
import com.callsync.app.data.Settings
import com.callsync.app.data.Source
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Receiver side: downloads the shared sheet of each phone it follows (up to [Source.MAX]) and keeps
 * the last copy of each, so the list works offline.
 */
class ReceiverRepository(context: Context) {
    private val settings = Settings(context)
    private val dir = File(context.filesDir, "receiver")

    init {
        migrate()
    }

    /** The calls after a download; [added] are the ones that weren't in the list before (empty on a first download). */
    class Refresh(val calls: List<RemoteCall>, val added: List<RemoteCall>, val full: Boolean)

    /** What happened to one phone in [refreshAll]: [refresh] on success, [error] otherwise. */
    class Outcome(val source: Source, val refresh: Refresh?, val error: Exception?)

    val sources: List<Source> get() = settings.receiverSources

    /** Every phone's last downloaded calls in one list, newest first. */
    fun cached(): List<RemoteCall> = SheetTable.combine(sources.map { cached(it) })

    private fun cached(source: Source): List<RemoteCall> =
        runCatching { SheetTable.toCalls(CsvParser.parse(cacheFile(source.id).readText()), source.id) }.getOrDefault(emptyList())

    /**
     * Follows a new phone: downloads the sheet in [link] and, on success, adds it as [label]
     * (or "Phone N" when blank). Fails if [Source.MAX] phones are already added or the sheet is.
     */
    fun add(link: String, label: String): Pair<Source, Refresh> = synchronized(LOCK) {
        val sources = settings.receiverSources
        if (sources.size >= Source.MAX) {
            throw IllegalStateException("You can follow up to ${Source.MAX} phones. Remove one in Settings first.")
        }
        parse(link)
        Source.duplicateOf(sources, link)?.let { throw IllegalArgumentException("This sheet is already added as ${it.label}.") }
        val source = Source(
            id = Source.newId(),
            label = label.trim().ifEmpty { Source.defaultLabel(sources) },
            link = link.trim(),
            colorIndex = Source.freeColor(sources),
        )
        val (saved, refresh) = download(source, link, forceFull = true)
        settings.receiverSources = settings.receiverSources + saved
        saved to refresh
    }

    /** Points phone [id] at another sheet ([link]) and downloads it. */
    fun changeLink(id: String, link: String): Pair<Source, Refresh> = synchronized(LOCK) {
        val source = sources.firstOrNull { it.id == id } ?: throw IllegalStateException("This phone was removed.")
        parse(link)
        Source.duplicateOf(sources, link, exceptId = id)?.let { throw IllegalArgumentException("This sheet is already added as ${it.label}.") }
        val (saved, refresh) = download(source, link, forceFull = false)
        save(saved)
        saved to refresh
    }

    /** Downloads the newest calls of phone [id]. */
    fun refresh(id: String, forceFull: Boolean = false): Refresh = synchronized(LOCK) {
        val source = sources.firstOrNull { it.id == id } ?: throw IllegalStateException("This phone was removed.")
        val (saved, refresh) = download(source, source.link, forceFull)
        save(saved)
        refresh
    }

    /** Downloads every phone's newest calls, one after the other. A phone that fails doesn't stop the others. */
    fun refreshAll(): List<Outcome> = sources.map { source ->
        try {
            Outcome(source, refresh(source.id), null)
        } catch (e: Exception) {
            Outcome(source, null, e)
        }
    }

    /** Renames phone [id] and/or changes its colour; null keeps the current value. */
    fun update(id: String, label: String? = null, colorIndex: Int? = null) = synchronized(LOCK) {
        val source = sources.firstOrNull { it.id == id } ?: return@synchronized
        save(source.copy(label = label?.trim()?.ifEmpty { null } ?: source.label, colorIndex = colorIndex ?: source.colorIndex))
    }

    /** Stops following phone [id]: removes its link and its downloaded calls from this phone. */
    fun remove(id: String) = synchronized(LOCK) {
        cacheFile(id).delete()
        settings.receiverSources = settings.receiverSources.filter { it.id != id }
        if (settings.receiverDefaultSource == id) settings.receiverDefaultSource = ""
        if (settings.receiverSources.isEmpty()) {
            settings.receiverLastFetch = 0L
            settings.pendingAlerts = emptyList()
        }
    }

    /**
     * Downloads the sheet in [link] for [source]; on success saves the calls and returns the source
     * with its new link and times (not yet saved in the settings). Usually only the last few days are
     * downloaded ([Incremental]); the whole sheet is downloaded for a new link, once a day, with
     * [forceFull], or whenever the short download isn't possible.
     */
    private fun download(source: Source, link: String, forceFull: Boolean): Pair<Source, Refresh> {
        val ref = parse(link)
        val cache = cacheFile(source.id)
        val sameSheet = source.link == link.trim() && cache.exists()
        val cachedRows = if (sameSheet) runCatching { CsvParser.parse(cache.readText()) }.getOrDefault(emptyList()) else emptyList()
        val before = runCatching { SheetTable.toCalls(cachedRows).mapTo(HashSet()) { it.id } }.getOrDefault(emptySet())

        val now = System.currentTimeMillis()
        val fullDue = now - source.lastFullFetch > TimeUnit.HOURS.toMillis(24)
        var tabParam = source.tabParam
        var lastFullFetch = source.lastFullFetch
        var csv: String? = null
        if (!forceFull && sameSheet && !fullDue && tabParam.isNotEmpty()) {
            csv = Incremental.plan(cachedRows)?.let { plan -> recent(ref, tabParam, cachedRows, plan) }
        }
        val calls: List<RemoteCall>
        val full = csv == null
        if (csv == null) {
            val result = SheetDownloader.fetch(ref)
            csv = result.csv
            calls = result.calls.map { it.copy(sourceId = source.id) }
            tabParam = result.tabParam
            lastFullFetch = now
        } else {
            calls = SheetTable.toCalls(CsvParser.parse(csv), source.id)
        }

        dir.mkdirs()
        val tmp = File(dir, "${source.id}.tmp")
        tmp.writeText(csv)
        tmp.renameTo(cache)
        settings.receiverLastFetch = now

        val added = if (before.isEmpty()) emptyList() else calls.filter { it.id !in before }
        val saved = source.copy(link = link.trim(), tabParam = tabParam, lastFetch = now, lastFullFetch = lastFullFetch)
        return saved to Refresh(calls, added, full)
    }

    /** The cached list updated with the last days from the sheet, or null to download everything instead. */
    private fun recent(ref: SheetRef, tabParam: String, cachedRows: List<List<String>>, plan: Incremental.Plan): String? = try {
        val fetched = CsvParser.parse(SheetDownloader.fetchQuery(ref, tabParam, Incremental.query(plan)))
        Incremental.merge(cachedRows, fetched, plan)?.let(CsvWriter::write)
    } catch (e: UnknownHostException) {
        throw e // offline: a full download won't work either
    } catch (e: SocketTimeoutException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Replaces the stored phone with the same id (if it still exists). */
    private fun save(source: Source) {
        settings.receiverSources = settings.receiverSources.map { if (it.id == source.id) source else it }
    }

    private fun parse(link: String): SheetRef = SheetRef.parse(link)
        ?: throw IllegalArgumentException("That isn't a Google Sheets link. Copy it from Share → Copy link in Google Sheets.")

    private fun cacheFile(id: String) = File(dir, "$id.csv")

    /**
     * Up to version 1.4 a receiver followed one sheet, kept in receiver/calls.csv. That sheet becomes
     * "Phone 1", with its downloaded calls, so nothing is downloaded again and no old call is announced.
     */
    private fun migrate() {
        // Checked before taking the lock: the app creates a repository on the main thread, which must
        // not wait for a background download.
        if (settings.legacySheet == null) return
        synchronized(LOCK) { migrateLocked() }
    }

    private fun migrateLocked() {
        val legacy = settings.legacySheet ?: return
        if (settings.receiverSources.isEmpty()) {
            val source = Source(
                id = Source.newId(),
                label = Source.defaultLabel(emptyList()),
                link = legacy.link,
                colorIndex = 0,
                tabParam = legacy.tabParam,
                lastFetch = legacy.lastFetch,
                lastFullFetch = legacy.lastFullFetch,
            )
            File(dir, "calls.csv").takeIf { it.exists() }?.renameTo(cacheFile(source.id))
            settings.receiverSources = listOf(source)
        }
        settings.clearLegacySheet()
    }

    private companion object {
        /** The app and the background check never download at the same time. */
        val LOCK = Any()
    }
}
