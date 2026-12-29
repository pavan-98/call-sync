package com.callsync.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local copy of every call (and, when turned on, every text message) ever seen. Android only keeps
 * the most recent few hundred calls in its own log, so this database is what lets the exported
 * file hold the complete history.
 */
class CallDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context, "calls.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE calls (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                date INTEGER NOT NULL,
                number TEXT NOT NULL,
                name TEXT NOT NULL DEFAULT '',
                type INTEGER NOT NULL,
                duration INTEGER NOT NULL,
                uploaded INTEGER NOT NULL DEFAULT 0,
                UNIQUE(date, number)
            )
            """.trimIndent()
        )
        createMessages(db)
    }

    /** Version 2 (1.6.0) added text messages; the calls are kept as they are. */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createMessages(db)
    }

    private fun createMessages(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                mkey TEXT NOT NULL UNIQUE,
                date INTEGER NOT NULL,
                number TEXT NOT NULL,
                name TEXT NOT NULL DEFAULT '',
                type INTEGER NOT NULL,
                body TEXT NOT NULL,
                uploaded INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    /** Inserts calls not seen before; returns how many were new. Fills in names that became known later. */
    fun insertAll(records: List<CallRecord>): Int {
        var added = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (r in records) {
                val values = ContentValues().apply {
                    put("date", r.date)
                    put("number", r.number)
                    put("name", r.name)
                    put("type", r.type)
                    put("duration", r.durationSec)
                }
                if (db.insertWithOnConflict("calls", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L) {
                    added++
                } else if (r.name.isNotEmpty()) {
                    db.execSQL(
                        "UPDATE calls SET name = ? WHERE date = ? AND number = ? AND name = ''",
                        arrayOf<Any>(r.name, r.date, r.number),
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return added
    }

    /** All calls, newest first. */
    fun all(): List<CallRecord> = query(null, null, "date DESC", null).map { it.second }

    /** Calls not yet sent to Google Sheets, oldest first. */
    fun pendingUpload(limit: Int): List<Pair<Long, CallRecord>> = query("uploaded = 0", null, "date ASC", limit)

    fun markUploaded(ids: List<Long>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.chunked(500).forEach { chunk ->
                db.execSQL("UPDATE calls SET uploaded = 1 WHERE id IN (${chunk.joinToString(",")})")
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Marks every call as not uploaded, e.g. after the Google Sheets link changes. */
    fun resetUploaded() {
        writableDatabase.execSQL("UPDATE calls SET uploaded = 0")
    }

    /** Marks every call and message as not uploaded (a new Google Sheets link). */
    fun resetAllUploaded() {
        resetUploaded()
        writableDatabase.execSQL("UPDATE messages SET uploaded = 0")
    }

    // ---- Text messages ----

    /**
     * Inserts messages not seen before; returns how many were new. Names come from [nameFor] (the
     * calls with the same number), and fill in names of stored messages that had none.
     */
    fun insertMessages(records: List<MessageRecord>, nameFor: (String) -> String = { "" }): Int {
        var added = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (r in records) {
                val name = r.name.ifEmpty { nameFor(r.number) }
                val values = ContentValues().apply {
                    put("mkey", r.key)
                    put("date", r.date)
                    put("number", r.number)
                    put("name", name)
                    put("type", r.type)
                    put("body", r.body)
                }
                if (db.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L) {
                    added++
                } else if (name.isNotEmpty()) {
                    db.execSQL("UPDATE messages SET name = ? WHERE mkey = ? AND name = ''", arrayOf<Any>(name, r.key))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return added
    }

    /** All messages, newest first. */
    fun allMessages(): List<MessageRecord> = queryMessages(null, "date DESC", null).map { it.second }

    /** Messages not yet sent to Google Sheets, oldest first. */
    fun pendingMessages(limit: Int): List<Pair<Long, MessageRecord>> = queryMessages("uploaded = 0", "date ASC", limit)

    fun markMessagesUploaded(ids: List<Long>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.chunked(500).forEach { chunk ->
                db.execSQL("UPDATE messages SET uploaded = 1 WHERE id IN (${chunk.joinToString(",")})")
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun messageCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM messages", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }

    /** The newest message up to [notAfter]; 0 if there is none. See [latestDate]. */
    fun latestMessageDate(notAfter: Long): Long = latest("messages", notAfter)

    /** Messages dated after [time]. */
    fun messagesAfter(time: Long): Int = count("SELECT COUNT(*) FROM messages WHERE date > $time")

    /** Contact names from the calls, by [PhoneNumbers.key]; the newest call with a name wins. */
    fun callNames(): Map<String, String> {
        val names = HashMap<String, String>()
        readableDatabase.rawQuery("SELECT number, name FROM calls WHERE name != '' ORDER BY date ASC", null).use { c ->
            while (c.moveToNext()) names[com.callsync.app.contact.PhoneNumbers.key(c.getString(0))] = c.getString(1)
        }
        return names
    }

    private fun queryMessages(where: String?, order: String, limit: Int?): List<Pair<Long, MessageRecord>> =
        readableDatabase.query(
            "messages", arrayOf("id", "date", "number", "name", "type", "body"),
            where, null, null, null, order, limit?.toString(),
        ).use { c ->
            val list = ArrayList<Pair<Long, MessageRecord>>(c.count)
            while (c.moveToNext()) {
                list += c.getLong(0) to MessageRecord(
                    date = c.getLong(1),
                    number = c.getString(2),
                    name = c.getString(3),
                    type = c.getInt(4),
                    body = c.getString(5),
                )
            }
            list
        }

    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM calls", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }

    /** Calls not yet sent to Google Sheets. */
    fun pendingCount(): Int = count("SELECT COUNT(*) FROM calls WHERE uploaded = 0")

    /** Messages not yet sent to Google Sheets. */
    fun pendingMessageCount(): Int = count("SELECT COUNT(*) FROM messages WHERE uploaded = 0")

    private fun count(sql: String): Int = readableDatabase.rawQuery(sql, null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /**
     * The newest call up to [notAfter]; 0 if there is none. Pass the current time: a call made while the
     * phone's clock was wrong can be dated in the future, and must not count as the newest call read.
     */
    fun latestDate(notAfter: Long): Long = latest("calls", notAfter)

    /** Calls dated after [time]. */
    fun callsAfter(time: Long): Int = count("SELECT COUNT(*) FROM calls WHERE date > $time")

    private fun latest(table: String, notAfter: Long): Long =
        readableDatabase.rawQuery("SELECT MAX(date) FROM $table WHERE date <= $notAfter", null).use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L
        }

    private fun query(where: String?, args: Array<String>?, order: String, limit: Int?): List<Pair<Long, CallRecord>> =
        readableDatabase.query(
            "calls", arrayOf("id", "date", "number", "name", "type", "duration"),
            where, args, null, null, order, limit?.toString(),
        ).use { c ->
            val list = ArrayList<Pair<Long, CallRecord>>(c.count)
            while (c.moveToNext()) {
                list += c.getLong(0) to CallRecord(
                    date = c.getLong(1),
                    number = c.getString(2),
                    name = c.getString(3),
                    type = c.getInt(4),
                    durationSec = c.getLong(5),
                )
            }
            list
        }

    companion object {
        @Volatile private var instance: CallDatabase? = null

        fun get(context: Context): CallDatabase =
            instance ?: synchronized(this) {
                instance ?: CallDatabase(context.applicationContext).also { instance = it }
            }
    }
}
