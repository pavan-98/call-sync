package com.callsync.app.remote

import java.time.LocalDate
import java.util.Locale

/**
 * Downloading only recent days of the sheet instead of all of it.
 *
 * The host writes dates as plain text "yyyy-MM-dd", so Google's query language can select
 * `where A >= '2026-12-01'` (text comparison sorts ISO dates correctly). The downloaded rows replace
 * the cached rows from that date on; older cached rows are kept as they are.
 */
object Incremental {
    /** Days re-read before the newest cached date, for calls uploaded late. */
    const val OVERLAP_DAYS = 2L

    private val ISO_DATE = Regex("""\d{4}-\d{2}-\d{2}""")

    /** What to ask for: the date column's letter and the first date to fetch. */
    data class Plan(val dateColumn: Int, val columnLetter: String, val since: String)

    /**
     * Plans an incremental download from the cached rows (header first), or returns null when the whole
     * sheet must be downloaded: no cache, no Date column, or dates not written as yyyy-MM-dd.
     *
     * Dates after [today] (a host's clock was wrong once) don't count as the newest: starting from one of
     * them would leave out every new call until that day.
     */
    fun plan(cached: List<List<String>>, today: LocalDate = LocalDate.now()): Plan? {
        if (cached.size < 2) return null
        val dateColumn = cached.first().indexOfFirst { it.trim().lowercase(Locale.ROOT) == "date" }
        if (dateColumn < 0) return null
        val dates = cached.drop(1).filter { r -> r.any { it.isNotBlank() } }.map { it.getOrNull(dateColumn)?.trim().orEmpty() }
        if (dates.isEmpty() || !dates.all { ISO_DATE.matches(it) }) return null
        val newest = LocalDate.parse(dates.filter { it <= today.toString() }.maxOrNull() ?: return null)
        return Plan(dateColumn, columnLetter(dateColumn), newest.minusDays(OVERLAP_DAYS).toString())
    }

    /** The query sent to Google: every row on or after the plan's date. */
    fun query(plan: Plan): String = "select * where ${plan.columnLetter} >= '${plan.since}'"

    /** 0 → A, 25 → Z, 26 → AA. */
    fun columnLetter(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val r = (n - 1) % 26
            sb.insert(0, 'A' + r)
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    /**
     * Cached rows before the plan's date plus every downloaded row, header first. Returns null when the
     * downloaded table doesn't have the same columns (the sheet changed: download all of it instead).
     */
    fun merge(cached: List<List<String>>, fetched: List<List<String>>, plan: Plan): List<List<String>>? {
        if (fetched.isEmpty()) return null
        val header = cached.first()
        if (normalize(fetched.first()) != normalize(header)) return null
        val kept = cached.drop(1).filter { r -> r.getOrNull(plan.dateColumn)?.trim().orEmpty() < plan.since }
        val added = fetched.drop(1).filter { r -> r.any { it.isNotBlank() } }
        return listOf(header) + kept + added
    }

    /** Google answers a bad query with HTTP 200, a CSV content type and a JSON error body. */
    fun isError(body: String): Boolean = body.trimStart().startsWith("{") && body.contains("\"status\":\"error\"")

    private fun normalize(row: List<String>) = row.map { it.trim().lowercase(Locale.ROOT) }.dropLastWhile { it.isEmpty() }
}

/** Writes rows as CSV with every field quoted, like Google's own export. */
object CsvWriter {
    fun write(rows: List<List<String>>): String = buildString {
        rows.forEach { row ->
            append(row.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" })
            append('\n')
        }
    }
}
