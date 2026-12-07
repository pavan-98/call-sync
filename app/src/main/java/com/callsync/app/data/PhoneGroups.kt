package com.callsync.app.data

/**
 * Receiver: decides which Phone IDs in one sheet are really the same phone.
 *
 * A host uploads every call and message with an ID made from the call itself (its time to the
 * millisecond and the number), so the same phone always gives a row the same ID. Two different
 * phones never do. When one phone uploaded under two Phone IDs (a reinstall, cleared data, or a
 * second copy of the app), both have rows with the same IDs: they are shown as one phone.
 *
 * Rows without a Phone ID were stored before Phone IDs existed (old app or old script). They are
 * never a phone of their own when the sheet has phones with an ID: they belong to the phone that
 * has been in the sheet the longest, which is whoever used the sheet first.
 *
 * Phone IDs in [separate] (the user chose to see them separately) are never merged with another;
 * "" in it keeps the rows without a Phone ID apart too.
 */
object PhoneGroups {
    /** Shared IDs that make two Phone IDs the same phone (or all of a phone's rows, if it has fewer). */
    const val MIN_SHARED = 3

    /** One row of the sheet: its phone's [key] ("" when blank), [id], the host's [name], and its time [order]. */
    data class Row(val key: String, val id: String, val name: String, val order: Long)

    /**
     * One phone after grouping: its [key] (the Phone ID it is shown under), the host's newest [name],
     * every Phone ID in it, and the host's newest name in each of those ([memberNames]).
     */
    data class Group(val key: String, val name: String, val members: Set<String>, val memberNames: Map<String, String> = emptyMap())

    /** [groups] in the order they started uploading (oldest first); [canonical] maps every Phone ID to its group's key. */
    data class Result(val groups: List<Group>, val canonical: Map<String, String>)

    fun of(rows: List<Row>, separate: Set<String> = emptySet()): Result {
        if (rows.isEmpty()) return Result(emptyList(), emptyMap())
        val first = HashMap<String, Long>()
        val last = HashMap<String, Long>()
        val ids = HashMap<String, HashSet<String>>()
        for (r in rows) {
            first[r.key] = minOf(first[r.key] ?: Long.MAX_VALUE, r.order)
            last[r.key] = maxOf(last[r.key] ?: Long.MIN_VALUE, r.order)
            if (r.id.isNotEmpty()) ids.getOrPut(r.key) { HashSet() } += r.id
        }
        val keys = first.keys.sortedWith(compareBy<String>({ first.getValue(it) }, { it }))

        // Phone IDs that share rows are one phone (union-find).
        val parent = HashMap<String, String>()
        fun find(k: String): String {
            var x = k
            while (parent[x] != null && parent[x] != x) x = parent.getValue(x)
            return x
        }
        val mergeable = keys.filter { it.isNotEmpty() && it !in separate }
        for (i in mergeable.indices) for (j in i + 1 until mergeable.size) {
            val a = ids[mergeable[i]].orEmpty()
            val b = ids[mergeable[j]].orEmpty()
            if (a.isEmpty() || b.isEmpty()) continue
            val (small, large) = if (a.size <= b.size) a to b else b to a
            val shared = small.count { it in large }
            if (shared > 0 && shared >= minOf(MIN_SHARED, small.size)) {
                val ra = find(mergeable[i])
                val rb = find(mergeable[j])
                if (ra != rb) parent[rb] = ra
            }
        }
        val members = LinkedHashMap<String, MutableSet<String>>()
        for (k in keys) if (k.isNotEmpty()) members.getOrPut(find(k)) { LinkedHashSet() } += k

        // Rows without a Phone ID join the phone that has been in the sheet the longest.
        if ("" in first) {
            val oldest = members.entries.minByOrNull { (_, m) -> m.minOf { first.getValue(it) } }
            if (oldest == null || "" in separate) members[""] = linkedSetOf("") else oldest.value += ""
        }

        // Each phone is shown under its newest Phone ID (the install that uploads now), with its newest name.
        val canonical = HashMap<String, String>()
        val groups = members.values.map { m ->
            val key = m.filter { it.isNotEmpty() }.maxWithOrNull(compareBy({ last.getValue(it) }, { first.getValue(it) })) ?: ""
            m.forEach { canonical[it] = key }
            Group(key, "", m)
        }
        val newestName = HashMap<String, Pair<Long, String>>()
        val keyName = HashMap<String, Pair<Long, String>>()
        for (r in rows) {
            if (r.name.isBlank()) continue
            val g = canonical[r.key] ?: continue
            val seen = newestName[g]
            if (seen == null || r.order >= seen.first) newestName[g] = r.order to r.name.trim()
            val own = keyName[r.key]
            if (own == null || r.order >= own.first) keyName[r.key] = r.order to r.name.trim()
        }
        val ordered = groups
            .map { g -> g.copy(name = newestName[g.key]?.second.orEmpty(), memberNames = g.members.associateWith { keyName[it]?.second.orEmpty() }) }
            .sortedWith(compareBy<Group>({ g -> g.members.minOf { first.getValue(it) } }, { it.key }))
        return Result(ordered, canonical)
    }
}
