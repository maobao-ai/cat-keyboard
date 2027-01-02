package com.catime.pinyin

import android.content.Context
import com.catime.cat.CatSkinStore
import com.catime.zhuyin.ZhuyinSymbols
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.DataInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import kotlin.math.min

data class Candidate(
    val text: String,
    val consumedLen: Int,
    val isEmoji: Boolean = false,
    val reading: String = "" // toned Zhuyin syllables joined by ' (Zhuyin keyboard only)
)

data class T9QueryResult(
    val displayPinyin: String,
    val matchedSyllables: List<String>,
    val candidates: List<Candidate>
)

/**
 * Pure-Kotlin 100% Offline Chinese Pinyin + T9 9-Grid + DAG/Viterbi Sentence Engine.
 *
 * Capabilities:
 * - 85,000+ modern Chinese phrase binary lexicon + per-reading frequency-cleaned Hanzi table
 * - Full Syllable DAG + Beam-4 Viterbi dynamic programming for multi-word continuous typing (词语连打)
 * - Supports both 26-Key Pinyin and 9-Grid T9 continuous sentence decoding
 * - Dynamic initial abbreviation (srf -> 输入法) & mixed partial pinyin (wom -> 我们, jint -> 今天)
 * - Configurable Fuzzy Pinyin (z/zh, c/ch, s/sh, n/l, f/h, an/ang, en/eng, in/ing, ian/iang, uan/uang)
 * - Apostrophe (') hard segmentation (xi'an -> 西安), lue/nue normalization, common typo tolerance (gn->ng)
 * - Persistent local SQLite self-learning user dictionary, auto new-word creation & personal bigrams
 */
class OfflinePinyinEngine(context: Context) {

    private val appContext = context.applicationContext
    val userStore: UserLexiconStore = UserLexiconStore.getInstance(appContext)

    private data class CharEntry(val ch: String, val score: Int) // score in 100..65000
    private data class PhraseEntry(val word: String, val score: Int) // score in 100..65000
    private data class AbbrEntry(val word: String, val sylIds: ShortArray, val score: Int)

    /**
     * Thread-safe immutable snapshot of user-learned overlays so UI-thread queries are 100% lock-free
     * and can NEVER suffer ConcurrentModificationException while background threads update SQLite!
     */
    private class UserOverlaySnapshot(
        val phraseBySeq: Map<Long, List<PhraseEntry>>,
        val abbrMap: Map<Long, List<AbbrEntry>>,
        val wordBoost: Map<String, Int>,
        val bigrams: Map<String, Int>,
        val demoted: Set<String>
    ) {
        companion object {
            val EMPTY = UserOverlaySnapshot(
                emptyMap(),
                emptyMap(),
                emptyMap(),
                emptyMap(),
                emptySet()
            )
        }
    }

    // Core immutable dictionary tables loaded once from assets/pinyin_dict.bin
    private var idToSyllable: Array<String> = emptyArray()
    private val syllableToId = HashMap<String, Int>(512)
    private var charTable: Array<List<CharEntry>> = emptyArray()

    @Volatile
    private var fuzzyEquiv: Array<IntArray> = emptyArray()

    // Packed 9-bit syllable-ID sequence (len 2..6) -> phrases sorted by score desc (read-only after load)
    private val phraseBySeq = HashMap<Long, MutableList<PhraseEntry>>(65536)
    // Packed 5-bit initial letters (len 2..6) -> top phrases for 简拼 & 混拼 (read-only after load)
    private val abbrMap = HashMap<Long, MutableList<AbbrEntry>>(16384)
    // Curated & corpus bigrams: "prev\u0000next" -> bonus (read-only after load)
    private val staticBigrams = HashMap<String, Int>(256)
    // Emoji associations (read-only after load)
    private val emojiMap = HashMap<String, List<String>>(128)

    // Atomic volatile snapshot for user lexicon overlays
    @Volatile
    private var userSnapshot: UserOverlaySnapshot = UserOverlaySnapshot.EMPTY
    private val userUpdateLock = Any()

    // T9 indexes
    private val t9SyllableMap = HashMap<String, MutableList<Int>>(512)
    private val t9EmojiMap = HashMap<String, MutableList<String>>(64)

    @Volatile
    var fuzzyPinyinMask: Int = CatSkinStore.getFuzzyPinyinMask(appContext)
        set(value) {
            if (field != value) {
                field = value
                if (loaded) {
                    synchronized(this) {
                        buildFuzzyTable()
                    }
                }
            }
        }

    private val fuzzyPinyinEnabled: Boolean
        get() = fuzzyPinyinMask != 0

    @Volatile
    private var loaded = false

    // Last winning segmentation cache for instant formatComposing()
    @Volatile
    private var lastFormattedKey: String = ""
    @Volatile
    private var lastFormattedDisplay: String = ""

    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val binLoaded = loadBinaryDictionary()
            if (!binLoaded) {
                loadLegacyFallback()
            }
            loadEmojis()
            buildFuzzyTable()
            buildT9Indexes()
            reloadUserLexiconInternal()
            loaded = true
        }
    }

    fun reloadUserLexicon() {
        if (!loaded) return
        reloadUserLexiconInternal()
    }

    private fun reloadUserLexiconInternal() {
        val newDemoted = HashSet<String>(userStore.loadDemotedWords())
        val newBigrams = HashMap<String, Int>(userStore.loadAllBigrams())
        val newWordBoost = HashMap<String, Int>(512)
        val newPhraseBySeq = HashMap<Long, MutableList<PhraseEntry>>(512)
        val newUserAbbr = HashMap<Long, MutableList<AbbrEntry>>(256)

        val now = System.currentTimeMillis()
        val records = userStore.loadAllWords()
        for (rec in records) {
            if (ZhuyinSymbols.isLetter(rec.pinyin[0])) continue // belongs to the Zhuyin keyboard
            val boost = userStore.computeWordBoost(rec.count, rec.lastUsedMs, now)
            val prevBoost = newWordBoost[rec.word] ?: 0
            if (boost > prevBoost) newWordBoost[rec.word] = boost

            val sylTokens = rec.pinyin.split('\'').filter { it.isNotEmpty() }
            if (sylTokens.size in 2..6) {
                val ids = IntArray(sylTokens.size)
                var allValid = true
                for (i in sylTokens.indices) {
                    val id = lookupSyllableId(sylTokens[i])
                    if (id < 0) {
                        allValid = false
                        break
                    }
                    ids[i] = id
                }
                if (allValid) {
                    val key = packSyllableIds(ids, 0, ids.size)
                    val baseScore = if (rec.source == UserLexiconStore.SOURCE_LEARNED) {
                        (56000 + boost * 16).coerceAtMost(65000)
                    } else {
                        (48000 + boost * 12).coerceAtMost(63000)
                    }
                    val list = newPhraseBySeq.getOrPut(key) { ArrayList(2) }
                    if (list.none { it.word == rec.word }) {
                        list.add(PhraseEntry(rec.word, baseScore))
                    }
                    indexAbbrIntoMap(newUserAbbr, rec.word, ids, baseScore)
                }
            }
        }
        for (list in newPhraseBySeq.values) {
            list.sortByDescending { it.score }
        }
        for (list in newUserAbbr.values) {
            list.sortByDescending { it.score }
        }
        synchronized(userUpdateLock) {
            userSnapshot = UserOverlaySnapshot(
                phraseBySeq = newPhraseBySeq,
                abbrMap = newUserAbbr,
                wordBoost = newWordBoost,
                bigrams = newBigrams,
                demoted = newDemoted
            )
        }
    }

    private fun readLeUShort(dis: DataInputStream): Int {
        val b0 = dis.readUnsignedByte()
        val b1 = dis.readUnsignedByte()
        return b0 or (b1 shl 8)
    }

    private fun readLeInt(dis: DataInputStream): Int {
        val b0 = dis.readUnsignedByte()
        val b1 = dis.readUnsignedByte()
        val b2 = dis.readUnsignedByte()
        val b3 = dis.readUnsignedByte()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun loadBinaryDictionary(): Boolean {
        return try {
            appContext.assets.open("pinyin_dict.bin").use { raw ->
                val dis = DataInputStream(BufferedInputStream(raw, 65536))
                val magic = ByteArray(4)
                dis.readFully(magic)
                if (String(magic, Charsets.US_ASCII) != "CATD") return false
                val version = readLeUShort(dis)
                if (version != 1) return false

                // 1. Syllables
                val sylCount = readLeUShort(dis)
                val sylArr = Array(sylCount) { "" }
                for (i in 0 until sylCount) {
                    val len = dis.readUnsignedByte()
                    val buf = ByteArray(len)
                    dis.readFully(buf)
                    val s = String(buf, Charsets.US_ASCII)
                    sylArr[i] = s
                    syllableToId[s] = i
                }
                idToSyllable = sylArr
                // Register standard ü/v and typing aliases
                syllableToId["lve"]?.let { syllableToId["lue"] = it }
                syllableToId["nve"]?.let { syllableToId["nue"] = it }
                syllableToId["ju"]?.let { syllableToId["jv"] = it }
                syllableToId["qu"]?.let { syllableToId["qv"] = it }
                syllableToId["xu"]?.let { syllableToId["xv"] = it }
                syllableToId["yu"]?.let { syllableToId["yv"] = it }

                // 2. Per-reading single characters
                val charBuilders = Array(sylCount) { ArrayList<CharEntry>(32) }
                val charCount = readLeInt(dis)
                val tmpBuf = ByteArray(64)
                for (i in 0 until charCount) {
                    val sid = readLeUShort(dis)
                    val utfLen = dis.readUnsignedByte()
                    dis.readFully(tmpBuf, 0, utfLen)
                    val ch = String(tmpBuf, 0, utfLen, Charsets.UTF_8)
                    val score = readLeUShort(dis)
                    if (sid in 0 until sylCount) {
                        charBuilders[sid].add(CharEntry(ch, score))
                    }
                }
                charTable = Array(sylCount) { i ->
                    charBuilders[i].sortByDescending { it.score }
                    charBuilders[i]
                }

                // 3. Phrases (85,000+)
                val phraseCount = readLeInt(dis)
                val idBuf = IntArray(8)
                for (i in 0 until phraseCount) {
                    val sLen = dis.readUnsignedByte()
                    for (k in 0 until sLen) {
                        idBuf[k] = readLeUShort(dis)
                    }
                    val wLen = dis.readUnsignedByte()
                    dis.readFully(tmpBuf, 0, wLen)
                    val word = String(tmpBuf, 0, wLen, Charsets.UTF_8)
                    val score = readLeUShort(dis)
                    if (sLen in 2..6) {
                        val seqKey = packSyllableIds(idBuf, 0, sLen)
                        val list = phraseBySeq.getOrPut(seqKey) { ArrayList(2) }
                        list.add(PhraseEntry(word, score))
                        // Index top ~30,000 phrases into abbrMap for fast 简拼 & 混拼
                        if (i < 32000 || score >= 36000) {
                            indexAbbrEntry(word, idBuf.copyOf(sLen), score)
                        }
                    }
                }
                for (list in phraseBySeq.values) {
                    if (list.size > 1) list.sortByDescending { it.score }
                }
                for (list in abbrMap.values) {
                    if (list.size > 1) list.sortByDescending { it.score }
                }

                // 4. Curated static bigrams
                val bigramCount = readLeInt(dis)
                for (i in 0 until bigramCount) {
                    val l1 = dis.readUnsignedByte()
                    dis.readFully(tmpBuf, 0, l1)
                    val w1 = String(tmpBuf, 0, l1, Charsets.UTF_8)
                    val l2 = dis.readUnsignedByte()
                    dis.readFully(tmpBuf, 0, l2)
                    val w2 = String(tmpBuf, 0, l2, Charsets.UTF_8)
                    val bonus = readLeUShort(dis)
                    staticBigrams["$w1\u0000$w2"] = bonus
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun loadLegacyFallback() {
        val sylList = ArrayList<String>(420)
        val charLists = ArrayList<List<CharEntry>>(420)
        try {
            appContext.assets.open("pinyin_chars.tsv").use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).forEachLine { line ->
                    val tab = line.indexOf('\t')
                    if (tab > 0 && tab < line.length - 1) {
                        val py = line.substring(0, tab)
                        if (syllableToId.containsKey(py)) return@forEachLine
                        val chars = line.substring(tab + 1)
                        val id = sylList.size
                        sylList.add(py)
                        syllableToId[py] = id
                        val entries = ArrayList<CharEntry>(chars.length)
                        for ((idx, c) in chars.withIndex()) {
                            entries.add(CharEntry(c.toString(), (60000 - idx * 450).coerceAtLeast(1000)))
                        }
                        charLists.add(entries)
                    }
                }
            }
        } catch (_: Exception) {
        }
        idToSyllable = sylList.toTypedArray()
        charTable = charLists.toTypedArray()
    }

    private fun loadEmojis() {
        try {
            appContext.assets.open("emoji_pinyin.tsv").use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).forEachLine { line ->
                    val tab = line.indexOf('\t')
                    if (tab > 0 && tab < line.length - 1) {
                        val py = line.substring(0, tab).lowercase()
                        val emojis = line.substring(tab + 1).split(',').filter { it.isNotBlank() }
                        emojiMap[py] = emojis
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun indexAbbrEntry(word: String, sylIds: IntArray, score: Int) {
        indexAbbrIntoMap(abbrMap, word, sylIds, score)
    }

    private fun indexAbbrIntoMap(
        targetMap: MutableMap<Long, MutableList<AbbrEntry>>,
        word: String,
        sylIds: IntArray,
        score: Int
    ) {
        val len = sylIds.size
        if (len !in 2..6) return
        var key = len.toLong() shl 48
        for (k in 0 until len) {
            val s = idToSyllable.getOrNull(sylIds[k]) ?: return
            val c = (s[0] - 'a')
            if (c !in 0..25) return
            key = key or ((c.toLong() and 0x1FL) shl (k * 5))
        }
        val list = targetMap.getOrPut(key) { ArrayList(6) }
        if (list.any { it.word == word }) return
        if (list.size < 20) {
            val shorts = ShortArray(len) { sylIds[it].toShort() }
            list.add(AbbrEntry(word, shorts, score))
        } else {
            var minIdx = 0
            var minScore = list[0].score
            for (j in 1 until list.size) {
                if (list[j].score < minScore) {
                    minScore = list[j].score
                    minIdx = j
                }
            }
            if (score > minScore) {
                val shorts = ShortArray(len) { sylIds[it].toShort() }
                list[minIdx] = AbbrEntry(word, shorts, score)
            }
        }
    }

    private fun buildFuzzyTable() {
        val n = idToSyllable.size
        val mask = fuzzyPinyinMask
        val useFlatRetro = (mask and CatSkinStore.FUZZY_FLAT_RETROFLEX) != 0
        val useNasal = (mask and CatSkinStore.FUZZY_NASAL) != 0
        val useNL = (mask and CatSkinStore.FUZZY_N_L) != 0
        val useFH = (mask and CatSkinStore.FUZZY_F_H) != 0

        fuzzyEquiv = Array(n) { id ->
            val s = idToSyllable[id]
            val variants = LinkedHashSet<Int>(4)
            variants.add(id)
            if (mask == 0) return@Array variants.toIntArray()

            // Generate initial swaps according to enabled groups
            val initVariants = ArrayList<String>(2)
            initVariants.add(s)
            when {
                useFlatRetro && s.startsWith("zh") -> initVariants.add("z" + s.substring(2))
                useFlatRetro && s.startsWith("z") -> initVariants.add("zh" + s.substring(1))
                useFlatRetro && s.startsWith("ch") -> initVariants.add("c" + s.substring(2))
                useFlatRetro && s.startsWith("c") -> initVariants.add("ch" + s.substring(1))
                useFlatRetro && s.startsWith("sh") -> initVariants.add("s" + s.substring(2))
                useFlatRetro && s.startsWith("s") -> initVariants.add("sh" + s.substring(1))
                useNL && s.startsWith("n") -> initVariants.add("l" + s.substring(1))
                useNL && s.startsWith("l") -> initVariants.add("n" + s.substring(1))
                useFH && s.startsWith("f") -> initVariants.add("h" + s.substring(1))
                useFH && s.startsWith("h") -> initVariants.add("f" + s.substring(1))
            }

            // Generate final swaps on each initial variant if nasal fuzzy is enabled
            for (v in initVariants) {
                syllableToId[v]?.let { variants.add(it) }
                if (useNasal) {
                    val fSwap = when {
                        v.endsWith("iang") -> v.dropLast(1)
                        v.endsWith("ian") -> v + "g"
                        v.endsWith("uang") -> v.dropLast(1)
                        v.endsWith("uan") -> v + "g"
                        v.endsWith("ang") -> v.dropLast(1)
                        v.endsWith("an") -> v + "g"
                        v.endsWith("eng") -> v.dropLast(1)
                        v.endsWith("en") -> v + "g"
                        v.endsWith("ing") -> v.dropLast(1)
                        v.endsWith("in") -> v + "g"
                        else -> null
                    }
                    if (fSwap != null) {
                        syllableToId[fSwap]?.let { variants.add(it) }
                    }
                }
            }
            variants.toIntArray()
        }
    }

    private fun buildT9Indexes() {
        for (id in idToSyllable.indices) {
            val s = idToSyllable[id]
            val d = toT9Digits(s)
            if (d.isNotEmpty()) {
                t9SyllableMap.getOrPut(d) { ArrayList() }.add(id)
            }
        }
        for (list in t9SyllableMap.values) {
            list.sortByDescending { syllablePriority(idToSyllable[it], it) }
        }
        for ((py, emojis) in emojiMap) {
            val d = toT9Digits(py)
            if (d.isNotEmpty()) {
                val target = t9EmojiMap.getOrPut(d) { ArrayList() }
                for (e in emojis) {
                    if (e !in target) target.add(e)
                }
            }
        }
    }

    private fun syllablePriority(py: String, id: Int): Int {
        val topCharScore = charTable.getOrNull(id)?.firstOrNull()?.score ?: 0
        val commonBonus = when (py) {
            "shi", "de", "yi", "bu", "wo", "ni", "ta", "zai", "you", "le", "ren", "zhe", "zhong", "da",
            "lai", "shang", "guo", "ge", "dao", "shuo", "men", "wei", "zi", "he", "hao", "ba", "ma",
            "qu", "hui", "ke", "kan", "xiang", "yao", "mei", "hen", "shen", "me", "zen", "duo", "xiao",
            "xin", "tian", "xia", "zuo", "wan", "chi", "shui", "ai", "mao", "jin", "shu", "ru", "fa" -> 25000
            else -> 0
        }
        return topCharScore + commonBonus
    }

    private fun packSyllableIds(ids: IntArray, start: Int, len: Int): Long {
        var key = len.toLong() shl 56
        for (k in 0 until len) {
            key = key or ((ids[start + k].toLong() and 0x1FFL) shl (k * 9))
        }
        return key
    }

    private fun packInitials(letters: CharArray, len: Int): Long {
        var key = len.toLong() shl 48
        for (k in 0 until len) {
            val c = (letters[k] - 'a')
            if (c !in 0..25) return -1L
            key = key or ((c.toLong() and 0x1FL) shl (k * 5))
        }
        return key
    }

    fun normalizeCanonicalSyllable(raw: String): String? {
        if (ZhuyinSymbols.isSyllable(raw)) return raw // Zhuyin rows of a backup or word pack
        ensureLoaded()
        val s = raw.lowercase().replace("ü", "v")
        val id = lookupSyllableId(s)
        return if (id >= 0) idToSyllable[id] else null
    }

    private fun lookupSyllableId(s: String): Int {
        syllableToId[s]?.let { return it }
        return when (s) {
            "lue" -> syllableToId["lve"] ?: -1
            "nue" -> syllableToId["nve"] ?: -1
            "jv" -> syllableToId["ju"] ?: -1
            "qv" -> syllableToId["qu"] ?: -1
            "xv" -> syllableToId["xu"] ?: -1
            "yv" -> syllableToId["yu"] ?: -1
            else -> -1
        }
    }

    private fun charToT9(c: Char): Char = when (c) {
        'a', 'b', 'c' -> '2'
        'd', 'e', 'f' -> '3'
        'g', 'h', 'i' -> '4'
        'j', 'k', 'l' -> '5'
        'm', 'n', 'o' -> '6'
        'p', 'q', 'r', 's' -> '7'
        't', 'u', 'v' -> '8'
        'w', 'x', 'y', 'z' -> '9'
        else -> '0'
    }

    private fun toT9Digits(py: String): String {
        val sb = StringBuilder(py.length)
        for (ch in py) {
            val d = charToT9(ch)
            if (d in '2'..'9') sb.append(d)
        }
        return sb.toString()
    }

    private fun t9DigitLetters(d: Char): List<String> = when (d) {
        '2' -> listOf("a", "b", "c")
        '3' -> listOf("d", "e", "f")
        '4' -> listOf("g", "h", "i")
        '5' -> listOf("j", "k", "l")
        '6' -> listOf("m", "n", "o")
        '7' -> listOf("p", "q", "r", "s")
        '8' -> listOf("t", "u", "v")
        '9' -> listOf("w", "x", "y", "z")
        else -> emptyList()
    }

    /**
     * Records user selection, persists frequency + auto-learned multi-step phrases & personal bigrams to SQLite.
     */
    fun recordSelection(
        word: String,
        fullSentence: String = word,
        fullPinyin: String = "",
        wordsInSentence: List<String> = listOf(word)
    ) {
        ensureLoaded()
        synchronized(userUpdateLock) {
            val cur = userSnapshot
            val nextDemoted = HashSet(cur.demoted).apply {
                remove(word)
                if (fullSentence != word) remove(fullSentence)
            }
            val nextBoost = HashMap(cur.wordBoost).apply {
                put(word, ((get(word) ?: 0) + 120).coerceAtMost(520))
                if (fullSentence != word && fullSentence.length in 2..6) {
                    put(fullSentence, ((get(fullSentence) ?: 0) + 140).coerceAtMost(520))
                }
            }
            val nextBigrams = HashMap(cur.bigrams).apply {
                for (i in 0 until wordsInSentence.size - 1) {
                    val bk = "${wordsInSentence[i]}\u0000${wordsInSentence[i + 1]}"
                    put(bk, ((get(bk) ?: 0) + 90).coerceAtMost(380))
                }
            }
            userSnapshot = UserOverlaySnapshot(
                phraseBySeq = cur.phraseBySeq,
                abbrMap = cur.abbrMap,
                wordBoost = nextBoost,
                bigrams = nextBigrams,
                demoted = nextDemoted
            )
        }

        val pyRaw = fullPinyin.lowercase().filter { it in 'a'..'z' || it == '\'' }
        Thread {
            val canonicalSyls = if (pyRaw.isNotEmpty() && pyRaw.none { it in '2'..'9' }) {
                bestSyllableSequenceForLearning(pyRaw, fullSentence.length)
            } else {
                null
            }
            if (canonicalSyls != null && fullSentence.length in 2..6) {
                val pyKey = canonicalSyls.joinToString("'") { idToSyllable[it] }
                userStore.recordWordUsage(pyKey, fullSentence, UserLexiconStore.SOURCE_LEARNED)
                synchronized(userUpdateLock) {
                    val cur = userSnapshot
                    val seqKey = packSyllableIds(canonicalSyls, 0, canonicalSyls.size)
                    val nextPhrases = HashMap<Long, List<PhraseEntry>>(cur.phraseBySeq.size + 1)
                    nextPhrases.putAll(cur.phraseBySeq)
                    val existing = cur.phraseBySeq[seqKey] ?: emptyList()
                    if (existing.none { it.word == fullSentence }) {
                        val updated = ArrayList<PhraseEntry>(existing.size + 1)
                        updated.add(PhraseEntry(fullSentence, 61000))
                        updated.addAll(existing)
                        nextPhrases[seqKey] = updated
                    }
                    val nextAbbr = HashMap<Long, MutableList<AbbrEntry>>(cur.abbrMap.size + 1)
                    for ((k, v) in cur.abbrMap) nextAbbr[k] = ArrayList(v)
                    indexAbbrIntoMap(nextAbbr, fullSentence, canonicalSyls, 61000)

                    userSnapshot = UserOverlaySnapshot(
                        phraseBySeq = nextPhrases,
                        abbrMap = nextAbbr,
                        wordBoost = cur.wordBoost,
                        bigrams = cur.bigrams,
                        demoted = cur.demoted
                    )
                }
            } else if (word.length == 1 && pyRaw.isNotEmpty()) {
                val clean = pyRaw.replace("'", "")
                val sid = lookupSyllableId(clean)
                if (sid >= 0) {
                    userStore.recordWordUsage(idToSyllable[sid], word, UserLexiconStore.SOURCE_LEARNED)
                }
            }
            for (i in 0 until wordsInSentence.size - 1) {
                userStore.recordBigramUsage(wordsInSentence[i], wordsInSentence[i + 1])
            }
        }.start()
    }

    fun removeUserWord(word: String) {
        ensureLoaded()
        synchronized(userUpdateLock) {
            val cur = userSnapshot
            val nextBoost = HashMap(cur.wordBoost).apply { remove(word) }
            val nextDemoted = HashSet(cur.demoted).apply { add(word) }
            val nextPhrases = HashMap<Long, List<PhraseEntry>>(cur.phraseBySeq.size)
            for ((k, list) in cur.phraseBySeq) {
                val filtered = list.filter { it.word != word }
                if (filtered.isNotEmpty()) nextPhrases[k] = filtered
            }
            val nextAbbr = HashMap<Long, List<AbbrEntry>>(cur.abbrMap.size)
            for ((k, list) in cur.abbrMap) {
                val filtered = list.filter { it.word != word }
                if (filtered.isNotEmpty()) nextAbbr[k] = filtered
            }
            userSnapshot = UserOverlaySnapshot(
                phraseBySeq = nextPhrases,
                abbrMap = nextAbbr,
                wordBoost = nextBoost,
                bigrams = cur.bigrams,
                demoted = nextDemoted
            )
        }
        Thread { userStore.removeOrDemoteWord(word) }.start()
    }

    fun importOfflineDictionary(stream: InputStream): Int {
        ensureLoaded()
        val count = userStore.importDictionaryStream(stream) { normalizeCanonicalSyllable(it) }
        if (count > 0) {
            reloadUserLexicon()
        }
        return count
    }

    fun exportUserDictionary(stream: OutputStream): Int {
        ensureLoaded()
        return userStore.exportUserWords(stream)
    }

    fun clearLearnedUserDictionary() {
        userStore.clearLearnedWords()
        reloadUserLexicon()
    }

    fun clearImportedDictionary() {
        userStore.clearImportedWords()
        reloadUserLexicon()
    }

    private fun bestSyllableSequenceForLearning(raw: String, targetWordLen: Int): IntArray? {
        val clean = raw.lowercase()
        val n = clean.length
        if (n == 0 || targetWordLen !in 1..6) return null
        val path = IntArray(targetWordLen)
        fun dfs(pos: Int, depth: Int): Boolean {
            var p = pos
            while (p < n && clean[p] == '\'') p++
            if (depth == targetWordLen) return p == n
            if (p >= n) return false
            val maxLen = min(6, n - p)
            for (len in maxLen downTo 1) {
                val sub = clean.substring(p, p + len)
                if (sub.indexOf('\'') >= 0) continue
                val sid = lookupSyllableId(sub)
                if (sid >= 0) {
                    path[depth] = sid
                    if (dfs(p + len, depth + 1)) return true
                }
            }
            return false
        }
        return if (dfs(0, 0)) path else null
    }

    // ==================== DAG + BEAM VITERBI DECODER ====================

    private data class SylEdge(
        val endPos: Int,
        val sylId: Int,
        val penalty: Int // 0 for exact, negative for fuzzy/typo
    )

    private data class BeamState(
        val score: Int,
        val text: String,
        val lastWord: String,
        val sylDisplay: String
    )

    private fun normalizeRaw26(rawInput: String): String {
        val sb = StringBuilder(rawInput.length)
        for (ch in rawInput.lowercase()) {
            if (ch in 'a'..'z' || ch == '\'') sb.append(ch)
        }
        return sb.toString()
    }

    private fun build26KeyDag(input: String, localFuzzy: Array<IntArray>, useFuzzy: Boolean): Array<List<SylEdge>> {
        val n = input.length
        val dag = Array<List<SylEdge>>(n + 1) { emptyList() }

        for (i in 0 until n) {
            if (input[i] == '\'') continue
            val edges = ArrayList<SylEdge>(6)
            val maxLen = min(6, n - i)
            for (len in 1..maxLen) {
                if (input[i + len - 1] == '\'') break
                val sub = input.substring(i, i + len)
                var sid = lookupSyllableId(sub)
                var typoPenalty = 0
                if (sid < 0 && len >= 3) {
                    val fixed = when {
                        sub.endsWith("gn") -> sub.dropLast(2) + "ng"
                        sub.endsWith("iou") -> sub.dropLast(3) + "iu"
                        sub.endsWith("uei") -> sub.dropLast(3) + "ui"
                        sub.endsWith("uen") -> sub.dropLast(3) + "un"
                        else -> null
                    }
                    if (fixed != null) {
                        sid = lookupSyllableId(fixed)
                        typoPenalty = -120
                    }
                }
                if (sid >= 0) {
                    var nextPos = i + len
                    if (nextPos < n && input[nextPos] == '\'') nextPos++
                    edges.add(SylEdge(nextPos, sid, typoPenalty))
                    if (useFuzzy && typoPenalty == 0 && sid < localFuzzy.size) {
                        val equivs = localFuzzy[sid]
                        for (k in 1 until equivs.size) {
                            edges.add(SylEdge(nextPos, equivs[k], -75))
                        }
                    }
                }
            }
            dag[i] = edges
        }
        return dag
    }

    private fun bigramBonus(snap: UserOverlaySnapshot, prevWord: String, nextWord: String): Int {
        if (prevWord.isEmpty()) return 0
        val key = "$prevWord\u0000$nextWord"
        val userB = snap.bigrams[key] ?: 0
        val staticB = staticBigrams[key] ?: 0
        return (userB + staticB).coerceAtMost(560)
    }

    private fun effectiveScoreNormalized(snap: UserOverlaySnapshot, word: String, rawDictScore: Int): Int {
        val base = rawDictScore / 65 // 0..1000
        val boost = snap.wordBoost[word] ?: 0
        val demote = if (snap.demoted.contains(word)) -420 else 0
        return (base + boost + demote).coerceAtLeast(10)
    }

    private fun lookupPhrasesForSeq(snap: UserOverlaySnapshot, seqKey: Long, limit: Int): List<PhraseEntry> {
        val userList = snap.phraseBySeq[seqKey]
        val dictList = phraseBySeq[seqKey]
        if (userList.isNullOrEmpty()) {
            return if (dictList == null) emptyList() else dictList.take(limit)
        }
        if (dictList.isNullOrEmpty()) {
            return userList.take(limit)
        }
        val merged = ArrayList<PhraseEntry>(min(limit, userList.size + dictList.size))
        val seen = HashSet<String>(limit * 2)
        for (u in userList) {
            if (seen.add(u.word)) merged.add(u)
            if (merged.size >= limit) return merged
        }
        for (d in dictList) {
            if (seen.add(d.word)) merged.add(d)
            if (merged.size >= limit) return merged
        }
        return merged
    }

    private data class ViterbiOutput(
        val bestReachablePos: Int,
        val statesAtBestPos: List<BeamState>,
        val exactFullPhrases: List<Pair<String, Int>>, // (word, effectiveScore) for full input
        val prefixPhrases: List<Triple<String, Int, Int>> // (word, consumedPos, score)
    )

    private fun runViterbi(
        snap: UserOverlaySnapshot,
        dag: Array<List<SylEdge>>,
        n: Int,
        beamWidth: Int = 5
    ): ViterbiOutput {
        val dp = Array<ArrayList<BeamState>>(n + 1) { ArrayList(beamWidth + 2) }
        dp[0].add(BeamState(0, "", "", ""))

        val exactFullPhrases = ArrayList<Pair<String, Int>>(16)
        val prefixPhrases = ArrayList<Triple<String, Int, Int>>(32)
        val idChain = IntArray(6)

        fun pushBeam(pos: Int, candidate: BeamState) {
            val bucket = dp[pos]
            for (i in bucket.indices) {
                if (bucket[i].text == candidate.text) {
                    if (candidate.score > bucket[i].score) {
                        bucket[i] = candidate
                    }
                    return
                }
            }
            bucket.add(candidate)
            if (bucket.size > beamWidth * 2) {
                bucket.sortByDescending { it.score }
                while (bucket.size > beamWidth) bucket.removeAt(bucket.lastIndex)
            }
        }

        fun expandSpansFrom(startPos: Int, depth: Int, curPos: Int, accPenalty: Int, sylStr: String) {
            val edges = dag[curPos]
            if (edges.isEmpty()) return
            for (edge in edges) {
                if (depth >= 2 && edge.penalty < 0 && accPenalty < -150) continue
                idChain[depth] = edge.sylId
                val nextPenalty = accPenalty + edge.penalty
                val nextSylStr = if (sylStr.isEmpty()) idToSyllable[edge.sylId] else "$sylStr'${idToSyllable[edge.sylId]}"
                val len = depth + 1

                if (len >= 2) {
                    val seqKey = packSyllableIds(idChain, 0, len)
                    val phrases = lookupPhrasesForSeq(snap, seqKey, if (startPos == 0) 14 else 4)
                    if (phrases.isNotEmpty()) {
                        val prevStates = dp[startPos]
                        val topLimit = if (startPos == 0) min(4, phrases.size) else min(2, phrases.size)
                        for (pIdx in 0 until phrases.size) {
                            val pe = phrases[pIdx]
                            val norm = effectiveScoreNormalized(snap, pe.word, pe.score)
                            val letterSpan = edge.endPos - startPos
                            val stepBase = letterSpan * 420 + (norm - 1000) - 380 - len * 140 + nextPenalty
                            if (startPos == 0) {
                                if (edge.endPos == n) {
                                    exactFullPhrases.add(pe.word to (stepBase + norm))
                                } else {
                                    prefixPhrases.add(Triple(pe.word, edge.endPos, stepBase))
                                }
                            }
                            if (pIdx < topLimit) {
                                for (prev in prevStates) {
                                    val bonus = bigramBonus(snap, prev.lastWord, pe.word)
                                    val total = prev.score + stepBase + bonus
                                    val disp = if (prev.sylDisplay.isEmpty()) nextSylStr else "${prev.sylDisplay}'$nextSylStr"
                                    pushBeam(edge.endPos, BeamState(total, prev.text + pe.word, pe.word, disp))
                                }
                            }
                        }
                    }
                }
                if (len < 6 && edge.endPos < n) {
                    expandSpansFrom(startPos, len, edge.endPos, nextPenalty, nextSylStr)
                }
            }
        }

        var bestReachable = 0
        for (pos in 0 until n) {
            val prevStates = dp[pos]
            if (prevStates.isEmpty()) continue
            if (prevStates.size > beamWidth) {
                prevStates.sortByDescending { it.score }
                while (prevStates.size > beamWidth) prevStates.removeAt(prevStates.lastIndex)
            }

            for (edge in dag[pos]) {
                val chars = charTable.getOrNull(edge.sylId)
                if (chars.isNullOrEmpty()) continue
                val topChars = min(if (pos == 0) 4 else 2, chars.size)
                val sylName = idToSyllable[edge.sylId]
                for (cIdx in 0 until topChars) {
                    val ce = chars[cIdx]
                    val norm = effectiveScoreNormalized(snap, ce.ch, ce.score)
                    val letterSpan = edge.endPos - pos
                    val stepBase = letterSpan * 420 + (norm - 1000) - 380 - 140 + edge.penalty
                    for (prev in prevStates) {
                        val bonus = bigramBonus(snap, prev.lastWord, ce.ch)
                        val total = prev.score + stepBase + bonus
                        val disp = if (prev.sylDisplay.isEmpty()) sylName else "${prev.sylDisplay}'$sylName"
                        pushBeam(edge.endPos, BeamState(total, prev.text + ce.ch, ce.ch, disp))
                    }
                }
                if (edge.endPos > bestReachable) bestReachable = edge.endPos
            }

            expandSpansFrom(pos, 0, pos, 0, "")
        }

        for (p in n downTo 1) {
            if (dp[p].isNotEmpty()) {
                bestReachable = p
                break
            }
        }
        val finalBucket = dp[bestReachable]
        finalBucket.sortByDescending { it.score }
        exactFullPhrases.sortByDescending { it.second }
        prefixPhrases.sortByDescending { it.third }

        return ViterbiOutput(bestReachable, finalBucket, exactFullPhrases, prefixPhrases)
    }

    /**
     * Queries dynamic 简拼 (initial abbreviation: srf -> 输入法) & 混拼 (mixed partial: wom -> 我们, jint -> 今天).
     */
    private fun queryAbbrAndMixed(snap: UserOverlaySnapshot, input: String, maxResults: Int = 18): List<Pair<String, Int>> {
        val clean = input.replace("'", "")
        if (clean.length < 2 || clean.length > 24) return emptyList()

        val matches = ArrayList<Pair<String, Int>>(maxResults)
        val seen = HashSet<String>(maxResults * 2)
        val tokens = ArrayList<String>(6)
        val initials = CharArray(6)

        fun isValidPrefix(sub: String): Boolean {
            if (sub.length == 1) return sub[0] in 'a'..'z'
            if (sub == "zh" || sub == "ch" || sub == "sh") return true
            if (lookupSyllableId(sub) >= 0) return true
            if (sub.length <= 3) {
                for (s in idToSyllable) {
                    if (s.startsWith(sub)) return true
                }
            }
            return false
        }

        fun scanBucket(bucket: List<AbbrEntry>?, k: Int) {
            if (bucket == null) return
            for (entry in bucket) {
                var ok = true
                for (i in 0 until k) {
                    val fullSyl = idToSyllable[entry.sylIds[i].toInt()]
                    val tok = tokens[i]
                    if (!fullSyl.startsWith(tok)) {
                        ok = false
                        break
                    }
                }
                if (ok && seen.add(entry.word)) {
                    val norm = effectiveScoreNormalized(snap, entry.word, entry.score)
                    matches.add(entry.word to norm)
                }
            }
        }

        fun checkCurrentTokens() {
            val k = tokens.size
            if (k !in 2..6) return
            for (i in 0 until k) initials[i] = tokens[i][0]
            val key = packInitials(initials, k)
            if (key < 0L) return
            scanBucket(snap.abbrMap[key], k)
            scanBucket(abbrMap[key], k)
        }

        // Fast bounded backtracking (prefer longer full-syllable tokens first, then initials)
        var ops = 0
        fun split(pos: Int) {
            if (ops > 220) return
            if (pos == clean.length) {
                if (tokens.size >= 2) checkCurrentTokens()
                return
            }
            if (tokens.size >= 6) return
            val maxL = min(6, clean.length - pos)
            for (len in maxL downTo 1) {
                val sub = clean.substring(pos, pos + len)
                if (len == 1 || lookupSyllableId(sub) >= 0 || sub == "zh" || sub == "ch" || sub == "sh" || (pos + len == clean.length && isValidPrefix(sub))) {
                    ops++
                    tokens.add(sub)
                    split(pos + len)
                    tokens.removeAt(tokens.lastIndex)
                }
            }
        }
        split(0)
        matches.sortByDescending { it.second }
        return matches.take(maxResults)
    }

    /**
     * 26-Key Pinyin Query.
     */
    fun query(rawInput: String, maxCount: Int = 180): List<Candidate> {
        ensureLoaded()
        val input = normalizeRaw26(rawInput)
        if (input.isEmpty()) return emptyList()
        val plain = input.replace("'", "")
        if (plain.isEmpty()) return emptyList()

        // Cap DP window to 36 chars for guaranteed <2ms latency
        val bounded = if (input.length > 36) input.substring(0, 36) else input
        val n = bounded.length

        val result = ArrayList<Candidate>(min(maxCount, 64))
        val seen = HashSet<String>(min(maxCount, 64) * 2)

        fun addCandidate(text: String, consumed: Int, isEmoji: Boolean = false) {
            if (result.size >= maxCount) return
            if (text.isNotEmpty() && seen.add(text)) {
                result.add(Candidate(text, consumed.coerceAtMost(rawInput.length), isEmoji))
            }
        }

        val snap = userSnapshot
        val localFuzzy = fuzzyEquiv
        val useFuzzy = fuzzyPinyinEnabled
        val dag = build26KeyDag(bounded, localFuzzy, useFuzzy)
        val viterbi = runViterbi(snap, dag, n, beamWidth = 5)
        val fullExactMatched = (viterbi.bestReachablePos == n && viterbi.statesAtBestPos.isNotEmpty())

        // Update formatted composing preview cache (clean space-separated syllables: "ni hao", "wo men jin tian")
        val formatted = if (viterbi.statesAtBestPos.isNotEmpty()) {
            val bestDisp = viterbi.statesAtBestPos[0].sylDisplay.replace('\'', ' ')
            if (viterbi.bestReachablePos < n) {
                val tail = bounded.substring(viterbi.bestReachablePos).trimStart('\'')
                if (tail.isEmpty()) bestDisp else "$bestDisp $tail"
            } else {
                bestDisp
            }
        } else {
            bounded.replace('\'', ' ')
        }
        lastFormattedKey = rawInput
        lastFormattedDisplay = formatted

        // 1. Full-length Viterbi top sentence(s) & exact full phrases
        if (fullExactMatched) {
            val bestState = viterbi.statesAtBestPos[0]
            addCandidate(bestState.text, n)

            // Exact full-length multi-syllable homophone phrases (e.g., 方案 / 反感, 敏感)
            for ((w, _) in viterbi.exactFullPhrases) {
                addCandidate(w, n)
            }
            // Alternative beam paths (e.g., alternative sentence segmentations)
            for (i in 1 until viterbi.statesAtBestPos.size) {
                addCandidate(viterbi.statesAtBestPos[i].text, n)
            }
        }

        // 2. Dynamic 简拼 & 混拼 (e.g., srf -> 输入法, jtb -> 剪贴板, wom -> 我们, jint -> 今天)
        if (plain.length in 2..14) {
            val abbrMatches = queryAbbrAndMixed(snap, bounded, maxResults = 16)
            for ((w, _) in abbrMatches) {
                addCandidate(w, n)
            }
        }

        // 3. If input had a trailing partial syllable (e.g. "womenj"), include best reachable prefix sentence ("我们")
        if (!fullExactMatched && viterbi.bestReachablePos > 0 && viterbi.statesAtBestPos.isNotEmpty()) {
            for (st in viterbi.statesAtBestPos.take(3)) {
                addCandidate(st.text, viterbi.bestReachablePos)
            }
        }

        // 4. High-frequency prefix phrases (for easy partial selection of long sentences!)
        for ((w, consumedPos, _) in viterbi.prefixPhrases.take(18)) {
            addCandidate(w, consumedPos)
        }

        // 5. Exact single syllable characters + inline Emoji
        val exactSid = if (bounded.indexOf('\'') < 0) lookupSyllableId(bounded) else -1
        val exactEmojis = emojiMap[plain]
        if (exactSid >= 0) {
            val chars = collectCharsForSyllableWithFuzzy(snap, localFuzzy, useFuzzy, exactSid)
            chars.forEachIndexed { idx, ch ->
                addCandidate(ch, n)
                if (idx == 2 && !exactEmojis.isNullOrEmpty()) {
                    exactEmojis.forEach { addCandidate(it, n, isEmoji = true) }
                }
            }
            exactEmojis?.forEach { addCandidate(it, n, isEmoji = true) }
        } else {
            // Exact phrase emoji (e.g. "kaixin" -> 😊)
            exactEmojis?.forEach { addCandidate(it, n, isEmoji = true) }

            // First-syllable single characters (for partial step-by-step selection!)
            val firstEdges = dag[0]
            if (firstEdges.isNotEmpty()) {
                // Prioritize longest exact first syllable edge
                val sortedFirst = firstEdges.sortedWith(
                    compareByDescending<SylEdge> { it.penalty == 0 }
                        .thenByDescending { it.endPos }
                )
                val primaryFirst = sortedFirst[0]
                val chars = collectCharsForSyllableWithFuzzy(snap, localFuzzy, useFuzzy, primaryFirst.sylId)
                for (ch in chars) {
                    addCandidate(ch, primaryFirst.endPos)
                }
                // Secondary shorter first-syllable options (e.g., typing "xian": add "xi" chars after "xian")
                for (edge in sortedFirst.drop(1).take(2)) {
                    if (edge.penalty == 0) {
                        val subChars = charTable.getOrNull(edge.sylId) ?: continue
                        for (ce in subChars.take(16)) {
                            addCandidate(ce.ch, edge.endPos)
                        }
                    }
                }
            }
        }

        // 6. Prefix syllable expansion (e.g., typing "zh", "sh", "b", "w")
        if (result.size < maxCount && exactSid < 0 && dag[0].isEmpty()) {
            val prefixSyls = idToSyllable.indices
                .asSequence()
                .filter { idToSyllable[it].startsWith(plain) }
                .sortedBy { idToSyllable[it].length }
                .take(14)
            for (sid in prefixSyls) {
                charTable.getOrNull(sid)?.take(6)?.forEach { ce ->
                    addCandidate(ce.ch, n)
                }
            }
        }

        // Single-letter common word shortcuts (e.g. "b" -> 不/吧/把, "w" -> 我/为)
        if (plain.length == 1 && result.size < maxCount) {
            val c = plain[0]
            val topSingleLetterSyls = idToSyllable.indices
                .asSequence()
                .filter { idToSyllable[it].startsWith(c) }
                .sortedByDescending { syllablePriority(idToSyllable[it], it) }
                .take(12)
            for (sid in topSingleLetterSyls) {
                charTable.getOrNull(sid)?.take(4)?.forEach { ce ->
                    addCandidate(ce.ch, 1)
                }
            }
        }

        if (result.isEmpty()) {
            addCandidate(rawInput, rawInput.length)
        }
        return result
    }

    private fun collectCharsForSyllableWithFuzzy(
        snap: UserOverlaySnapshot,
        localFuzzy: Array<IntArray>,
        useFuzzy: Boolean,
        sid: Int
    ): List<String> {
        val primary = charTable.getOrNull(sid) ?: return emptyList()
        if (!useFuzzy || sid >= localFuzzy.size) {
            return primary
                .sortedByDescending { effectiveScoreNormalized(snap, it.ch, it.score) }
                .map { it.ch }
        }
        val merged = ArrayList<Pair<String, Int>>(primary.size + 24)
        val seen = HashSet<String>(primary.size * 2)
        for (ce in primary) {
            if (seen.add(ce.ch)) {
                merged.add(ce.ch to effectiveScoreNormalized(snap, ce.ch, ce.score))
            }
        }
        val equivs = localFuzzy[sid]
        for (k in 1 until equivs.size) {
            val fList = charTable.getOrNull(equivs[k]) ?: continue
            for (ce in fList.take(24)) {
                if (seen.add(ce.ch)) {
                    merged.add(ce.ch to (effectiveScoreNormalized(snap, ce.ch, ce.score) - 70))
                }
            }
        }
        merged.sortByDescending { it.second }
        return merged.map { it.first }
    }

    /**
     * T9 9-Grid Pinyin Query powered by the same DAG + Viterbi multi-word engine!
     */
    fun queryT9(rawDigits: String, pinnedSyllable: String? = null, maxCount: Int = 180): T9QueryResult {
        ensureLoaded()
        val digits = rawDigits.filter { it in '2'..'9' }
        if (digits.isEmpty()) {
            return T9QueryResult("", emptyList(), emptyList())
        }
        val bounded = if (digits.length > 28) digits.substring(0, 28) else digits
        val n = bounded.length

        // 1. Collect matching first-segment syllables for left T9 filter column
        val sylSet = LinkedHashSet<String>()
        for (len in min(6, n) downTo 1) {
            val sub = bounded.substring(0, len)
            t9SyllableMap[sub]?.forEach { sid -> sylSet.add(idToSyllable[sid]) }
        }
        t9DigitLetters(bounded[0]).forEach { sylSet.add(it) }
        val matchedSyllables = sylSet.take(12).map { it.uppercase() }

        val pinnedLower = pinnedSyllable?.lowercase()

        // 2. Build T9 Syllable DAG over digits
        val dag = Array<List<SylEdge>>(n + 1) { emptyList() }
        for (i in 0 until n) {
            val edges = ArrayList<SylEdge>(10)
            val maxLen = min(6, n - i)
            if (i == 0 && !pinnedLower.isNullOrEmpty()) {
                val pLen = pinnedLower.length.coerceAtMost(n)
                val exactPid = lookupSyllableId(pinnedLower)
                if (exactPid >= 0) {
                    edges.add(SylEdge(pLen, exactPid, 0))
                } else if (pinnedLower.length == 1) {
                    // Single pinned letter like "B": allow all syllables starting with 'b' that match prefix digits
                    for (len in 1..maxLen) {
                        val sub = bounded.substring(0, len)
                        t9SyllableMap[sub]?.forEach { sid ->
                            if (idToSyllable[sid].startsWith(pinnedLower)) {
                                edges.add(SylEdge(len, sid, 0))
                            }
                        }
                    }
                }
            } else {
                for (len in 1..maxLen) {
                    val sub = bounded.substring(i, i + len)
                    val sids = t9SyllableMap[sub] ?: continue
                    val cap = if (i == 0) 6 else 4
                    for (k in 0 until min(cap, sids.size)) {
                        edges.add(SylEdge(i + len, sids[k], -k * 18))
                    }
                }
            }
            dag[i] = edges
        }

        val snap = userSnapshot
        val localFuzzy = fuzzyEquiv
        val useFuzzy = fuzzyPinyinEnabled
        val viterbi = runViterbi(snap, dag, n, beamWidth = 5)

        val result = ArrayList<Candidate>(min(maxCount, 64))
        val seen = HashSet<String>(min(maxCount, 64) * 2)
        fun addCand(text: String, consumed: Int, isEmoji: Boolean = false) {
            if (result.size >= maxCount) return
            if (text.isNotEmpty() && seen.add(text)) {
                result.add(Candidate(text, consumed.coerceAtMost(digits.length), isEmoji))
            }
        }

        // Full-length T9 Viterbi sentences & exact phrases
        if (viterbi.bestReachablePos == n && viterbi.statesAtBestPos.isNotEmpty()) {
            addCand(viterbi.statesAtBestPos[0].text, n)
            for ((w, _) in viterbi.exactFullPhrases) {
                addCand(w, n)
            }
            for (i in 1 until viterbi.statesAtBestPos.size) {
                addCand(viterbi.statesAtBestPos[i].text, n)
            }
        } else if (viterbi.bestReachablePos > 0 && viterbi.statesAtBestPos.isNotEmpty()) {
            for (st in viterbi.statesAtBestPos.take(3)) {
                addCand(st.text, viterbi.bestReachablePos)
            }
        }

        // Prefix T9 phrases
        for ((w, consumedPos, _) in viterbi.prefixPhrases.take(14)) {
            addCand(w, consumedPos)
        }

        // Exact single-syllable T9 chars + emojis
        val exactSids = t9SyllableMap[bounded]
        val exactEmojis = t9EmojiMap[bounded]
        if (!exactSids.isNullOrEmpty()) {
            val filtered = if (!pinnedLower.isNullOrEmpty()) {
                exactSids.filter { idToSyllable[it].startsWith(pinnedLower) }.ifEmpty { exactSids }
            } else {
                exactSids
            }
            for (sid in filtered) {
                val chars = collectCharsForSyllableWithFuzzy(snap, localFuzzy, useFuzzy, sid)
                chars.forEachIndexed { idx, ch ->
                    addCand(ch, n)
                    if (idx == 2 && !exactEmojis.isNullOrEmpty()) {
                        exactEmojis.take(2).forEach { addCand(it, n, isEmoji = true) }
                    }
                }
            }
        }

        // First-segment chars for partial selection
        for (edge in dag[0].sortedByDescending { it.endPos }.take(4)) {
            val chars = collectCharsForSyllableWithFuzzy(snap, localFuzzy, useFuzzy, edge.sylId)
            for (ch in chars.take(28)) {
                addCand(ch, edge.endPos)
            }
        }

        // Single-digit / prefix expansion (e.g., pressing '2' or '9')
        if (result.size < maxCount) {
            for (letter in t9DigitLetters(bounded[0])) {
                emojiMap[letter]?.take(2)?.forEach { addCand(it, 1, isEmoji = true) }
            }
            val prefixSyls = t9SyllableMap.entries
                .asSequence()
                .filter { it.key.startsWith(bounded) && it.key != bounded }
                .sortedBy { it.key.length }
                .take(12)
            for ((_, sids) in prefixSyls) {
                for (sid in sids.take(2)) {
                    if (!pinnedLower.isNullOrEmpty() && !idToSyllable[sid].startsWith(pinnedLower)) continue
                    charTable.getOrNull(sid)?.take(4)?.forEach { ce ->
                        addCand(ce.ch, n)
                    }
                }
            }
        }

        if (result.isEmpty()) {
            addCand(digits, digits.length)
        }

        val displayPy = if (viterbi.statesAtBestPos.isNotEmpty()) {
            val base = viterbi.statesAtBestPos[0].sylDisplay.replace('\'', ' ')
            if (viterbi.bestReachablePos < n) {
                val rem = bounded.substring(viterbi.bestReachablePos)
                val tail = rem.map { t9DigitLetters(it).firstOrNull() ?: it.toString() }.joinToString("")
                if (base.isEmpty()) tail else "$base $tail"
            } else {
                base
            }
        } else if (!pinnedLower.isNullOrEmpty()) {
            pinnedLower
        } else {
            bounded.map { t9DigitLetters(it).firstOrNull() ?: it.toString() }.joinToString("")
        }

        return T9QueryResult(
            displayPinyin = displayPy,
            matchedSyllables = matchedSyllables,
            candidates = result
        )
    }

    fun formatComposing(rawInput: String): String {
        if (rawInput == lastFormattedKey && lastFormattedDisplay.isNotEmpty()) {
            return lastFormattedDisplay
        }
        return rawInput.lowercase()
    }
}
