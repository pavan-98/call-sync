package com.callsync.app.data

/**
 * A host phone as the receiver shows it: a whole sheet ([key] null), or one phone in a sheet shared
 * by several ([key] = its Phone ID). [id] is what the call log's phone filter and the settings use.
 */
data class Phone(val id: String, val sourceId: String, val key: String?, val label: String, val colorIndex: Int)

object Phones {
    /** Every phone of every followed sheet, in the order the sheets were added. */
    fun of(sources: List<Source>): List<Phone> = sources.flatMap { s ->
        if (!s.shared) listOf(Phone(s.id, s.id, null, s.label, s.colorIndex))
        else s.phones.map { p -> Phone(idOf(s.id, p.key), s.id, p.key, p.label, p.colorIndex) }
    }

    fun idOf(sourceId: String, key: String) = "$sourceId/$key"

    /** The id of the phone that uploaded a row with Phone ID [key] to [source]. */
    fun idFor(source: Source?, sourceId: String, key: String): String =
        if (source == null || !source.shared) sourceId else idOf(sourceId, key)
}
