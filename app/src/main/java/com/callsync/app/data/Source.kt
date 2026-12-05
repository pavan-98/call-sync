package com.callsync.app.data

import com.callsync.app.remote.SheetRef
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Receiver: one host phone it follows, through that phone's shared Google Sheet. A receiver follows
 * up to [MAX] phones; each one keeps its own downloaded copy (receiver/<id>.csv).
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
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("label", label).put("link", link).put("color", colorIndex)
        .put("tab", tabParam).put("lastFetch", lastFetch).put("lastFullFetch", lastFullFetch)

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
            val used = sources.mapTo(HashSet()) { it.label.trim().lowercase() }
            return (sources.size + 1..sources.size + 1 + MAX).map { "Phone $it" }.first { it.lowercase() !in used }
        }

        /** The first colour no phone uses yet. */
        fun freeColor(sources: List<Source>): Int =
            (0 until COLORS).firstOrNull { c -> sources.none { it.colorIndex == c } } ?: (sources.size % COLORS)

        /** The phone that already follows the sheet in [link], other than [exceptId]. */
        fun duplicateOf(sources: List<Source>, link: String, exceptId: String? = null): Source? {
            val id = SheetRef.parse(link)?.id ?: return null
            return sources.firstOrNull { it.id != exceptId && SheetRef.parse(it.link)?.id == id }
        }
    }
}
