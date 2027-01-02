package com.example.stockocr.demo

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stores complete local OCR batches without placing large JSON/TSV payloads
 * in SharedPreferences. Only the most recent 100 batches are retained.
 */
internal class OcrHistoryDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                time INTEGER NOT NULL,
                imageCount INTEGER NOT NULL,
                modelProfile TEXT NOT NULL,
                json TEXT NOT NULL,
                tsv TEXT NOT NULL,
                stockSummary TEXT NOT NULL,
                sourceSummary TEXT NOT NULL,
                warningCount INTEGER NOT NULL,
                averageConfidence REAL NOT NULL,
                elapsedMs INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_ocr_history_time ON $TABLE(time DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Versioned migrations are added here when the persisted record schema changes.
    }

    fun save(record: JSONObject) {
        val values = android.content.ContentValues().apply {
            put("time", record.optLong("time"))
            put("imageCount", record.optInt("imageCount"))
            put("modelProfile", record.optString("modelProfile"))
            put("json", record.optString("json"))
            put("tsv", record.optString("tsv"))
            put("stockSummary", record.optString("stockSummary"))
            put("sourceSummary", record.optString("sourceSummary"))
            put("warningCount", record.optInt("warningCount"))
            put("averageConfidence", record.optDouble("averageConfidence"))
            put("elapsedMs", record.optLong("elapsedMs"))
        }
        writableDatabase.beginTransaction()
        try {
            writableDatabase.insertOrThrow(TABLE, null, values)
            writableDatabase.execSQL(
                "DELETE FROM $TABLE WHERE id NOT IN " +
                    "(SELECT id FROM $TABLE ORDER BY time DESC, id DESC LIMIT $MAX_RECORDS)"
            )
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun readAll(): JSONArray {
        val records = JSONArray()
        readableDatabase.query(
            TABLE,
            arrayOf(
                "time", "imageCount", "modelProfile", "json", "tsv",
                "stockSummary", "sourceSummary", "warningCount",
                "averageConfidence", "elapsedMs"
            ),
            null, null, null, null, "time DESC, id DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                records.put(JSONObject()
                    .put("time", cursor.getLong(0))
                    .put("imageCount", cursor.getInt(1))
                    .put("modelProfile", cursor.getString(2))
                    .put("json", cursor.getString(3))
                    .put("tsv", cursor.getString(4))
                    .put("stockSummary", cursor.getString(5))
                    .put("sourceSummary", cursor.getString(6))
                    .put("warningCount", cursor.getInt(7))
                    .put("averageConfidence", cursor.getDouble(8))
                    .put("elapsedMs", cursor.getLong(9)))
            }
        }
        return records
    }

    fun clear() {
        writableDatabase.delete(TABLE, null, null)
    }

    companion object {
        private const val DATABASE_NAME = "stock_ocr_history.db"
        private const val DATABASE_VERSION = 1
        private const val TABLE = "ocr_history"
        private const val MAX_RECORDS = 100
    }
}
