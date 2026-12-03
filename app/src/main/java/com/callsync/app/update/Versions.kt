package com.callsync.app.update

/** "MAJOR.MINOR.PATCH" versions, as used by releases (tags look like v1.2.0). */
object Versions {
    private val SEMVER = Regex("""^v?(\d+)\.(\d+)\.(\d+)$""")

    fun parse(text: String): List<Int>? =
        SEMVER.matchEntire(text.trim())?.groupValues?.drop(1)?.map { it.toInt() }

    /** True if [latest] is a higher version than [current]. False if either can't be read. */
    fun isNewer(latest: String, current: String): Boolean {
        val a = parse(latest) ?: return false
        val b = parse(current) ?: return false
        for (i in 0..2) if (a[i] != b[i]) return a[i] > b[i]
        return false
    }

    /** Release builds have a version like 1.2.0; development builds say "dev". */
    fun isRelease(current: String): Boolean = parse(current) != null
}
