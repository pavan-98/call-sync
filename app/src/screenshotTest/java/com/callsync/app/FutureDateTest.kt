package com.callsync.app

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CallLog
import androidx.test.core.app.ApplicationProvider
import com.callsync.app.data.CallDatabase
import com.callsync.app.data.CallRecord
import com.callsync.app.data.MessageRecord
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.sync.SyncManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Host: a call or message dated in the future (the phone's clock was wrong once) must not stop new ones
 * from being read. Runs with: ./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*FutureDateTest*'
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FutureDateTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val now = System.currentTimeMillis()
    private val hour = 3_600_000L
    private val day = 24 * hour

    /** Android's own call log or SMS list, filtered by "date >= ?" as the app asks. */
    class FakeLog : ContentProvider() {
        val dates = mutableListOf<Long>()
        val asked = mutableListOf<Long>()

        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor {
            val since = args!!.first().toLong()
            asked += since
            return MatrixCursor(projection!!).apply {
                dates.filter { it >= since }.sorted().forEach { d ->
                    addRow(projection.map { c -> if (c == "date") d else if (c == "type") 1 else if (c == "duration") 5 else "5551234" })
                }
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private lateinit var callLog: FakeLog
    private lateinit var sms: FakeLog

    @Before
    fun setUp() {
        CallDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_SMS)
        callLog = Robolectric.buildContentProvider(FakeLog::class.java).create(CallLog.AUTHORITY).get()
        sms = Robolectric.buildContentProvider(FakeLog::class.java).create("sms").get()
        Settings(app).apply { role = Role.HOST; syncMessages = true }
    }

    @Test
    fun newCallsAndMessagesAreReadDespiteAFutureOne() {
        val db = CallDatabase.get(app)
        callLog.dates += listOf(now - 10 * day, now + 365 * day)
        sms.dates += listOf(now - 10 * day, now + 365 * day)
        assertTrue(SyncManager(app).sync("test").ok)
        assertEquals(2, db.count())
        assertEquals(2, db.messageCount())

        callLog.dates += now - hour
        sms.dates += now - hour
        assertTrue(SyncManager(app).sync("test").ok)
        assertEquals("the new call", 3, db.count())
        assertEquals("the new message", 3, db.messageCount())
        assertEquals(now - hour, db.latestDate(System.currentTimeMillis()))
        assertEquals(1, db.callsAfter(System.currentTimeMillis()))
    }

    /** Calls skipped by 1.6.1 because of a future one, whose date has passed by now, come back once. */
    @Test
    fun skippedCallsComeBackAfterUpdatingAndOnlyThenIsEverythingRead() {
        val db = CallDatabase.get(app)
        // What 1.6.1 left: it read up to 20 days ago, then nothing until the wrongly dated call's day.
        db.insertAll(listOf(CallRecord(now - 20 * day, "5551234", "", 1, 5), CallRecord(now - day, "5551234", "", 1, 5)))
        db.insertMessages(listOf(MessageRecord(now - day, "5551234", "", 1, "5551234")))
        callLog.dates += listOf(now - 20 * day, now - 9 * day, now - 8 * day, now - day)
        sms.dates += listOf(now - 9 * day, now - day)

        assertTrue(SyncManager(app).sync("test").ok)
        assertEquals(4, db.count())
        assertEquals(2, db.messageCount())

        SyncManager(app).sync("test")
        assertEquals("then only the last days again", listOf(0L, now - 3 * day), callLog.asked)
        assertEquals(listOf(0L, now - 3 * day), sms.asked)
        assertEquals(4, db.count())
    }
}
