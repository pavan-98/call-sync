package com.callsync.app

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performTouchInput
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.callsync.app.data.CallDatabase
import com.callsync.app.data.CallRecord
import com.callsync.app.data.CallTypes
import com.callsync.app.data.MessageRecord
import com.callsync.app.data.MessageTypes
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.data.Source
import com.callsync.app.data.ThemeStyle
import com.callsync.app.export.ExportFormat
import com.callsync.app.ui.AboutScreen
import com.callsync.app.ui.AppTheme
import com.callsync.app.ui.AppViewModel
import com.callsync.app.ui.ContactScreen
import com.callsync.app.ui.HostScreen
import com.callsync.app.ui.ReceiverScreen
import com.callsync.app.ui.ReceiverViewModel
import com.callsync.app.ui.RolePickerScreen
import com.callsync.app.ui.SettingsScreen
import com.callsync.app.ui.WelcomeScreen
import com.callsync.app.contact.PhoneNumbers
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import com.callsync.app.ui.DocumentScreen
import com.callsync.app.ui.Document
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Renders the README screenshots with made-up demo data (never real calls):
 *   ./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*Screenshots*'
 * Images are written to docs/screenshots/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class Screenshots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val dir = System.getProperty("screenshots.dir") ?: "build/screenshots"
    private fun path(name: String) = "$dir/$name.png"

    private data class Demo(val daysAgo: Long, val time: String, val type: String, val number: String, val name: String, val sec: Long)

    private val demo = listOf(
        Demo(0, "16:42:10", "Outgoing", "9876500011", "Arjun Sharma", 252),
        Demo(0, "15:05:44", "Missed", "9876500022", "Priya Nair", 0),
        Demo(0, "13:21:09", "Incoming", "9876500033", "Ravi Kumar", 431),
        Demo(0, "11:48:30", "Outgoing", "9876500044", "Office – Front Desk", 95),
        Demo(0, "10:02:17", "Incoming", "9876500022", "Priya Nair", 188),
        Demo(0, "09:15:00", "Outgoing", "9876500055", "", 61),
        Demo(1, "19:20:41", "Rejected", "9876500066", "Unknown Caller", 0),
        Demo(1, "18:03:12", "Outgoing", "9876500022", "Priya Nair", 742),
        Demo(1, "14:44:59", "Incoming", "9876500077", "Meera Iyer", 3725),
        Demo(1, "12:10:05", "Missed", "9876500011", "Arjun Sharma", 0),
        Demo(1, "09:31:26", "Outgoing", "9876500088", "Karthik Reddy", 315),
        Demo(2, "20:15:00", "Incoming", "9876500022", "Priya Nair", 64),
        Demo(2, "17:40:33", "Outgoing", "9876500099", "Sneha Patel", 128),
        Demo(2, "11:12:48", "Missed", "Private / unknown", "", 0),
        Demo(3, "16:00:00", "Outgoing", "9876500022", "Priya Nair", 905),
        Demo(4, "10:30:00", "Incoming", "9876500033", "Ravi Kumar", 210),
    )

    /** Calls on a second host phone ("Home"), so the call log shows calls from two phones. */
    private val homeDemo = listOf(
        Demo(0, "14:10:00", "Incoming", "9876500022", "Priya Nair", 320),
        Demo(0, "12:35:20", "Missed", "9876500099", "Sneha Patel", 0),
        Demo(1, "20:05:00", "Outgoing", "9876500100", "Mom", 1260),
        Demo(2, "08:45:00", "Incoming", "9876500111", "Plumber – Suresh", 140),
    )

    private data class DemoMessage(val daysAgo: Long, val time: String, val sent: Boolean, val number: String, val name: String, val text: String)

    private val demoMessages = listOf(
        DemoMessage(0, "16:50:02", false, "9876500011", "Arjun Sharma", "Reached the site. Can you send the drawings when you're back?"),
        DemoMessage(0, "15:07:30", false, "9876500022", "Priya Nair", "Called you just now, please call back when free."),
        DemoMessage(0, "15:10:12", true, "9876500022", "Priya Nair", "In a meeting, will call you at 4."),
        DemoMessage(0, "12:01:45", false, "AX-SHOPCO", "", "Your order #48213 has been packed and will be delivered tomorrow."),
        DemoMessage(1, "18:30:00", true, "9876500077", "Meera Iyer", "Thanks for today! Sending the invoice by evening."),
        DemoMessage(1, "09:12:10", false, "9876500088", "Karthik Reddy", "Running 10 minutes late, sorry."),
    )

    private fun messagesCsv(messages: List<DemoMessage>): String {
        val today = LocalDate.now()
        return buildString {
            appendLine("\"Date\",\"Time\",\"Day\",\"Type\",\"Number\",\"Name\",\"Message\",\"ID\",\"Phone\",\"Phone ID\"")
            messages.forEachIndexed { i, m ->
                appendLine("\"${today.minusDays(m.daysAgo)}\",\"${m.time}\",\"\",\"${if (m.sent) "Sent" else "Received"}\",\"${m.number}\",\"${m.name}\",\"${m.text}\",\"m$i\",\"Shop\",\"pshop\"")
            }
        }
    }

    private fun sheetCsv(calls: List<Demo>): String {
        val today = LocalDate.now()
        return buildString {
            appendLine("\"Date\",\"Time\",\"Day\",\"Type\",\"Number\",\"Name\",\"Duration\",\"Duration (sec)\",\"ID\"")
            calls.forEachIndexed { i, d ->
                appendLine("\"${today.minusDays(d.daysAgo)}\",\"${d.time}\",\"\",\"${d.type}\",\"${d.number}\",\"${d.name}\",\"\",\"${d.sec}\",\"$i\"")
            }
        }
    }

    @Before
    fun setUp() {
        File(dir).mkdirs()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        // Robolectric gives every test a fresh app and files; drop the database kept from the last test.
        CallDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        val today = LocalDate.now()
        // Receiver: the downloaded sheets of two host phones.
        File(app.filesDir, "receiver").mkdirs()
        File(app.filesDir, "receiver/shop.csv").writeText(sheetCsv(demo))
        File(app.filesDir, "receiver/home.csv").writeText(sheetCsv(homeDemo))
        File(app.filesDir, "receiver/shop.messages.csv").writeText(messagesCsv(demoMessages))
        // Host: its local database.
        val types = mapOf("Outgoing" to CallTypes.OUTGOING, "Incoming" to CallTypes.INCOMING, "Missed" to CallTypes.MISSED, "Rejected" to CallTypes.REJECTED)
        CallDatabase.get(app).insertAll(demo.map { d ->
            val at = today.minusDays(d.daysAgo).atTime(LocalTime.parse(d.time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            CallRecord(at, d.number, d.name, types.getValue(d.type), d.sec)
        })
        CallDatabase.get(app).insertMessages(demoMessages.map { m ->
            val at = today.minusDays(m.daysAgo).atTime(LocalTime.parse(m.time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            MessageRecord(at, m.number, m.name, if (m.sent) MessageTypes.SENT else MessageTypes.RECEIVED, m.text)
        })
        Settings(app).apply {
            val fetched = System.currentTimeMillis() - 5 * 60_000
            receiverSources = listOf(
                Source("shop", "Shop", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-ABCD/edit", 0, "sheet=Call%20Records", fetched, fetched, messagesTab = true, messagesCheckedAt = fetched),
                Source("home", "Home", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-WXYZ/edit", 1, "sheet=Call%20Records", fetched, fetched),
            )
            receiverLastFetch = fetched
            receiverSyncOnOpen = false
            countryCode = "+91"
            askedNotificationPermission = true
            format = ExportFormat.XLSX
            sheetsUrl = "https://script.google.com/macros/s/AKfycbDemo0123456789/exec"
            askedMessages = true
            onboarded = true
            phoneName = "Shop"
            scriptVersion = 3
            lastSyncAt = System.currentTimeMillis() - 30 * 60_000
            lastSyncOk = true
            lastSyncMessage = "16 new calls, 16 total · 6 new messages · saved CallRecords.xlsx · Google Sheets +16 calls, +6 messages"
        }
    }

    /** Lets background loading finish (Robolectric runs the main thread only when asked). */
    private fun await(what: String, condition: () -> Boolean) {
        repeat(200) {
            ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS)
            // Compose effects (LaunchedEffect) run on the test clock, not the main looper.
            rule.mainClock.advanceTimeBy(50)
            if (condition()) return
            Thread.sleep(25)
        }
        val shown = runCatching {
            rule.onRoot(useUnmergedTree = true).printToString().lines().filter { "Text =" in it }.joinToString(" | ") { it.trim() }
        }.getOrDefault("?")
        error("Timed out waiting for $what. Texts: $shown")
    }

    private fun receiverVm() = ReceiverViewModel(app).also { vm -> await("demo calls") { vm.calls.isNotEmpty() && vm.messages.isNotEmpty() } }

    private fun awaitText(text: String) = await(text) {
        rule.waitForIdle()
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun appVm(role: Role?): AppViewModel {
        Settings(app).role = role
        return AppViewModel(app)
    }

    @Test fun s1_rolePicker() {
        rule.setContent { AppTheme { RolePickerScreen(onChoose = {}) } }
        rule.onRoot().captureRoboImage(path("1-role-picker"))
    }

    @Test fun s2_host() {
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.READ_SMS)
        Settings(app).syncMessages = true
        val stored = CallDatabase.get(app).count()
        val fromWorker = java.util.concurrent.Executors.newSingleThreadExecutor().submit<Int> { CallDatabase.get(app).count() }
            .get(10, java.util.concurrent.TimeUnit.SECONDS)
        check(stored == 16 && fromWorker == 16) { "Demo database has $stored calls (worker thread: $fromWorker)" }
        rule.setContent { AppTheme { HostScreen(onOpenSettings = {}, onOpenGuide = {}, banner = {}) } }
        awaitText("16 calls recorded")
        rule.onRoot().captureRoboImage(path("2-host"))
    }

    @Test fun s3_receiverList() {
        val vm = receiverVm()
        rule.setContent { AppTheme { ReceiverScreen(vm, banner = {}, onOpenSettings = {}, onOpenContact = {}, onEditQuickTexts = {}) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(path("3-receiver-call-log"))
    }

    @Test fun s4_swipe() {
        val vm = receiverVm()
        rule.setContent { AppTheme { ReceiverScreen(vm, banner = {}, onOpenSettings = {}, onOpenContact = {}, onEditQuickTexts = {}) } }
        rule.waitForIdle()
        rule.onAllNodesWithText("Arjun Sharma").onFirst().performTouchInput {
            down(center)
            moveBy(Offset(width * 0.18f, 0f))
            moveBy(Offset(width * 0.18f, 0f))
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(path("4-swipe-to-call"))
    }

    @Test fun s5_actionsSheet() {
        val vm = receiverVm()
        rule.setContent { AppTheme { ReceiverScreen(vm, banner = {}, onOpenSettings = {}, onOpenContact = {}, onEditQuickTexts = {}) } }
        rule.waitForIdle()
        rule.onAllNodesWithText("Priya Nair").onFirst().performTouchInput { longClick() }
        awaitText("Quick texts")
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        captureScreenRoboImage(path("5-message-options"))
    }

    @Test fun s6_contact() {
        val vm = receiverVm()
        rule.setContent {
            AppTheme { ContactScreen(vm, PhoneNumbers.key("9876500022"), onBack = {}, onEditQuickTexts = {}) }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(path("6-contact-history"))
    }

    @Test fun s7_settings() {
        val appVm = appVm(Role.RECEIVER)
        val vm = receiverVm()
        rule.setContent {
            AppTheme {
                SettingsScreen(appVm, vm, onBack = {}, onRoleChanged = {}, onOpenPhone = {}, onAddPhone = {}, onOpenQuickTexts = {}, onOpenAbout = {}, onOpenGuide = {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(path("7-settings"))
    }

    @Test fun s8_about() {
        val appVm = appVm(Role.RECEIVER)
        rule.setContent { AppTheme { AboutScreen(appVm, onBack = {}, onOpenDocument = {}) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(path("8-about"))
    }

    @Test fun s9_whatsNew() {
        rule.setContent { AppTheme { DocumentScreen(Document.CHANGELOG, currentVersion = "1.3.0", onBack = {}) } }
        awaitText("Version")
        rule.onRoot().captureRoboImage(path("9-whats-new"))
    }

    @Test fun s0_icon() {
        rule.setContent {
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier.size(192.dp).clip(androidx.compose.foundation.shape.CircleShape),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_background), null, androidx.compose.ui.Modifier.requiredSize(288.dp))
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground), null, androidx.compose.ui.Modifier.requiredSize(288.dp))
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(path("0-icon"))
    }

    @Test fun s10_dateFilter() {
        val vm = receiverVm()
        rule.setContent { AppTheme { ReceiverScreen(vm, banner = {}, onOpenSettings = {}, onOpenContact = {}, onEditQuickTexts = {}) } }
        rule.waitForIdle()
        rule.onNodeWithText("Date").performClick()
        awaitText("Last 7 days")
        rule.onRoot().captureRoboImage(path("10-date-filter"))
    }

    @Test fun s11_phoneFilter() {
        val vm = receiverVm()
        vm.selectSource("shop")
        rule.setContent { AppTheme { ReceiverScreen(vm, banner = {}, onOpenSettings = {}, onOpenContact = {}, onEditQuickTexts = {}) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(path("11-phone-filter"))
    }

    @Test fun s12_expressive() {
        val vm = receiverVm()
        rule.setContent {
            AppTheme(style = ThemeStyle.EXPRESSIVE) {
                ReceiverScreen(vm, banner = {}, onOpenSettings = {}, onOpenContact = {}, onEditQuickTexts = {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(path("12-expressive"))
    }

    @Test fun s16_whatsAppCalls() {
        val today = LocalDate.now()
        File(app.filesDir, "receiver/home.csv").writeText(
            "Date,Time,Type,Number,Name,Duration (sec),ID,Phone,Phone ID,App\n" +
                "$today,16:58:00,Missed,+919876500022,Priya Nair,0,w1,Home,phome,WhatsApp\n" +
                "$today,16:20:00,Outgoing,+919876500100,Mom,1260,w2,Home,phome,WhatsApp video\n" +
                "$today,14:10:00,Incoming,Unknown,Suresh (Plumber),75,w3,Home,phome,WhatsApp\n",
        )
        val vm = receiverVm()
        rule.setContent { AppTheme { ReceiverScreen(vm, banner = {}, onOpenSettings = {}, onOpenContact = {}, onEditQuickTexts = {}) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(path("16-whatsapp-calls"))
        rule.onNodeWithText("WhatsApp").performScrollTo().performClick()
        rule.waitForIdle()
        check(rule.onAllNodesWithText("Arjun Sharma").fetchSemanticsNodes().isEmpty()) { "phone calls are still listed" }
        rule.onNodeWithText("Suresh (Plumber)").assertExists()
    }

    /** Not in the README: the steps after turning WhatsApp calls on. */
    @Test fun hostAsksForNotificationAccess() {
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CALL_LOG)
        Settings(app).syncWhatsAppCalls = true
        rule.setContent { AppTheme { HostScreen(onOpenSettings = {}, onOpenGuide = {}, banner = {}) } }
        rule.onNodeWithText("Allow notification access").performScrollTo().assertExists()
        rule.onRoot().captureRoboImage("build/host-whatsapp.png")
        rule.onNodeWithText("Allow notification access").performClick()
        val opened = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
        check(opened.action == android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS) { "opened $opened" }
    }

    @Test fun s13_messages() {
        val vm = receiverVm()
        vm.showMessages = true
        rule.setContent { AppTheme { ReceiverScreen(vm, banner = {}, onOpenSettings = {}, onOpenContact = {}, onEditQuickTexts = {}) } }
        awaitText("Reached the site")
        rule.onRoot().captureRoboImage(path("13-messages"))
    }

    @Test fun s14_welcome() {
        rule.setContent { AppTheme { WelcomeScreen(onStart = {}, onOpenGuide = {}) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(path("14-welcome"))
    }

    @Test fun s15_setupGuide() {
        rule.setContent { AppTheme { DocumentScreen(Document.SETUP, currentVersion = "1.6.0", onBack = {}) } }
        awaitText("Copy script")
        rule.onRoot().captureRoboImage(path("15-setup-guide"))
    }
}
