package com.callsync.app.remote

/** A Google Sheet identified by its ID and, optionally, the tab ("gid") the link pointed to. */
data class SheetRef(val id: String, val gid: String? = null) {
    companion object {
        private val ID_IN_URL = Regex("""/spreadsheets/(?:u/\d+/)?d/(?:e/)?([A-Za-z0-9_-]{20,})""")
        private val GID = Regex("""[#?&]gid=(\d+)""")
        private val BARE_ID = Regex("""^[A-Za-z0-9_-]{25,}$""")

        /** Reads a share link (".../spreadsheets/d/<ID>/edit?usp=sharing") or a bare sheet ID. Null if neither. */
        fun parse(link: String): SheetRef? {
            val text = link.trim()
            ID_IN_URL.find(text)?.let { m ->
                return SheetRef(m.groupValues[1], GID.find(text)?.groupValues?.get(1))
            }
            return if (BARE_ID.matches(text)) SheetRef(text) else null
        }
    }
}
