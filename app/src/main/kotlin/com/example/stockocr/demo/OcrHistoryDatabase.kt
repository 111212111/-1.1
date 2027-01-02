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
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow(TABLE, null, contentValues(record))
            trimToLimit(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Imports the legacy SharedPreferences history exactly once.
     *
     * The imported rows and migration marker share one SQLite transaction. If
     * any row fails, neither the rows nor the marker are committed, so the
     * caller can safely retain the legacy preference and retry next time.
     */
    fun migrateLegacy(records: JSONArray) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS $META_TABLE " +
                    "(key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)"
            )
            val alreadyMigrated = db.query(
                META_TABLE, arrayOf("value"), "key = ?",
                arrayOf(LEGACY_MIGRATION_KEY), null, null, null
            ).use { cursor -> cursor.moveToFirst() && cursor.getString(0) == "done" }

            if (!alreadyMigrated) {
                for (index in records.length() - 1 downTo 0) {
                    val record = records.optJSONObject(index)
                        ?: error("旧版历史记录第 ${index + 1} 条格式无效，已停止迁移")
                    db.insertOrThrow(TABLE, null, contentValues(record))
                }
                trimToLimit(db)
                val marker = android.content.ContentValues().apply {
                    put("key", LEGACY_MIGRATION_KEY)
                    put("value", "done")
                }
                db.insertOrThrow(META_TABLE, null, marker)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun contentValues(record: JSONObject) =
        android.content.ContentValues().apply {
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

    private fun trimToLimit(db: SQLiteDatabase) {
        db.execSQL(
            "DELETE FROM $TABLE WHERE id NOT IN " +
                "(SELECT id FROM $TABLE ORDER BY time DESC, id DESC LIMIT $MAX_RECORDS)"
        )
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
        private const val META_TABLE = "ocr_history_meta"
        private const val LEGACY_MIGRATION_KEY = "shared_preferences_v1"
        private const val MAX_RECORDS = 100
    }
}
