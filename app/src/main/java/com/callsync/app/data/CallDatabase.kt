package com.callsync.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local copy of every call ever seen. Android only keeps the most recent few hundred calls in
 * its own log, so this database is what lets the exported file hold the complete history.
 */
class CallDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context, "calls.db", null, 1) {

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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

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

    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM calls", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }

    fun latestDate(): Long = readableDatabase.rawQuery("SELECT MAX(date) FROM calls", null).use {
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
