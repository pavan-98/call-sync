package com.callsync.app.remote

import android.content.Context
import com.callsync.app.data.PhoneGroups
import com.callsync.app.data.Phones
import com.callsync.app.data.Settings
import com.callsync.app.data.Source
import com.callsync.app.diag.AppLog
import com.callsync.app.diag.SheetTag
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate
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

    /**
     * The calls and messages after a download; [added] and [addedMessages] are the ones that weren't
     * in the lists before (empty on a first download, so nothing old is announced).
     */
    class Refresh(
        val calls: List<RemoteCall>,
        val added: List<RemoteCall>,
        val full: Boolean,
        val messages: List<RemoteMessage> = emptyList(),
        val addedMessages: List<RemoteMessage> = emptyList(),
    )

    /** What happened to one phone in [refreshAll]: [refresh] on success, [error] otherwise. */
    class Outcome(val source: Source, val refresh: Refresh?, val error: Exception?)

    val sources: List<Source> get() = settings.receiverSources

    /** Every phone's last downloaded calls in one list, newest first. */
    fun cached(): List<RemoteCall> = SheetTable.combine(sources.map { cached(it) })

    /** Every phone's last downloaded text messages in one list, newest first. */
    fun cachedMessages(): List<RemoteMessage> =
        sources.flatMap { cachedMessages(it) }.sortedWith(MessageTable.NEWEST_FIRST)

    private fun cached(source: Source): List<RemoteCall> =
        rawCached(source).let { tagCalls(source, it) }

    /** Every row downloaded for [source], as in the sheet (a call uploaded under two Phone IDs is in it twice). */
    fun rawCached(source: Source): List<RemoteCall> =
        runCatching { SheetTable.toCalls(CsvParser.parse(cacheFile(source.id).readText()), source.id) }.getOrDefault(emptyList())

    private fun cachedMessages(source: Source): List<RemoteMessage> = tagMessages(source, rawCachedMessages(source))

    fun rawCachedMessages(source: Source): List<RemoteMessage> {
        val file = messagesFile(source.id)
        if (!file.exists()) return emptyList()
        return runCatching { MessageTable.toMessages(CsvParser.parse(file.readText()), source.id) }.getOrDefault(emptyList())
    }

    /**
     * Sets the phone each call is shown under (the sheet, or one phone of a shared sheet). A call that
     * one phone uploaded under two Phone IDs (see [PhoneGroups]) is in the sheet twice: it is listed once.
     */
    private fun tagCalls(source: Source, calls: List<RemoteCall>): List<RemoteCall> {
        if (!source.shared && source.merged.isEmpty()) return calls
        val seen = HashSet<String>()
        return calls.mapNotNull { c ->
            val key = source.canonical(c.phoneKey)
            if (!seen.add(key + "|" + c.id)) null else c.copy(phoneKey = key, phoneId = Phones.idFor(source, source.id, key))
        }
    }

    private fun tagMessages(source: Source, messages: List<RemoteMessage>): List<RemoteMessage> {
        if (!source.shared && source.merged.isEmpty()) return messages
        val seen = HashSet<String>()
        return messages.mapNotNull { m ->
            val key = source.canonical(m.phoneKey)
            if (!seen.add(key + "|" + m.id)) null else m.copy(phoneKey = key, phoneId = Phones.idFor(source, source.id, key))
        }
    }

    /** [source] with the phones found in its [calls] and [messages] (as read from the sheet, not yet tagged). */
    private fun group(source: Source, calls: List<RemoteCall>, messages: List<RemoteMessage>): Source {
        fun order(date: java.time.LocalDate?, time: java.time.LocalTime?): Long =
            (date?.toEpochDay() ?: -1_000_000L) * 86_400L + (time?.toSecondOfDay() ?: 0)
        val rows = calls.map { PhoneGroups.Row(it.phoneKey, it.id, it.phoneName, order(it.date, it.time)) } +
            messages.map { PhoneGroups.Row(it.phoneKey, it.id, it.phoneName, order(it.date, it.time)) }
        val groups = PhoneGroups.of(rows, source.separate).groups
        return Source.withPhones(source, groups, settings.receiverSources)
    }

    /** Groups the phones of sheet [sourceId] again from its downloaded copy (after the user split or joined phones). */
    private fun regroup(sourceId: String) {
        val source = sources.firstOrNull { it.id == sourceId } ?: return
        val calls = runCatching { SheetTable.toCalls(CsvParser.parse(cacheFile(source.id).readText()), source.id) }.getOrDefault(emptyList())
        val messages = messagesFile(source.id).takeIf { it.exists() }
            ?.let { f -> runCatching { MessageTable.toMessages(CsvParser.parse(f.readText()), source.id) }.getOrNull() }.orEmpty()
        if (calls.isEmpty() && messages.isEmpty()) return
        save(group(source, calls, messages))
    }

    /**
     * Shows the Phone IDs merged into phone [phoneId] (earlier installs, or rows without a Phone ID) as
     * phones of their own, e.g. when they were wrongly taken for the same phone.
     */
    fun showSeparately(phoneId: String) = synchronized(LOCK) {
        val phone = Phones.of(sources).firstOrNull { it.id == phoneId } ?: return@synchronized
        val source = sources.firstOrNull { it.id == phone.sourceId } ?: return@synchronized
        val key = phone.key ?: source.phones.singleOrNull()?.key ?: return@synchronized
        val keys = source.mergedInto(key).map { it.key }
        if (keys.isEmpty()) return@synchronized
        save(source.copy(separate = source.separate + keys))
        regroup(source.id)
    }

    /** Lets phone [phoneId], shown separately by [showSeparately], be merged again with the phone it belongs to. */
    fun showTogether(phoneId: String) = synchronized(LOCK) {
        val phone = Phones.of(sources).firstOrNull { it.id == phoneId } ?: return@synchronized
        val source = sources.firstOrNull { it.id == phone.sourceId } ?: return@synchronized
        val key = phone.key ?: return@synchronized
        save(source.copy(separate = source.separate - key))
        regroup(source.id)
    }

    /**
     * Follows a new phone: downloads the sheet in [link] and, on success, adds it as [label]
     * (or "Phone N" when blank). Fails if [Source.MAX] phones are already added or the sheet is.
     */
    fun add(link: String, label: String): Pair<Source, Refresh> = synchronized(LOCK) {
        val sources = settings.receiverSources
        if (sources.size >= Source.MAX || Phones.of(sources).size >= Source.MAX) {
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
            AppLog.e(AppLog.RECEIVER, "Sheet ${tagOf(source)}: couldn't be updated, the calls downloaded before stay", e)
            Outcome(source, null, e)
        }
    }

    /**
     * Renames phone [phoneId] (a sheet, or one phone of a shared sheet) and/or changes its colour;
     * null keeps the current value.
     */
    fun update(phoneId: String, label: String? = null, colorIndex: Int? = null) = synchronized(LOCK) {
        val phone = Phones.of(sources).firstOrNull { it.id == phoneId } ?: return@synchronized
        val source = sources.firstOrNull { it.id == phone.sourceId } ?: return@synchronized
        // An empty name goes back to the name the host phone gives itself.
        val newLabel = label?.trim()
        val useHost = newLabel != null && newLabel.isEmpty()
        if (phone.key == null) {
            // The sheet itself; its one phone (if known) follows, so it keeps the name if the sheet becomes shared.
            val name = newLabel?.ifEmpty { null } ?: source.label
            val set = if (newLabel == null) source.labelSet else !useHost
            val color = colorIndex ?: source.colorIndex
            save(source.copy(label = name, labelSet = set, colorIndex = color, phones = source.phones.map { it.copy(label = name, colorIndex = color, named = set) }))
        } else {
            save(source.copy(phones = source.phones.map {
                if (it.key != phone.key) it
                else it.copy(
                    label = newLabel?.ifEmpty { null } ?: it.label,
                    named = if (newLabel == null) it.named else !useHost,
                    colorIndex = colorIndex ?: it.colorIndex,
                )
            }))
        }
        if (useHost) regroup(source.id)
    }

    /** Stops following sheet [id] (with all its phones): removes its link and its downloaded calls and messages from this phone. */
    fun remove(id: String) = synchronized(LOCK) {
        cacheFile(id).delete()
        messagesFile(id).delete()
        settings.receiverSources = settings.receiverSources.filter { it.id != id }
        if (settings.receiverDefaultSource == id) settings.receiverDefaultSource = ""
        if (settings.receiverSources.isEmpty()) {
            settings.receiverLastFetch = 0L
            settings.pendingAlerts = emptyList()
            settings.pendingMessageAlerts = emptyList()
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
        val cachedCalls = runCatching { SheetTable.toCalls(cachedRows) }.getOrDefault(emptyList())
        // Known by ID alone: an ID is never shared by two phones, so a call that comes back under another
        // Phone ID (the same phone after a reinstall, or old rows given a phone) isn't a new call.
        val before = cachedCalls.mapTo(HashSet()) { it.id }
        // Rows without a phone (stored by the old script). The new script gives them a phone when that
        // phone re-sends them.
        val unclaimed = cachedCalls.filter { it.phoneKey.isEmpty() }.mapTo(HashSet()) { it.id }

        val now = System.currentTimeMillis()
        val fullDue = now - source.lastFullFetch > TimeUnit.HOURS.toMillis(24)
        var tabParam = source.tabParam
        var lastFullFetch = source.lastFullFetch
        var csv: String? = null
        if (!forceFull && sameSheet && !fullDue && tabParam.isNotEmpty()) {
            csv = Incremental.plan(cachedRows)?.let { plan -> recent(ref, tabParam, cachedRows, plan) }
            // Old rows were just claimed by a phone: the older ones changed too, so read the whole sheet.
            if (csv != null && unclaimed.isNotEmpty()) {
                val claimed = runCatching { SheetTable.toCalls(CsvParser.parse(csv)) }.getOrDefault(emptyList())
                    .any { it.phoneKey.isNotEmpty() && it.id in unclaimed }
                if (claimed) {
                    AppLog.i(AppLog.RECEIVER, "Sheet ${tagOf(ref)}: old rows were given a phone, reading the whole sheet")
                    csv = null
                }
            }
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
        if (!tmp.renameTo(cache)) AppLog.e(AppLog.RECEIVER, "Sheet ${tagOf(ref)}: the downloaded calls couldn't be saved on this phone")
        settings.receiverLastFetch = now

        var saved = source.copy(link = link.trim(), tabParam = tabParam, lastFetch = now, lastFullFetch = lastFullFetch)
        val messageResult = downloadMessages(saved, ref, sameSheet, full, now)
        saved = messageResult.first
        val messages = messageResult.second

        // The phones in the sheet: one, or several when phones share it.
        saved = group(saved, calls, messages)

        val taggedCalls = tagCalls(saved, calls)
        val taggedMessages = tagMessages(saved, messages)
        val added = if (before.isEmpty()) emptyList() else taggedCalls.filter { it.id !in before }
        val newMessages = messageResult.third.mapTo(HashSet()) { it.id }
        val addedMessages = taggedMessages.filter { it.id in newMessages }
        AppLog.i(
            AppLog.RECEIVER,
            "Sheet ${tagOf(ref)}: read ${if (full) "in full" else "recent days"}. ${calls.size} call rows (${cachedCalls.size} before), " +
                "${taggedCalls.size} shown, ${added.size} new, newest ${calls.firstOrNull()?.let { "${it.dateText} ${it.timeText}" } ?: "none"}. " +
                "${messages.size} messages, ${addedMessages.size} new, newest ${messages.firstOrNull()?.let { "${it.dateText} ${it.timeText}" } ?: "none"}" +
                (if (saved.messagesTab) "" else " (no Messages tab)") + ". Phones: " +
                saved.phones.joinToString { p -> p.key.ifEmpty { "no Phone ID" } + saved.mergedInto(p.key).joinToString("") { " + " + it.key.ifEmpty { "no Phone ID" } } },
        )
        return saved to Refresh(taggedCalls, added, full, taggedMessages, addedMessages)
    }

    /**
     * Downloads the sheet's Messages tab for [source] and saves it; returns the source with the tab's
     * state, the messages, and the ones that are new. Only recent days are fetched when possible. A
     * sheet without the tab is checked again every hour (and at every full download); a problem with
     * the messages never stops the calls from updating.
     */
    private fun downloadMessages(
        source: Source,
        ref: SheetRef,
        sameSheet: Boolean,
        full: Boolean,
        now: Long,
    ): Triple<Source, List<RemoteMessage>, List<RemoteMessage>> {
        val file = messagesFile(source.id)
        val cachedRows = if (sameSheet && file.exists()) runCatching { CsvParser.parse(file.readText()) }.getOrDefault(emptyList()) else emptyList()
        val cached = runCatching { MessageTable.toMessages(cachedRows, source.id) }.getOrDefault(emptyList())
        val recheck = now - source.messagesCheckedAt > TimeUnit.HOURS.toMillis(1)
        if (!full && !source.messagesTab && !recheck) return Triple(source, cached, emptyList())

        val csv: String? = try {
            val recent = if (!full && source.messagesTab && cachedRows.size > 1) {
                Incremental.plan(cachedRows)?.let { plan ->
                    runCatching {
                        val fetched = CsvParser.parse(SheetDownloader.fetchQuery(ref, SheetDownloader.MESSAGES_TAB_PARAM, Incremental.query(plan)))
                        Incremental.merge(cachedRows, fetched, plan)?.let(CsvWriter::write)
                    }.onFailure { AppLog.w(AppLog.RECEIVER, "Sheet ${tagOf(ref)}: recent messages failed, reading all of them", it) }.getOrNull()
                }
            } else null
            recent ?: SheetDownloader.fetchMessages(ref)
        } catch (e: Exception) {
            AppLog.w(AppLog.RECEIVER, "Sheet ${tagOf(ref)}: the messages couldn't be updated, the ones downloaded before stay", e)
            return Triple(source, cached, emptyList()) // offline or Google busy: keep what we have
        }

        if (csv == null) {
            file.delete()
            return Triple(source.copy(messagesTab = false, messagesCheckedAt = now), emptyList(), emptyList())
        }
        val messages = runCatching { MessageTable.toMessages(CsvParser.parse(csv), source.id) }.getOrNull()
            ?: return Triple(source.copy(messagesTab = false, messagesCheckedAt = now), emptyList(), emptyList())
        dir.mkdirs()
        val tmp = File(dir, "${source.id}.messages.tmp")
        tmp.writeText(csv)
        tmp.renameTo(file)
        // Nothing is announced the first time a sheet's messages are downloaded.
        val before = cached.mapTo(HashSet()) { it.id }
        val added = if (!source.messagesTab || cachedRows.isEmpty()) emptyList() else messages.filter { it.id !in before }
        return Triple(source.copy(messagesTab = true, messagesCheckedAt = now), messages, added)
    }

    /** The cached list updated with the last days from the sheet, or null to download everything instead. */
    private fun recent(ref: SheetRef, tabParam: String, cachedRows: List<List<String>>, plan: Incremental.Plan): String? = try {
        val fetched = CsvParser.parse(SheetDownloader.fetchQuery(ref, tabParam, Incremental.query(plan)))
        val merged = Incremental.merge(cachedRows, fetched, plan)
        if (merged == null) {
            AppLog.w(AppLog.RECEIVER, "Sheet ${tagOf(ref)}: the columns changed, reading the whole sheet")
        } else {
            AppLog.i(AppLog.RECEIVER, "Sheet ${tagOf(ref)}: asked for rows from ${plan.since} on, got ${(fetched.size - 1).coerceAtLeast(0)}")
            if (plan.since > LocalDate.now().toString()) {
                AppLog.w(AppLog.RECEIVER, "Sheet ${tagOf(ref)}: a row is dated in the future, so today's rows aren't asked for until the next full read")
            }
        }
        merged?.let(CsvWriter::write)
    } catch (e: UnknownHostException) {
        throw e // offline: a full download won't work either
    } catch (e: SocketTimeoutException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(AppLog.RECEIVER, "Sheet ${tagOf(ref)}: recent days failed, reading the whole sheet", e)
        null
    }

    /** Replaces the stored phone with the same id (if it still exists). */
    private fun save(source: Source) {
        settings.receiverSources = settings.receiverSources.map { if (it.id == source.id) source else it }
    }

    private fun parse(link: String): SheetRef = SheetRef.parse(link)
        ?: throw IllegalArgumentException("That isn't a Google Sheets link. Copy it from Share → Copy link in Google Sheets.")

    private fun tagOf(ref: SheetRef) = SheetTag.of(ref.id)

    private fun tagOf(source: Source) = SheetRef.parse(source.link)?.let { tagOf(it) } ?: "(unreadable link)"

    private fun cacheFile(id: String) = File(dir, "$id.csv")

    private fun messagesFile(id: String) = File(dir, "$id.messages.csv")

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
