package com.catime.pinyin

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import kotlin.math.exp
import kotlin.math.ln

data class UserWordRecord(
    val pinyin: String, // apostrophe-separated canonical syllables, e.g. "xing'bu'gu'di"
    val word: String,
    val count: Int,
    val lastUsedMs: Long,
    val source: Int // 0 = auto-learned, 1 = user-imported offline dict
)

data class UserLexiconStats(
    val learnedCount: Int,
    val importedCount: Int,
    val bigramCount: Int
)

/**
 * 100% offline local SQLite user dictionary & self-learning store (zero network/storage permissions).
 * Persists user word frequency with gentle time decay, auto-learned multi-step phrases,
 * personal bigrams, demoted/reset words, and SAF-imported external dictionary packs.
 */
class UserLexiconStore private constructor(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    companion object {
        private const val DB_NAME = "catime_user_lexicon.db"
        private const val DB_VERSION = 1

        private const val TABLE_WORDS = "user_words"
        private const val TABLE_BIGRAMS = "user_bigrams"
        private const val TABLE_DEMOTED = "demoted_words"

        const val SOURCE_LEARNED = 0
        const val SOURCE_IMPORTED = 1

        @Volatile
        private var INSTANCE: UserLexiconStore? = null

        fun getInstance(context: Context): UserLexiconStore {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: UserLexiconStore(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_WORDS (
                pinyin TEXT NOT NULL,
                word TEXT NOT NULL,
                count INTEGER NOT NULL DEFAULT 1,
                last_used_ms INTEGER NOT NULL,
                source INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (pinyin, word)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_user_words_word ON $TABLE_WORDS(word)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_BIGRAMS (
                prev_word TEXT NOT NULL,
                next_word TEXT NOT NULL,
                count INTEGER NOT NULL DEFAULT 1,
                last_used_ms INTEGER NOT NULL,
                PRIMARY KEY (prev_word, next_word)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DEMOTED (
                word TEXT PRIMARY KEY
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 initial schema
    }

    fun loadAllWords(): List<UserWordRecord> {
        val list = ArrayList<UserWordRecord>(256)
        runCatching {
            val db = readableDatabase
            db.query(
                TABLE_WORDS,
                arrayOf("pinyin", "word", "count", "last_used_ms", "source"),
                null,
                null,
                null,
                null,
                "count DESC, last_used_ms DESC",
                "12000"
            ).use { c ->
                while (c.moveToNext()) {
                    list.add(
                        UserWordRecord(
                            pinyin = c.getString(0),
                            word = c.getString(1),
                            count = c.getInt(2),
                            lastUsedMs = c.getLong(3),
                            source = c.getInt(4)
                        )
                    )
                }
            }
        }
        return list
    }

    fun loadAllBigrams(): Map<String, Int> {
        val map = HashMap<String, Int>(256)
        runCatching {
            val db = readableDatabase
            val now = System.currentTimeMillis()
            db.query(
                TABLE_BIGRAMS,
                arrayOf("prev_word", "next_word", "count", "last_used_ms"),
                null,
                null,
                null,
                null,
                "count DESC, last_used_ms DESC",
                "4000"
            ).use { c ->
                while (c.moveToNext()) {
                    val prev = c.getString(0)
                    val next = c.getString(1)
                    val cnt = c.getInt(2)
                    val last = c.getLong(3)
                    map["$prev\u0000$next"] = computeBigramBonus(cnt, last, now)
                }
            }
        }
        return map
    }

    fun loadDemotedWords(): Set<String> {
        val set = HashSet<String>()
        runCatching {
            readableDatabase.query(TABLE_DEMOTED, arrayOf("word"), null, null, null, null, null).use { c ->
                while (c.moveToNext()) {
                    set.add(c.getString(0))
                }
            }
        }
        return set
    }

    fun recordWordUsage(pinyinKey: String, word: String, source: Int = SOURCE_LEARNED) {
        if (pinyinKey.isBlank() || word.isBlank()) return
        runCatching {
            val db = writableDatabase
            val now = System.currentTimeMillis()
            db.delete(TABLE_DEMOTED, "word = ?", arrayOf(word))
            db.execSQL(
                """
                INSERT INTO $TABLE_WORDS(pinyin, word, count, last_used_ms, source)
                VALUES(?, ?, 1, ?, ?)
                ON CONFLICT(pinyin, word) DO UPDATE SET
                    count = count + 1,
                    last_used_ms = excluded.last_used_ms
                """.trimIndent(),
                arrayOf(pinyinKey, word, now, source)
            )
        }
    }

    fun recordBigramUsage(prevWord: String, nextWord: String) {
        if (prevWord.isBlank() || nextWord.isBlank()) return
        runCatching {
            val db = writableDatabase
            val now = System.currentTimeMillis()
            db.execSQL(
                """
                INSERT INTO $TABLE_BIGRAMS(prev_word, next_word, count, last_used_ms)
                VALUES(?, ?, 1, ?)
                ON CONFLICT(prev_word, next_word) DO UPDATE SET
                    count = count + 1,
                    last_used_ms = excluded.last_used_ms
                """.trimIndent(),
                arrayOf(prevWord, nextWord, now)
            )
        }
    }

    fun removeOrDemoteWord(word: String) {
        if (word.isBlank()) return
        runCatching {
            val db = writableDatabase
            db.delete(TABLE_WORDS, "word = ?", arrayOf(word))
            db.delete(TABLE_BIGRAMS, "prev_word = ? OR next_word = ?", arrayOf(word, word))
            val cv = ContentValues().apply { put("word", word) }
            db.insertWithOnConflict(TABLE_DEMOTED, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun getStats(): UserLexiconStats {
        var learned = 0
        var imported = 0
        var bigrams = 0
        runCatching {
            val db = readableDatabase
            db.rawQuery("SELECT COUNT(*) FROM $TABLE_WORDS WHERE source = ?", arrayOf(SOURCE_LEARNED.toString())).use { c ->
                if (c.moveToFirst()) learned = c.getInt(0)
            }
            db.rawQuery("SELECT COUNT(*) FROM $TABLE_WORDS WHERE source = ?", arrayOf(SOURCE_IMPORTED.toString())).use { c ->
                if (c.moveToFirst()) imported = c.getInt(0)
            }
            db.rawQuery("SELECT COUNT(*) FROM $TABLE_BIGRAMS", null).use { c ->
                if (c.moveToFirst()) bigrams = c.getInt(0)
            }
        }
        return UserLexiconStats(learned, imported, bigrams)
    }

    fun clearLearnedWords() {
        runCatching {
            val db = writableDatabase
            db.delete(TABLE_WORDS, "source = ?", arrayOf(SOURCE_LEARNED.toString()))
            db.delete(TABLE_BIGRAMS, null, null)
            db.delete(TABLE_DEMOTED, null, null)
        }
    }

    fun clearImportedWords() {
        runCatching {
            writableDatabase.delete(TABLE_WORDS, "source = ?", arrayOf(SOURCE_IMPORTED.toString()))
        }
    }

    /**
     * Imports offline dictionary files via Android SAF (zero permissions):
     * Supports:
     * 1. Rime .dict.yaml:   word\tpinyin syllables[\tweight]
     * 2. CatIME/TSV:        pinyin\tword[\tweight]
     * 3. Plain space/tab pairs
     */
    fun importDictionaryStream(
        inputStream: InputStream,
        validSyllableCheck: (String) -> String?
    ): Int {
        var importedCount = 0
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            db.compileStatement(
                """
                INSERT INTO $TABLE_WORDS(pinyin, word, count, last_used_ms, source)
                VALUES(?, ?, ?, ?, ?)
                ON CONFLICT(pinyin, word) DO UPDATE SET
                    count = MAX(count, excluded.count),
                    last_used_ms = excluded.last_used_ms
                """.trimIndent()
            ).use { stmt ->
                var inYamlHeader = false
                val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
                while (importedCount < 30000) {
                    val rawLine = reader.readLine() ?: break
                    val line = rawLine.trim()
                    if (line.isEmpty() || line.startsWith("#")) continue
                    if (line == "---") {
                        inYamlHeader = true
                        continue
                    }
                    if (line == "...") {
                        inYamlHeader = false
                        continue
                    }
                    if (inYamlHeader) continue

                    val parts = line.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
                    if (parts.size < 2) continue

                    val firstIsHanzi = isPureHanzi(parts[0])
                    val secondIsHanzi = isPureHanzi(parts[1])
                    val word: String
                    val pyRaw: String
                    val weightRaw: Int

                    when {
                        firstIsHanzi && !secondIsHanzi -> {
                            // Rime format: 词\tpin yin\t[weight]
                            word = parts[0]
                            pyRaw = parts[1]
                            weightRaw = parts.getOrNull(2)?.toIntOrNull() ?: 3
                        }
                        !firstIsHanzi && secondIsHanzi -> {
                            // TSV format: pin'yin\t词\t[weight]
                            pyRaw = parts[0]
                            word = parts[1]
                            weightRaw = parts.getOrNull(2)?.toIntOrNull() ?: 3
                        }
                        else -> continue
                    }

                    if (word.length !in 1..6) continue
                    val tokens = pyRaw.lowercase()
                        .replace("'", " ")
                        .split(Regex("\\s+"))
                        .filter { it.isNotEmpty() }
                    if (tokens.size != word.length) continue
                    val normalized = tokens.mapNotNull { validSyllableCheck(it) }
                    if (normalized.size != word.length) continue

                    val pinyinKey = normalized.joinToString("'")
                    val countVal = when {
                        weightRaw > 10000 -> 20
                        weightRaw > 1000 -> 12
                        weightRaw > 100 -> 6
                        else -> 3
                    }
                    stmt.clearBindings()
                    stmt.bindString(1, pinyinKey)
                    stmt.bindString(2, word)
                    stmt.bindLong(3, countVal.toLong())
                    stmt.bindLong(4, now)
                    stmt.bindLong(5, SOURCE_IMPORTED.toLong())
                    stmt.executeInsert()
                    importedCount++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return importedCount
    }

    fun exportUserWords(outputStream: OutputStream): Int {
        var count = 0
        val words = loadAllWords()
        BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8)).use { writer ->
            writer.write("# CatIME Personal Offline Dictionary Backup\n")
            writer.write("# Format: word\\tpinyin\\tcount\n")
            for (rec in words) {
                writer.write("${rec.word}\t${rec.pinyin.replace("'", " ")}\t${rec.count}\n")
                count++
            }
        }
        return count
    }

    fun computeWordBoost(count: Int, lastUsedMs: Long, nowMs: Long = System.currentTimeMillis()): Int {
        val ageDays = ((nowMs - lastUsedMs).coerceAtLeast(0L) / 86_400_000.0)
        // Gentle half-life (~45 days) so frequently used words stay strong while old one-offs fade
        val decay = exp(-ageDays / 65.0)
        val freqTerm = ln(1.0 + count.coerceAtLeast(1).toDouble()) * 115.0
        val recencyBonus = if (ageDays < 1.0) 85.0 else if (ageDays < 7.0) 40.0 else 0.0
        return ((freqTerm + recencyBonus) * decay).toInt().coerceIn(30, 520)
    }

    private fun computeBigramBonus(count: Int, lastUsedMs: Long, nowMs: Long): Int {
        val ageDays = ((nowMs - lastUsedMs).coerceAtLeast(0L) / 86_400_000.0)
        val decay = exp(-ageDays / 60.0)
        val raw = (120.0 + ln(1.0 + count.toDouble()) * 90.0) * decay
        return raw.toInt().coerceIn(40, 380)
    }

    private fun isPureHanzi(s: String): Boolean {
        if (s.isEmpty()) return false
        for (ch in s) {
            if (ch.code !in 0x4E00..0x9FFF) return false
        }
        return true
    }
}
