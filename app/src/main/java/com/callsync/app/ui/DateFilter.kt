package com.callsync.app.ui

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class DatePreset(val label: String) {
    ANY("Any date"),
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    LAST_7("Last 7 days"),
    LAST_30("Last 30 days"),
    THIS_MONTH("This month"),
    CUSTOM("Pick dates…"),
}

/** The call log's date filter: a preset, or the days picked in the calendar ([start]..[end], inclusive). */
data class DateFilter(val preset: DatePreset = DatePreset.ANY, val start: LocalDate? = null, val end: LocalDate? = null) {
    val active: Boolean get() = preset != DatePreset.ANY

    /** The days shown, or null for every day. */
    fun range(today: LocalDate = LocalDate.now()): ClosedRange<LocalDate>? = when (preset) {
        DatePreset.ANY -> null
        DatePreset.TODAY -> today..today
        DatePreset.YESTERDAY -> today.minusDays(1).let { it..it }
        DatePreset.LAST_7 -> today.minusDays(6)..today
        DatePreset.LAST_30 -> today.minusDays(29)..today
        DatePreset.THIS_MONTH -> today.withDayOfMonth(1)..today
        DatePreset.CUSTOM -> start?.let { s -> val e = end ?: s; if (e < s) e..s else s..e }
    }

    /** Calls without a readable date only show when no date is chosen. */
    fun matches(date: LocalDate?, today: LocalDate = LocalDate.now()): Boolean {
        val range = range(today) ?: return true
        return date != null && date in range
    }

    /** Text on the chip, e.g. "Last 7 days", "2 Dec" or "2 – 5 Dec". */
    fun label(today: LocalDate = LocalDate.now()): String {
        if (preset != DatePreset.CUSTOM) return if (preset == DatePreset.ANY) "Date" else preset.label
        val range = range(today) ?: return "Date"
        val s = range.start
        val e = range.endInclusive
        fun fmt(d: LocalDate, pattern: String) = d.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
        val year = if (s.year != today.year || e.year != today.year) " yyyy" else ""
        return when {
            s == e -> fmt(s, "d MMM$year")
            s.year == e.year && s.month == e.month -> fmt(s, "d") + " – " + fmt(e, "d MMM$year")
            else -> fmt(s, "d MMM") + " – " + fmt(e, "d MMM$year")
        }
    }

    /** For rememberSaveable. */
    fun save(): List<String> = listOf(preset.name, start?.toString().orEmpty(), end?.toString().orEmpty())

    companion object {
        fun restore(saved: List<String>): DateFilter = DateFilter(
            DatePreset.entries.firstOrNull { it.name == saved.getOrNull(0) } ?: DatePreset.ANY,
            saved.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
            saved.getOrNull(2)?.takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
        )
    }
}
