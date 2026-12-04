package com.callsync.app

import com.callsync.app.contact.PhoneNumbers
import com.callsync.app.update.UpdateChecker
import com.callsync.app.update.Versions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImprovementsTest {
    @Test
    fun whatsappNumbers() {
        assertEquals("919876543210", PhoneNumbers.whatsappDigits("9876543210", "+91"))
        assertEquals("919876543210", PhoneNumbers.whatsappDigits("098765 43210", "+91"))
        assertEquals("919876543210", PhoneNumbers.whatsappDigits("+91 98765-43210", ""))
        assertEquals("919876543210", PhoneNumbers.whatsappDigits("0091 9876543210", ""))
        assertEquals("919876543210", PhoneNumbers.whatsappDigits("919876543210", "+91"))
        assertEquals("14155550100", PhoneNumbers.whatsappDigits("(415) 555-0100", "+1"))
        assertNull(PhoneNumbers.whatsappDigits("9876543210", ""))
        assertNull(PhoneNumbers.whatsappDigits("Private / unknown", "+91"))
        assertNull(PhoneNumbers.whatsappDigits("123", "+91"))
    }

    @Test
    fun sameContactWhateverTheFormat() {
        val k = PhoneNumbers.key("9876543210")
        assertEquals(k, PhoneNumbers.key("+91 98765 43210"))
        assertEquals(k, PhoneNumbers.key("098765-43210"))
        assertEquals("private / unknown", PhoneNumbers.key("Private / unknown"))
    }

    @Test
    fun callingCodes() {
        assertEquals("+91", PhoneNumbers.callingCode("in"))
        assertEquals("+1", PhoneNumbers.callingCode("US"))
        assertEquals("", PhoneNumbers.callingCode(null))
        assertEquals("", PhoneNumbers.callingCode("ZZ"))
    }

    @Test
    fun versionComparison() {
        assertTrue(Versions.isNewer("1.2.0", "1.1.0"))
        assertTrue(Versions.isNewer("v1.10.0", "1.9.9"))
        assertTrue(Versions.isNewer("2.0.0", "1.99.99"))
        assertFalse(Versions.isNewer("1.2.0", "1.2.0"))
        assertFalse(Versions.isNewer("1.1.9", "1.2.0"))
        assertFalse(Versions.isNewer("1.2.0", "dev"))
        assertFalse(Versions.isRelease("dev"))
        assertTrue(Versions.isRelease("1.2.0"))
    }

    @Test
    fun readsGithubRelease() {
        val json = """
            {"tag_name":"v1.2.0","html_url":"https://github.com/x/y/releases/tag/v1.2.0","body":"### New\n- Swipe",
             "assets":[{"name":"CallSync-GoogleSheets-Script.txt","browser_download_url":"https://x/s.txt","size":10},
                       {"name":"CallSync-1.2.0.apk","browser_download_url":"https://x/a.apk","size":9000000}]}
        """.trimIndent()
        val r = UpdateChecker.parse(json)
        assertEquals("1.2.0", r.version)
        assertEquals("https://x/a.apk", r.apkUrl)
        assertEquals(9_000_000L, r.apkSize)
        assertEquals("### New\n- Swipe", r.notes)
    }

    @Test fun parsesChangelog() {
        val blocks = com.callsync.app.ui.Markdown.parse(
            "# Changelog\n\nIntro line\none.\n\n## [1.3.0]\n\n### New\n- **Call directly** setting\n\n## [1.2.0]\n- Swipe",
        )
        assertEquals(
            listOf(
                com.callsync.app.ui.Block.Paragraph("Intro line one."),
                com.callsync.app.ui.Block.Version("1.3.0"),
                com.callsync.app.ui.Block.Heading("New"),
                com.callsync.app.ui.Block.Bullet("**Call directly** setting"),
                com.callsync.app.ui.Block.Version("1.2.0"),
                com.callsync.app.ui.Block.Bullet("Swipe"),
            ),
            blocks,
        )
    }

    @Test fun bundledChangelogHasCurrentSection() {
        // The top section is what the release workflow publishes and what the app shows first.
        val text = java.io.File("../CHANGELOG.md").readText()
        val first = com.callsync.app.ui.Markdown.parse(text).filterIsInstance<com.callsync.app.ui.Block.Version>().first()
        assertTrue(Versions.isRelease(first.version))
    }

    @Test fun releaseNotesItalicAndBold() {
        val s = com.callsync.app.ui.inlineMarkdown("Choose *Missed calls* or **Call back**, 5 * 3 stays")
        assertEquals("Choose Missed calls or Call back, 5 * 3 stays", s.text)
        val italic = s.spanStyles.single { it.item.fontStyle == androidx.compose.ui.text.font.FontStyle.Italic }
        assertEquals("Missed calls", s.text.substring(italic.start, italic.end))
        val bold = s.spanStyles.single { it.item.fontWeight == androidx.compose.ui.text.font.FontWeight.Bold }
        assertEquals("Call back", s.text.substring(bold.start, bold.end))
    }
}
