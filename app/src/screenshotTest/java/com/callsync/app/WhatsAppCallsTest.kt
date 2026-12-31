package com.callsync.app

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import android.os.Process
import android.provider.CallLog
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.callsync.app.appcalls.CallState
import com.callsync.app.appcalls.WhatsAppCallListener
import com.callsync.app.data.CallDatabase
import com.callsync.app.data.CallRecord
import com.callsync.app.data.CallTypes
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.diag.AppLog
import com.callsync.app.sync.SyncManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Host: WhatsApp calls from real Android notifications to the database and the file, on a simulated phone.
 * Runs with: ./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*WhatsAppCallsTest*'
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WhatsAppCallsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val settings = Settings(app)
    private val now = System.currentTimeMillis()
    private val day = 86_400_000L

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
        CallDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        AppLog::class.java.getDeclaredField("file").apply { isAccessible = true }.set(null, null)
        AppLog.start(app)
        app.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("c", "Calls", NotificationManager.IMPORTANCE_HIGH))
        settings.role = Role.HOST
        settings.syncWhatsAppCalls = true
    }

    private val intent = PendingIntent.getActivity(app, 0, Intent("x"), PendingIntent.FLAG_IMMUTABLE)

    private fun ringing(who: String) = Notification.Builder(app, "c").setSmallIcon(android.R.drawable.ic_menu_call)
        .setContentTitle(who).setContentText("Incoming voice call").setCategory(Notification.CATEGORY_CALL).setOngoing(true)
        .setFullScreenIntent(intent, true)
        .setStyle(Notification.CallStyle.forIncomingCall(Person.Builder().setName(who).build(), intent, intent)).build()

    private fun running(who: String) = Notification.Builder(app, "c").setSmallIcon(android.R.drawable.ic_menu_call)
        .setContentTitle(who).setContentText("Ongoing voice call").setCategory(Notification.CATEGORY_CALL).setOngoing(true)
        .setUsesChronometer(true).setWhen(System.currentTimeMillis())
        .setStyle(Notification.CallStyle.forOngoingCall(Person.Builder().setName(who).build(), intent)).build()

    private fun sbn(n: Notification, id: Int = 23, pkg: String = "com.whatsapp") =
        StatusBarNotification(pkg, pkg, id, null, 10_000, 0, 0, n, Process.myUserHandle(), System.currentTimeMillis())

    private fun looperOf(listener: WhatsAppCallListener) = WhatsAppCallListener::class.java.getDeclaredField("thread")
        .apply { isAccessible = true }.get(listener).let { (it as android.os.HandlerThread).looper }

    /** Lets the listener's thread work, then its waiting time pass. */
    private fun settle(listener: WhatsAppCallListener) {
        val looper = shadowOf(looperOf(listener))
        looper.idle()
        Thread.sleep(3_200)
        looper.idleFor(Duration.ofSeconds(5))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun androidsCallNotificationsAreUnderstood() {
        val ring = WhatsAppCallListener.noteOf(sbn(ringing("Ravi")))!!
        assertEquals(CallState.RINGING, CallState.of(ring))
        assertEquals("Ravi", ring.person)
        assertEquals(1, ring.callType)
        val run = WhatsAppCallListener.noteOf(sbn(running("Ravi")))!!
        assertEquals(CallState.ACTIVE, CallState.of(run))
        assertTrue(run.timer)
        assertEquals("WhatsApp Business", WhatsAppCallListener.noteOf(sbn(ringing("Ravi"), pkg = "com.whatsapp.w4b"))!!.app)
        assertEquals("other apps are ignored", null, WhatsAppCallListener.noteOf(sbn(ringing("Ravi"), pkg = "org.telegram.messenger")))
    }

    @Test
    fun callIsStoredWithTheNumberOfThatContactAndNotLoggedByName() {
        val db = CallDatabase.get(app)
        db.insertAll(listOf(CallRecord(now - day, "+919876543210", "Ravi", CallTypes.OUTGOING, 5)))
        val listener = Robolectric.buildService(WhatsAppCallListener::class.java).create().get()
        listener.onNotificationPosted(sbn(ringing("Ravi")))
        listener.onNotificationPosted(sbn(ringing("Asha"), pkg = "org.telegram.messenger", id = 9))
        listener.onNotificationPosted(sbn(running("Ravi")))
        listener.onNotificationRemoved(sbn(running("Ravi")))
        settle(listener)
        val call = db.all().first()
        assertEquals(2, db.count())
        assertEquals(listOf("+919876543210", "Ravi", CallTypes.INCOMING, "WhatsApp"), listOf(call.number, call.name, call.type, call.app))
        assertTrue(AppLog.read().contains("WhatsApp call recorded: incoming"))
        assertFalse(AppLog.read(), AppLog.read().contains("Ravi"))
    }

    @Test
    fun nothingIsRecordedWhenTurnedOff() {
        settings.syncWhatsAppCalls = false
        val listener = Robolectric.buildService(WhatsAppCallListener::class.java).create().get()
        listener.onNotificationPosted(sbn(ringing("Ravi")))
        listener.onNotificationRemoved(sbn(ringing("Ravi")))
        settle(listener)
        assertEquals(0, CallDatabase.get(app).count())
    }

    /** A WhatsApp call newer than the last phone call read must not make the sync skip phone calls. */
    @Test
    fun syncStillReadsPhoneCallsAndWritesTheFileAgain() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALL_LOG)
        val log = Robolectric.buildContentProvider(FutureDateTest.FakeLog::class.java).create(CallLog.AUTHORITY).get()
        log.dates += now - 10 * day
        assertTrue(SyncManager(app).sync("test").ok)
        val db = CallDatabase.get(app)
        val before = SyncManager.localFile(app)!!.readBytes().size

        db.insertAll(listOf(CallRecord(now, "Unknown", "Ravi", CallTypes.MISSED, 0, "WhatsApp")))
        val result = SyncManager(app).sync("test")
        assertTrue(result.message, result.message.startsWith("1 new call, 2 total"))
        assertTrue(SyncManager.localFile(app)!!.readBytes().size > before)
        assertTrue(SyncManager(app).sync("test").message.startsWith("0 new calls"))

        log.dates += now - 5 * day
        SyncManager(app).sync("test")
        assertEquals(3, db.count())
        assertFalse("the name of a caller without a number isn't given to others", "Ravi" in db.callNames().values)
        assertEquals(listOf(""), db.pendingUpload(9, appCalls = false).map { it.second.app }.distinct())
        assertEquals(1, db.pendingAppCallCount())
    }

    /** An older script would store a WhatsApp call as a phone call: it waits until the script is updated. */
    @Test
    fun whatsAppCallsWaitForTheNewScript() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALL_LOG)
        Robolectric.buildContentProvider(FutureDateTest.FakeLog::class.java).create(CallLog.AUTHORITY).get().dates += now - day
        val version = java.util.concurrent.atomic.AtomicInteger(2)
        val uploaded = java.util.concurrent.CopyOnWriteArrayList<String>()
        val server = java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))
        kotlin.concurrent.thread(isDaemon = true) {
            while (true) {
                val socket = try { server.accept() } catch (e: java.io.IOException) { break }
                socket.use {
                    val input = it.getInputStream()
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                    val length = Regex("(?i)content-length: (\\d+)").find(head)!!.groupValues[1].toInt()
                    val rows = org.json.JSONObject(String(input.readNBytes(length), Charsets.UTF_8)).getJSONArray("rows")
                    for (i in 0 until rows.length()) uploaded += rows.getJSONObject(i).getString("App")
                    val reply = "{\"ok\":true,\"added\":${rows.length()},\"version\":$version}"
                    it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${reply.length}\r\nConnection: close\r\n\r\n$reply".toByteArray())
                }
            }
        }
        try {
            settings.sheetsUrl = "http://127.0.0.1:${server.localPort}/exec"
            val db = CallDatabase.get(app)
            db.insertAll(listOf(CallRecord(now, "+919876543210", "Ravi", CallTypes.MISSED, 0, "WhatsApp")))
            val old = SyncManager(app).sync("test")
            assertTrue(old.message, "1 WhatsApp call waiting: update the Google Sheets script" in old.message)
            assertEquals(listOf(""), uploaded)
            assertEquals(1, db.pendingAppCallCount())

            version.set(3)
            val new = SyncManager(app).sync("test")
            assertFalse(new.message, "waiting" in new.message)
            assertEquals(listOf("", "WhatsApp"), uploaded)
            assertEquals(0, db.pendingCount())
        } finally {
            server.close()
        }
    }

    @Test
    fun databaseOfTheVersionBeforeIsKept() {
        val file = app.getDatabasePath("calls.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL(
                "CREATE TABLE calls (id INTEGER PRIMARY KEY AUTOINCREMENT, date INTEGER NOT NULL, number TEXT NOT NULL, name TEXT NOT NULL DEFAULT '', " +
                    "type INTEGER NOT NULL, duration INTEGER NOT NULL, uploaded INTEGER NOT NULL DEFAULT 0, UNIQUE(date, number))",
            )
            old.execSQL(
                "CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, mkey TEXT NOT NULL UNIQUE, date INTEGER NOT NULL, number TEXT NOT NULL, " +
                    "name TEXT NOT NULL DEFAULT '', type INTEGER NOT NULL, body TEXT NOT NULL, uploaded INTEGER NOT NULL DEFAULT 0)",
            )
            old.execSQL("INSERT INTO calls (date, number, name, type, duration, uploaded) VALUES (1000, '123', 'Ravi', 1, 5, 1)")
            old.version = 2
        }
        val db = CallDatabase.get(app)
        assertEquals(listOf(CallRecord(1000, "123", "Ravi", 1, 5)), db.all())
        assertEquals(0, db.pendingCount())
        db.insertAll(listOf(CallRecord(2000, "123", "Ravi", 1, 5, "WhatsApp")))
        assertEquals(1, db.appCallCount())
    }

    @Test
    fun missedNotificationAfterARecordedMissedCallIsTheSameCall() {
        val db = CallDatabase.get(app)
        val missed = com.callsync.app.appcalls.AppCall("WhatsApp", false, now, CallTypes.MISSED, 0, "Ravi")
        WhatsAppCallListener.store(app, missed)
        WhatsAppCallListener.store(app, missed.copy(start = now + 40_000), onlyIfNew = true)
        assertEquals(1, db.count())
        WhatsAppCallListener.store(app, missed.copy(start = now + 600_000), onlyIfNew = true)
        assertEquals(2, db.count())
    }

    @Test
    fun androidCanOfferTheListener() {
        val info = app.packageManager.getServiceInfo(WhatsAppCallListener.component(app), PackageManager.GET_META_DATA)
        assertEquals("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE", info.permission)
    }
}
