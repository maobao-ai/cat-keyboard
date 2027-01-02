package com.catime.zhuyin

import android.content.Context
import android.graphics.Paint
import com.catime.pinyin.Candidate
import com.catime.pinyin.UserLexiconStore
import java.util.concurrent.Executors

/**
 * Zhuyin input for the keyboard: [ZhuyinDecoder] plus the bundled lexicon and the local user lexicon.
 * Loaded on first use, so Pinyin and English users pay nothing for it.
 */
class ZhuyinEngine(context: Context) {

    private val appContext = context.applicationContext
    private val userStore = UserLexiconStore.getInstance(appContext)
    private val worker = Executors.newSingleThreadExecutor()

    private val decoder: ZhuyinDecoder by lazy {
        val bytes = appContext.assets.open("zhuyin_dict.bin").use { it.readBytes() }
        ZhuyinDecoder(ZhuyinDictionary(bytes)).also(::loadUserLexicon)
    }

    private val glyphPaint = Paint()
    private val displayable = HashMap<String, Boolean>()

    @Volatile
    private var used = false

    fun preload() {
        if (used) return
        used = true
        worker.execute { decoder }
    }

    fun reloadUserLexicon() {
        if (used) worker.execute { loadUserLexicon(decoder) }
    }

    private fun loadUserLexicon(target: ZhuyinDecoder) {
        val now = System.currentTimeMillis()
        val entries = userStore.loadAllWords()
            .filter { ZhuyinSymbols.isLetter(it.pinyin[0]) }
            .map {
                // The store rates words from 30 to 520; a word picked once today is at about 165
                val boost = userStore.computeWordBoost(it.count, it.lastUsedMs, now)
                ZhuyinDecoder.UserEntry(it.pinyin, it.word, boost * 4)
            }
        target.setUserLexicon(entries, userStore.loadDemotedWords())
    }

    /** The first candidate always covers all of [raw]. */
    fun query(raw: String): List<Candidate> {
        if (raw.isEmpty()) return emptyList()
        used = true
        val shown = decoder.query(raw).filter { canDisplay(it.text) }
        return if (shown.firstOrNull()?.consumedLen == raw.length) shown else listOf(Candidate(raw, raw.length)) + shown
    }

    /** Rare characters and new emojis are missing from many system fonts and would show up as empty boxes. */
    private fun canDisplay(text: String): Boolean {
        if (text.all { it in '\u4E00'..'\u9FA5' || ZhuyinSymbols.isLetter(it) || ZhuyinSymbols.isTone(it) }) return true
        return displayable.getOrPut(text) {
            if (Character.isLetter(text.codePointAt(0))) {
                text.codePoints().allMatch { glyphPaint.hasGlyph(String(Character.toChars(it))) }
            } else {
                glyphPaint.hasGlyph(text) // emoji, possibly a sequence
            }
        }
    }

    /** Learns the committed [words] (text to reading) and, when short enough, the phrase they form. */
    fun recordSelection(words: List<Pair<String, String>>) {
        if (words.any { (_, reading) -> reading.isEmpty() }) return
        val whole = words.joinToString("") { it.first } to words.joinToString("'") { it.second }
        for ((word, reading) in (words + whole).distinct()) {
            if (reading.count { it == '\'' } >= ZhuyinDictionary.MAX_SYLLABLES) continue
            decoder.learn(reading, word)
            worker.execute { userStore.recordWordUsage(reading, word) }
        }
    }

    fun removeUserWord(word: String) {
        decoder.forget(word)
        worker.execute { userStore.removeOrDemoteWord(word) }
    }

    fun release() {
        worker.shutdown()
    }
}
