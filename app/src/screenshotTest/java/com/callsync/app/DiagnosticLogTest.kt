package com.callsync.app

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.callsync.app.data.CallDatabase
import com.callsync.app.data.CallRecord
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.data.Source
import com.callsync.app.diag.AppLog
import com.callsync.app.diag.DiagnosticReport
import com.callsync.app.diag.LogExport
import com.callsync.app.sync.SyncManager
import com.callsync.app.ui.Actions
import com.callsync.app.ui.AppTheme
import com.callsync.app.ui.DiagnosticLogRow
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Makes real diagnostic logs on a simulated phone. No sheet is contacted: the phones have no sheet, or
 * a link that can't be read. Runs with: ./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*DiagnosticLogTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class DiagnosticLogTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val settings = Settings(app)

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
        CallDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        // AppLog keeps the first test's folder; each test has its own.
        AppLog::class.java.getDeclaredField("file").apply { isAccessible = true }.set(null, null)
        AppLog.start(app)
    }

    /** The reported problem: every sync looks fine on the host, but no sheet was ever set. */
    @Test
    fun hostThatSyncsWithoutErrorButUploadsNothing() {
        settings.role = Role.HOST
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALL_LOG)
        CallDatabase.get(app).insertAll(listOf(CallRecord(System.currentTimeMillis() - 60_000, "+919876543210", "Priya Nair", 1, 5)))
        val sync = SyncManager(app).sync("test")
        assertTrue("the app shows no problem", sync.ok)

        val report = DiagnosticReport.create(app)
        assertTrue(report.findings.toString(), report.findings.any { "No Google Sheets URL is set" in it })
        assertTrue(report.text, "Sync started (test)" in report.text)
        assertTrue(report.text, "W [host] No Google Sheets URL is set" in report.text)
        assertTrue(report.text, "waiting to be uploaded: 1" in report.text)
        assertFalse(report.text, "Couldn't be read" in report.text)
        assertFalse("no numbers or names", "98765" in report.text || "Priya" in report.text)
        println(report.text)
    }

    @Test
    fun receiverWithABrokenSheet() {
        settings.role = Role.RECEIVER
        settings.receiverSources = listOf(Source("s1", "Shop", "not a link", 0))
        val report = DiagnosticReport.create(app)
        assertTrue(report.findings.toString(), report.findings.any { "couldn't be updated: That isn't a Google Sheets link" in it })
        assertFalse(report.text, "Couldn't be read" in report.text)
        println(report.text)
    }

    @Test
    fun savedFromSettingsAndShared() {
        settings.role = Role.HOST
        rule.setContent { AppTheme { DiagnosticLogRow(Role.HOST, onSaved = {}) } }
        rule.onNodeWithText("Save diagnostic log").performClick()
        rule.waitUntil(20_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("What looks wrong").performScrollTo()
        captureScreenRoboImage("build/diagnostic-log.png")

        rule.onNodeWithText("Share").performClick()
        val chooser = shadowOf(app).nextStartedActivity ?: shadowOf(rule.activity).nextStartedActivity
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!!
        assertEquals("text/plain", send.type)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)!!
        assertTrue(uri.toString(), uri.lastPathSegment!!.matches(Regex("CallSync-log-host-[0-9-]+\\.txt")))
    }

    /** Android 8 and 9 write to the Downloads folder itself, which needs a permission. */
    @Test
    @Config(sdk = [28])
    fun downloadsOnAndroid9() {
        settings.role = Role.HOST
        assertTrue(LogExport.needsPermission(app))
        assertTrue("still made for sharing", LogExport.save(app).let { it.error != null && it.file.exists() })
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        val saved = LogExport.save(app)
        assertEquals(null, saved.error)
        @Suppress("DEPRECATION")
        val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
        assertEquals(saved.file.readText(), java.io.File(dir, saved.file.name).readText())
    }
}
