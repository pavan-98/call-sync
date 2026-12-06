package com.callsync.app.data

import com.callsync.app.remote.SheetRef
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Receiver: one Google Sheet it follows. Usually one host phone uploads to it; a sheet can also be
 * shared by several host phones (script version 2), which are then listed in [phones]. A receiver
 * follows up to [MAX] phones in all; each sheet keeps its own downloaded copy (receiver/<id>.csv,
 * and receiver/<id>.messages.csv for its text messages).
 */
data class Source(
    /** Stays the same when the phone is renamed or given another link. */
    val id: String,
    val label: String,
    val link: String,
    /** Index into the phone colours (see SourceColors in the UI). */
    val colorIndex: Int,
    /** The gviz tab parameter that worked for this sheet (e.g. "sheet=Call%20Records"). */
    val tabParam: String = "",
    /** When the sheet was last downloaded successfully. */
    val lastFetch: Long = 0L,
    /** When the whole sheet was last downloaded (in between, only recent days are fetched). */
    val lastFullFetch: Long = 0L,
    /**
     * The host phones found in the sheet (by its Phone ID column), each with the name and colour shown
     * for it. With one phone (or none) the sheet is shown as one phone, using [label] and [colorIndex].
     */
    val phones: List<SharedPhone> = emptyList(),
    /** Whether the sheet had a Messages tab when last checked. */
    val messagesTab: Boolean = false,
    /** When the Messages tab was last looked for. */
    val messagesCheckedAt: Long = 0L,
) {
    /** One host phone in a sheet shared by several. [key] is its Phone ID ("" for rows that have none). */
    data class SharedPhone(val key: String, val label: String, val colorIndex: Int) {
        fun toJson(): JSONObject = JSONObject().put("key", key).put("label", label).put("color", colorIndex)

        companion object {
            fun fromJson(o: JSONObject): SharedPhone? = runCatching {
                SharedPhone(o.getString("key"), o.getString("label"), o.optInt("color", 0))
            }.getOrNull()
        }
    }

    /** Whether several host phones upload to this sheet. */
    val shared: Boolean get() = phones.size > 1

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("label", label).put("link", link).put("color", colorIndex)
        .put("tab", tabParam).put("lastFetch", lastFetch).put("lastFullFetch", lastFullFetch)
        .put("phones", JSONArray(phones.map { it.toJson() }))
        .put("messagesTab", messagesTab).put("messagesCheckedAt", messagesCheckedAt)

    companion object {
        /** Most phones one receiver follows. */
        const val MAX = 3
        /** Phone colours to choose from (one more than [MAX], so there is always a choice). */
        const val COLORS = 4

        fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(10)

        fun fromJson(o: JSONObject): Source? = runCatching {
            Source(
                id = o.getString("id"),
                label = o.getString("label"),
                link = o.getString("link"),
                colorIndex = o.optInt("color", 0),
                tabParam = o.optString("tab", ""),
                lastFetch = o.optLong("lastFetch", 0L),
                lastFullFetch = o.optLong("lastFullFetch", 0L),
                phones = o.optJSONArray("phones")?.let { a ->
                    List(a.length()) { a.optJSONObject(it)?.let(SharedPhone::fromJson) }.filterNotNull()
                }.orEmpty(),
                messagesTab = o.optBoolean("messagesTab", false),
                messagesCheckedAt = o.optLong("messagesCheckedAt", 0L),
            )
        }.getOrNull()

        fun listToJson(sources: List<Source>): String = JSONArray(sources.map { it.toJson() }).toString()

        fun listFromJson(json: String?): List<Source> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val a = JSONArray(json)
                List(a.length()) { a.optJSONObject(it)?.let(::fromJson) }.filterNotNull()
            }.getOrDefault(emptyList())
        }

        /** "Phone 2" for the second phone, skipping names already used. */
        fun defaultLabel(sources: List<Source>): String {
            val phones = Phones.of(sources)
            val used = phones.mapTo(HashSet()) { it.label.trim().lowercase() }
            return (phones.size + 1..phones.size + 2 + MAX).map { "Phone $it" }.first { it.lowercase() !in used }
        }

        /** The first colour no phone uses yet. */
        fun freeColor(sources: List<Source>): Int {
            val phones = Phones.of(sources)
            return (0 until COLORS).firstOrNull { c -> phones.none { it.colorIndex == c } } ?: (phones.size % COLORS)
        }

        /**
         * [source] after a download that found [found] phones (Phone ID → the host's own name, in the
         * order they appear). New phones get a name and a colour; known ones keep theirs. A sheet with
         * one phone keeps using the sheet's name and colour. [all] is every followed sheet (for colours).
         */
        fun withPhones(source: Source, found: List<Pair<String, String>>, all: List<Source>): Source {
            if (found.isEmpty()) return source
            val keys = found.map { it.first }.distinct()
            if (keys.size == 1) {
                // One phone: shown as the sheet itself (e.g. old rows were all claimed by the phone that sent them).
                return source.copy(phones = listOf(SharedPhone(keys.first(), source.label, source.colorIndex)))
            }
            // Phones whose rows are gone are dropped; a sheet that just became shared keeps its name for its first phone.
            val phones = source.phones.filter { it.key in keys }.toMutableList()
            if (phones.isEmpty()) phones += SharedPhone(keys.first(), source.label, source.colorIndex)
            for ((key, name) in found) {
                if (phones.any { it.key == key }) continue
                val others = all.filter { it.id != source.id } + source.copy(phones = phones)
                val taken = Phones.of(others).mapTo(HashSet()) { it.label.trim().lowercase() }
                val label = name.trim().takeIf { it.isNotEmpty() && it.lowercase() !in taken } ?: defaultLabel(others)
                phones += SharedPhone(key, label, freeColor(others))
            }
            return source.copy(phones = phones)
        }

        /** The phone that already follows the sheet in [link], other than [exceptId]. */
        fun duplicateOf(sources: List<Source>, link: String, exceptId: String? = null): Source? {
            val id = SheetRef.parse(link)?.id ?: return null
            return sources.firstOrNull { it.id != exceptId && SheetRef.parse(it.link)?.id == id }
        }
    }
}
