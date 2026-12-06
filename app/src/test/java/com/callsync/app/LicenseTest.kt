package com.callsync.app

import com.callsync.app.ui.licenseParagraphs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicenseTest {
    @Test
    fun wrappedLinesAreJoinedIntoParagraphs() {
        val text = "                    GNU GENERAL PUBLIC LICENSE\n                       Version 3, 29 June 2007\n\n" +
            "  Everyone is permitted to copy and distribute verbatim copies\nof this license document.\r\n  \r\n  0. Definitions.\n"
        assertEquals(
            listOf("GNU GENERAL PUBLIC LICENSE Version 3, 29 June 2007", "Everyone is permitted to copy and distribute verbatim copies of this license document.", "0. Definitions."),
            licenseParagraphs(text),
        )
    }

    @Test
    fun bundledLicenseIsTheGpl() {
        val license = File("../LICENSE").takeIf { it.exists() } ?: File("LICENSE")
        val paragraphs = licenseParagraphs(license.readText())
        assertEquals("GNU GENERAL PUBLIC LICENSE Version 3, 29 June 2007", paragraphs.first())
        assertTrue(paragraphs.none { it.contains('\n') })
    }
}
