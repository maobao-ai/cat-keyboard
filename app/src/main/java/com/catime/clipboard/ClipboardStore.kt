package com.catime.clipboard

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.catime.ime.AppStrings

data class ClipboardItem(
    val id: Long,
    val content: String,
    val pinned: Boolean,
    val createdMs: Long
)

data class QuickPhraseItem(
    val id: Long,
    val content: String,
    val sortOrder: Int,
    val createdMs: Long
)

/**
 * 100% Offline Local SQLite Clipboard History & Quick Phrases Store.
 * Zero network permissions, zero storage permissions, max 1000 clipboard entries with pin protection.
 */
class ClipboardStore private constructor(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {

    private val appContext = context.applicationContext

    init {
        setWriteAheadLoggingEnabled(true)
    }

    companion object {
        private const val DB_NAME = "catime_clipboard.db"
        private const val DB_VERSION = 1

        private const val TABLE_CLIP = "clipboard_items"
        private const val TABLE_PHRASES = "quick_phrases"

        const val MAX_CLIPBOARD_ITEMS = 1000
        private const val MAX_ITEM_LENGTH = 8000

        @Volatile
        private var INSTANCE: ClipboardStore? = null

        fun getInstance(context: Context): ClipboardStore {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ClipboardStore(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_CLIP (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                content TEXT NOT NULL,
                pinned INTEGER NOT NULL DEFAULT 0,
                created_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_clip_order ON $TABLE_CLIP(pinned DESC, created_ms DESC)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PHRASES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                content TEXT NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                created_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )

        // Seed starter quick phrases cleanly
        val now = System.currentTimeMillis()
        val starters = AppStrings.current(appContext).quickPhrases
        starters.forEachIndexed { idx, phrase ->
            val cv = ContentValues().apply {
                put("content", phrase)
                put("sort_order", starters.size - idx)
                put("created_ms", now - idx)
            }
            db.insert(TABLE_PHRASES, null, cv)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 initial schema
    }

    fun addClip(rawText: String): Boolean {
        val text = rawText.trim()
        if (text.isEmpty()) return false
        val clipped = if (text.length > MAX_ITEM_LENGTH) text.substring(0, MAX_ITEM_LENGTH) else text
        val now = System.currentTimeMillis()
        return runCatching {
            val db = writableDatabase
            db.beginTransaction()
            try {
                // Deduplicate: if exact content exists, refresh timestamp and keep its pin state
                var existingId = -1L
                db.query(
                    TABLE_CLIP,
                    arrayOf("id"),
                    "content = ?",
                    arrayOf(clipped),
                    null,
                    null,
                    null,
                    "1"
                ).use { c ->
                    if (c.moveToFirst()) existingId = c.getLong(0)
                }

                if (existingId >= 0L) {
                    val cv = ContentValues().apply { put("created_ms", now) }
                    db.update(TABLE_CLIP, cv, "id = ?", arrayOf(existingId.toString()))
                } else {
                    val cv = ContentValues().apply {
                        put("content", clipped)
                        put("pinned", 0)
                        put("created_ms", now)
                    }
                    db.insert(TABLE_CLIP, null, cv)
                }

                // Prune oldest unpinned items if total exceeds MAX_CLIPBOARD_ITEMS
                db.execSQL(
                    """
                    DELETE FROM $TABLE_CLIP
                    WHERE pinned = 0 AND id NOT IN (
                        SELECT id FROM $TABLE_CLIP
                        ORDER BY pinned DESC, created_ms DESC
                        LIMIT $MAX_CLIPBOARD_ITEMS
                    )
                    """.trimIndent()
                )
                db.setTransactionSuccessful()
                true
            } finally {
                db.endTransaction()
            }
        }.getOrDefault(false)
    }

    fun getClipItems(limit: Int = 200): List<ClipboardItem> {
        val list = ArrayList<ClipboardItem>(32)
        runCatching {
            readableDatabase.query(
                TABLE_CLIP,
                arrayOf("id", "content", "pinned", "created_ms"),
                null,
                null,
                null,
                null,
                "pinned DESC, created_ms DESC",
                limit.toString()
            ).use { c ->
                while (c.moveToNext()) {
                    list.add(
                        ClipboardItem(
                            id = c.getLong(0),
                            content = c.getString(1),
                            pinned = c.getInt(2) != 0,
                            createdMs = c.getLong(3)
                        )
                    )
                }
            }
        }
        return list
    }

    fun getClipCount(): Int {
        return runCatching {
            readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_CLIP", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }.getOrDefault(0)
    }

    fun togglePin(id: Long, currentlyPinned: Boolean) {
        runCatching {
            val cv = ContentValues().apply {
                put("pinned", if (currentlyPinned) 0 else 1)
                if (!currentlyPinned) put("created_ms", System.currentTimeMillis())
            }
            writableDatabase.update(TABLE_CLIP, cv, "id = ?", arrayOf(id.toString()))
        }
    }

    fun deleteClip(id: Long) {
        runCatching {
            writableDatabase.delete(TABLE_CLIP, "id = ?", arrayOf(id.toString()))
        }
    }

    fun deleteClips(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        runCatching {
            val db = writableDatabase
            db.beginTransaction()
            try {
                for (id in ids) {
                    db.delete(TABLE_CLIP, "id = ?", arrayOf(id.toString()))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun clearUnpinnedClips() {
        runCatching {
            writableDatabase.delete(TABLE_CLIP, "pinned = 0", null)
        }
    }

    // ==================== Quick Phrases (常用语) ====================

    fun getQuickPhrases(): List<QuickPhraseItem> {
        val list = ArrayList<QuickPhraseItem>(16)
        runCatching {
            readableDatabase.query(
                TABLE_PHRASES,
                arrayOf("id", "content", "sort_order", "created_ms"),
                null,
                null,
                null,
                null,
                "sort_order DESC, created_ms DESC"
            ).use { c ->
                while (c.moveToNext()) {
                    list.add(
                        QuickPhraseItem(
                            id = c.getLong(0),
                            content = c.getString(1),
                            sortOrder = c.getInt(2),
                            createdMs = c.getLong(3)
                        )
                    )
                }
            }
        }
        return list
    }

    fun addQuickPhrase(rawText: String): Boolean {
        val text = rawText.trim()
        if (text.isEmpty()) return false
        val clipped = if (text.length > MAX_ITEM_LENGTH) text.substring(0, MAX_ITEM_LENGTH) else text
        val now = System.currentTimeMillis()
        return runCatching {
            val db = writableDatabase
            // Avoid exact duplicate quick phrase
            val exists = db.query(TABLE_PHRASES, arrayOf("id"), "content = ?", arrayOf(clipped), null, null, null, "1").use { c ->
                c.moveToFirst()
            }
            if (exists) return true
            var maxOrder = 0
            db.rawQuery("SELECT MAX(sort_order) FROM $TABLE_PHRASES", null).use { c ->
                if (c.moveToFirst()) maxOrder = c.getInt(0)
            }
            val cv = ContentValues().apply {
                put("content", clipped)
                put("sort_order", maxOrder + 1)
                put("created_ms", now)
            }
            db.insert(TABLE_PHRASES, null, cv) > 0
        }.getOrDefault(false)
    }

    fun movePhraseToTop(id: Long) {
        runCatching {
            val db = writableDatabase
            var maxOrder = 0
            db.rawQuery("SELECT MAX(sort_order) FROM $TABLE_PHRASES", null).use { c ->
                if (c.moveToFirst()) maxOrder = c.getInt(0)
            }
            val cv = ContentValues().apply {
                put("sort_order", maxOrder + 1)
                put("created_ms", System.currentTimeMillis())
            }
            db.update(TABLE_PHRASES, cv, "id = ?", arrayOf(id.toString()))
        }
    }

    fun deleteQuickPhrase(id: Long) {
        runCatching {
            writableDatabase.delete(TABLE_PHRASES, "id = ?", arrayOf(id.toString()))
        }
    }

    fun deleteQuickPhrases(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        runCatching {
            val db = writableDatabase
            db.beginTransaction()
            try {
                for (id in ids) {
                    db.delete(TABLE_PHRASES, "id = ?", arrayOf(id.toString()))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}
