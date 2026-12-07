package com.callsync.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.callsync.app.data.Settings
import com.callsync.app.remote.ReceiverRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Updating a receiver from 1.4 (one sheet) keeps its sheet and downloaded calls as "Phone 1".
 * Runs with the screenshots: ./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*ReceiverMigrationTest*'
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReceiverMigrationTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val link = "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-ABCD/edit"

    @Test
    fun oneSheetBecomesPhoneOne() {
        // What 1.4 left behind.
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putString("receiver_link", link)
            .putString("receiver_tab_param", "sheet=Call%20Records")
            .putLong("receiver_last_fetch", 1_000L)
            .putLong("receiver_last_full_fetch", 900L)
            .commit()
        File(app.filesDir, "receiver").mkdirs()
        File(app.filesDir, "receiver/calls.csv").writeText(
            "\"Date\",\"Time\",\"Type\",\"Number\",\"Name\",\"ID\"\n" +
                "\"2026-12-03\",\"09:00:00\",\"Missed\",\"9000000001\",\"Ravi\",\"1\"\n",
        )

        val repo = ReceiverRepository(app)
        val source = repo.sources.single()
        assertEquals("Phone 1", source.label)
        assertEquals(link, source.link)
        assertEquals("sheet=Call%20Records", source.tabParam)
        assertEquals(1_000L, source.lastFetch)
        assertEquals(900L, source.lastFullFetch)
        // The downloaded calls moved with it: nothing to download again, nothing announced twice.
        assertEquals(listOf("Ravi"), repo.cached().map { it.name })
        assertEquals(source.id, repo.cached().single().sourceId)
        assertFalse(File(app.filesDir, "receiver/calls.csv").exists())
        assertNull(Settings(app).legacySheet)
        assertEquals(1_000L, Settings(app).receiverLastFetch)

        // Runs once: a second start changes nothing.
        assertEquals(listOf(source), ReceiverRepository(app).sources)
    }

    @Test
    fun removingTheLastPhoneDisconnects() {
        val settings = Settings(app)
        settings.receiverSources = listOf(
            com.callsync.app.data.Source("a", "Shop", link, 0, lastFetch = 5L),
        )
        settings.receiverDefaultSource = "a"
        settings.receiverLastFetch = 5L
        File(app.filesDir, "receiver").mkdirs()
        File(app.filesDir, "receiver/a.csv").writeText("\"Number\"\n\"9000000001\"\n")

        ReceiverRepository(app).remove("a")
        assertTrue(settings.receiverSources.isEmpty())
        assertEquals("", settings.receiverDefaultSource)
        assertEquals(0L, settings.receiverLastFetch)
        assertFalse(File(app.filesDir, "receiver/a.csv").exists())
    }

    @Test
    fun renameAndRecolourChangeOnlyTheirOwnField() {
        val settings = Settings(app)
        settings.receiverSources = listOf(com.callsync.app.data.Source("a", "Phone 1", link, 0))
        val repo = ReceiverRepository(app)
        repo.update("a", label = "Shop")
        repo.update("a", colorIndex = 2)
        repo.update("a", label = "  ")
        assertEquals("Shop", repo.sources.single().label)
        assertEquals(2, repo.sources.single().colorIndex)
    }

    @Test
    fun aPhoneUploadingUnderTwoPhoneIdsIsShownOnce() {
        // 1.6.0 split this sheet into two phones: rows without a Phone ID, and the same calls again after the update.
        val settings = Settings(app)
        settings.receiverSources = listOf(
            com.callsync.app.data.Source(
                "a", "Phone 1", link, 0, lastFetch = 5L, labelSet = false,
                phones = listOf(
                    com.callsync.app.data.Source.SharedPhone("", "Phone 1", 0),
                    com.callsync.app.data.Source.SharedPhone("pX", "Galaxy", 1),
                ),
            ),
        )
        File(app.filesDir, "receiver").mkdirs()
        val header = "\"Date\",\"Time\",\"Type\",\"Number\",\"Name\",\"Duration (sec)\",\"ID\",\"Phone\",\"Phone ID\"\n"
        fun row(day: Int, id: String, phone: String, pid: String) =
            "\"2026-12-0$day\",\"09:00:00\",\"Missed\",\"9000000001\",\"Ravi\",\"0\",\"$id\",\"$phone\",\"$pid\"\n"
        File(app.filesDir, "receiver/a.csv").writeText(
            header + row(1, "c1", "", "") + row(2, "c2", "", "") + row(3, "c3", "", "") +
                row(2, "c2", "Galaxy", "pX") + row(3, "c3", "Galaxy", "pX") + row(4, "c4", "Galaxy", "pX"),
        )

        // Grouped again from the downloaded copy (as after a download): one phone, each call once.
        val repo = ReceiverRepository(app)
        repo.showTogether("a/pX")
        val source = repo.sources.single()
        assertFalse(source.shared)
        assertEquals("Galaxy", source.label) // the host's own name, as none was typed here
        assertEquals(listOf("c4", "c3", "c2", "c1"), repo.cached().map { it.id })
        assertTrue(repo.cached().all { it.phoneId == "a" })

        // "Show separately" brings back the rows without a Phone ID as a phone of their own, and back again.
        repo.showSeparately("a")
        assertEquals(2, com.callsync.app.data.Phones.of(repo.sources).size)
        assertEquals(6, repo.cached().size)
        repo.showTogether("a/")
        assertEquals(1, com.callsync.app.data.Phones.of(repo.sources).size)
        assertEquals(4, repo.cached().size)
    }
}
