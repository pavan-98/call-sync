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
}
