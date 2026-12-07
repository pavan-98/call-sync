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
    /**
     * Whether [label] was chosen on this phone. If not, the sheet is shown under the name the host
     * phone gives itself, and follows it when the host is renamed.
     */
    val labelSet: Boolean = true,
    /**
     * Phone IDs in the sheet that are another Phone ID of the same phone (an earlier install, or rows
     * from before Phone IDs existed), with the phone they are shown as. See [PhoneGroups].
     */
    val merged: List<Merged> = emptyList(),
    /** Phone IDs the user chose to see as phones of their own instead of merged ("" for rows without one). */
    val separate: Set<String> = emptySet(),
) {
    /** One host phone in a sheet shared by several. [key] is its Phone ID ("" for rows that have none). */
    data class SharedPhone(
        val key: String,
        val label: String,
        val colorIndex: Int,
        /** Whether [label] was chosen on this phone (otherwise it follows the host's own name). */
        val named: Boolean = false,
    ) {
        fun toJson(): JSONObject = JSONObject().put("key", key).put("label", label).put("color", colorIndex).put("named", named)

        companion object {
            fun fromJson(o: JSONObject): SharedPhone? = runCatching {
                SharedPhone(o.getString("key"), o.getString("label"), o.optInt("color", 0), o.optBoolean("named", false))
            }.getOrNull()
        }
    }

    /** Phone ID [key] is shown as the phone with Phone ID [into]; [name] is the host's name in its rows. */
    data class Merged(val key: String, val into: String, val name: String) {
        fun toJson(): JSONObject = JSONObject().put("key", key).put("into", into).put("name", name)

        companion object {
            fun fromJson(o: JSONObject): Merged? = runCatching {
                Merged(o.getString("key"), o.getString("into"), o.optString("name", ""))
            }.getOrNull()
        }
    }

    /** Whether several host phones upload to this sheet. */
    val shared: Boolean get() = phones.size > 1

    /** The Phone ID that rows with Phone ID [key] are shown under. */
    fun canonical(key: String): String = merged.firstOrNull { it.key == key }?.into ?: key

    /** The other Phone IDs shown as the phone with Phone ID [key]. */
    fun mergedInto(key: String): List<Merged> = merged.filter { it.into == key }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("label", label).put("link", link).put("color", colorIndex)
        .put("tab", tabParam).put("lastFetch", lastFetch).put("lastFullFetch", lastFullFetch)
        .put("phones", JSONArray(phones.map { it.toJson() }))
        .put("messagesTab", messagesTab).put("messagesCheckedAt", messagesCheckedAt)
        .put("labelSet", labelSet)
        .put("merged", JSONArray(merged.map { it.toJson() }))
        .put("separate", JSONArray(separate.toList()))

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
                // Saved before 1.6.1: names like "Phone 2" were given by the app, anything else was typed.
                labelSet = if (o.has("labelSet")) o.optBoolean("labelSet") else !AUTO_LABEL.matches(o.getString("label")),
                merged = o.optJSONArray("merged")?.let { a ->
                    List(a.length()) { a.optJSONObject(it)?.let(Merged::fromJson) }.filterNotNull()
                }.orEmpty(),
                separate = o.optJSONArray("separate")?.let { a -> List(a.length()) { a.optString(it) }.toSet() }.orEmpty(),
            )
        }.getOrNull()

        private val AUTO_LABEL = Regex("Phone \\d+")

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
         * [source] after a download that found the phones in [groups] (see [PhoneGroups], oldest first).
         * Known phones keep their colour, and the name chosen on this phone; otherwise they are shown
         * under the host's own name, which follows renames on the host. New phones get a free colour.
         * A sheet with one phone is shown as the sheet itself, with the sheet's name and colour. [all] is
         * every followed sheet (for names and colours already in use).
         */
        fun withPhones(source: Source, groups: List<PhoneGroups.Group>, all: List<Source>): Source {
            if (groups.isEmpty()) return source
            val others = all.filter { it.id != source.id }
            fun taken(mine: List<SharedPhone>) =
                (Phones.of(others).map { it.label } + mine.map { it.label }).mapTo(HashSet()) { it.trim().lowercase() }
            val merged = groups.flatMap { g ->
                (g.members - g.key).map { k -> Merged(k, g.key, g.memberNames[k].orEmpty()) }
            }

            if (groups.size == 1) {
                val g = groups.first()
                // A phone merged from a shared sheet keeps the name and colour chosen for it.
                val named = source.phones.filter { it.key in g.members && it.named }
                    .let { list -> list.firstOrNull { it.key == g.key } ?: list.firstOrNull() }
                    ?.takeIf { source.shared }
                val color = named?.colorIndex ?: source.colorIndex
                val host = g.name.trim()
                val (label, set) = when {
                    named != null -> named.label to true
                    source.labelSet -> source.label to true
                    host.isNotEmpty() && host.lowercase() !in taken(emptyList()) -> host to false
                    else -> source.label to false
                }
                return source.copy(
                    label = label,
                    labelSet = set,
                    colorIndex = color,
                    phones = listOf(SharedPhone(g.key, label, color, set)),
                    merged = merged,
                )
            }

            // Known phones keep their name and colour, also when shown under a newer Phone ID of the same phone.
            val phones = mutableListOf<SharedPhone>()
            for (g in groups) {
                val known = source.phones.filter { it.key in g.members }
                val pick = known.firstOrNull { it.key == g.key && it.named } ?: known.firstOrNull { it.named }
                    ?: known.firstOrNull { it.key == g.key } ?: known.firstOrNull()
                if (pick != null) phones += pick.copy(key = g.key)
            }
            // A sheet that just became shared: its first phone keeps the sheet's name and colour.
            if (phones.isEmpty()) phones += SharedPhone(groups.first().key, source.label, source.colorIndex, source.labelSet)
            // The host's own name, for phones not named here.
            for (i in phones.indices) {
                val p = phones[i]
                if (p.named) continue
                val host = groups.first { it.key == p.key }.name.trim()
                if (host.isNotEmpty() && host != p.label && host.lowercase() !in taken(phones.filterIndexed { j, _ -> j != i })) {
                    phones[i] = p.copy(label = host)
                }
            }
            for (g in groups) {
                if (phones.any { it.key == g.key }) continue
                val context = others + source.copy(phones = phones)
                val host = g.name.trim()
                val label = host.takeIf { it.isNotEmpty() && it.lowercase() !in taken(phones) } ?: defaultLabel(context)
                phones += SharedPhone(g.key, label, freeColor(context))
            }
            val order = groups.map { it.key }
            return source.copy(phones = phones.sortedBy { order.indexOf(it.key) }, merged = merged)
        }

        /** The phone that already follows the sheet in [link], other than [exceptId]. */
        fun duplicateOf(sources: List<Source>, link: String, exceptId: String? = null): Source? {
            val id = SheetRef.parse(link)?.id ?: return null
            return sources.firstOrNull { it.id != exceptId && SheetRef.parse(it.link)?.id == id }
        }
    }
}
