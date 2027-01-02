package com.catime.zhuyin

import com.catime.pinyin.Candidate
import com.catime.zhuyin.ZhuyinDictionary.Companion.MAX_SYLLABLES

/**
 * Turns a run of Zhuyin symbols into words and whole sentences. Pure Kotlin, no Android classes.
 *
 * - Continuous typing: ㄨㄛˇㄧㄠˋㄏㄜㄋㄞˊㄔㄚˊ -> 我要喝奶茶
 * - Tones are optional, and narrow the result when typed: ㄋㄧㄏㄠ -> 你好
 * - Syllables can be abbreviated to their first symbols: ㄕㄇ -> 什麼
 *
 * The input is split into a syllable graph, and a k-best Viterbi search finds the word sequences with
 * the highest probability (sum of unigram log probabilities, plus what the user picked before).
 */
class ZhuyinDecoder(private val dict: ZhuyinDictionary) {

    private class UserWord(val syllableIds: IntArray, val word: String, val reading: String, val dictCost: Int, val bonus: Int)

    /** One syllable as typed. Two patterns are equal when they match the same syllables. */
    private data class Pattern(
        val base: String,
        val tone: Char?,
        val allowPrefix: Boolean,
        /** Cost of reading a syllable without a tone mark as anything but the first tone */
        val otherToneCost: Int
    )

    private class Edge(val end: Int, val pattern: Pattern, val cost: Int)

    private class Match(val word: String, val reading: String, val cost: Int, val patternCost: Int)

    private class Path(val cost: Int, val text: String, val reading: String, val words: Int)

    private class Span(val end: Int, val syllables: Int, val matches: List<Match>)

    private val syllableIndex = HashMap<String, Int>()
    private val bases = HashSet<String>()
    private val basePrefixes = HashSet<String>()

    // Pattern -> cost per syllable id (NO_MATCH when it does not match)
    private val patternCosts = HashMap<Pattern, ShortArray>()

    @Volatile
    private var userWords: Map<Long, List<UserWord>> = emptyMap()

    @Volatile
    private var demoted: Set<String> = emptySet()

    init {
        dict.syllables.forEachIndexed { id, syllable ->
            syllableIndex[syllable] = id
            val base = syllable.trimEnd { ZhuyinSymbols.isTone(it) }
            bases.add(base)
            for (len in 1..base.length) basePrefixes.add(base.substring(0, len))
        }
    }

    // ==================== User lexicon ====================

    class UserEntry(val reading: String, val word: String, val bonus: Int)

    @Synchronized
    fun setUserLexicon(entries: List<UserEntry>, demotedWords: Set<String>) {
        val map = HashMap<Long, MutableList<UserWord>>()
        for (entry in entries) {
            val (key, word) = toUserWord(entry) ?: continue
            map.getOrPut(key) { ArrayList(2) }.add(word)
        }
        userWords = map
        demoted = demotedWords
    }

    /** Raises [word] for [reading] (toned syllables joined by '), or adds it when the lexicon lacks it. */
    @Synchronized
    fun learn(reading: String, word: String) {
        val (key, fresh) = toUserWord(UserEntry(reading, word, 0)) ?: return
        val group = userWords[key].orEmpty()
        val old = group.firstOrNull { it.word == word && it.reading == reading }
        val bonus = nextBonus(old?.bonus ?: 0)
        userWords = userWords + (key to group.filter { it !== old } +
            UserWord(fresh.syllableIds, word, reading, fresh.dictCost, bonus))
        if (word in demoted) demoted = demoted - word
    }

    @Synchronized
    fun forget(word: String) {
        userWords = userWords.mapValues { (_, list) -> list.filter { it.word != word } }
        demoted = demoted + word
    }

    private fun toUserWord(entry: UserEntry): Pair<Long, UserWord>? {
        val syllables = entry.reading.split('\'')
        if (syllables.size > MAX_SYLLABLES || entry.word.isEmpty()) return null
        val ids = IntArray(syllables.size) { syllableIndex[syllables[it]] ?: return null }
        val key = syllables.fold(0L) { acc, s -> ZhuyinDictionary.appendToKey(acc, s[0]) }
        val known = dict.group(key).firstOrNull { e ->
            ids.indices.all { dict.syllableId(e, it) == ids[it] } && dict.word(e) == entry.word
        }
        return key to UserWord(ids, entry.word, entry.reading, known?.let(dict::cost) ?: NEW_WORD_COST, entry.bonus)
    }

    // ==================== Query ====================

    @Synchronized
    fun query(raw: String, maxCount: Int = 180): List<Candidate> {
        if (raw.isEmpty()) return emptyList()
        val n = raw.length
        // First tone is written without a mark. Someone who marks the other tones most likely means it.
        val marksTones = raw.any { ZhuyinSymbols.isTone(it) }
        val edges = Array(n) { edgesFrom(raw, it, marksTones) }
        val sentences = decode(raw, edges)

        val out = LinkedHashMap<String, Candidate>()
        fun add(text: String, end: Int, reading: String, isEmoji: Boolean = false) {
            if (out.size < maxCount && text !in out) out[text] = Candidate(text, end, isEmoji, reading)
        }

        // 1. The most likely reading of everything typed so far (what Space commits)
        sentences.firstOrNull()?.let { add(it.text, n, it.reading) }

        // 2. Single words that cover the whole input, and the runner-up sentences
        val spans = spansFrom(0, edges, maxCount)
        val whole = spans.filter { it.end == n }.flatMap { it.matches }
        val (emojis, words) = whole.partition { isEmoji(it.word) }
        val ranked = words.map { Path(it.cost, it.word, it.reading, 1) } + sentences.filter { it.words > 1 }
        val sorted = ranked.sortedBy { it.cost }
        sorted.take(EMOJI_POSITION).forEach { add(it.text, n, it.reading) }
        if (n > 1) emojis.filter { it.patternCost < SHORT_PREFIX_COST }.take(2).forEach { add(it.word, n, it.reading, isEmoji = true) }
        // Bare symbols such as ㄏㄏ or ㄎㄎ are everyday slang in Taiwan, so keep them one tap away.
        if (raw.all { ZhuyinSymbols.isInitial(it) } || n == 1) add(raw, n, "")
        sorted.drop(EMOJI_POSITION).forEach { add(it.text, n, it.reading) }

        // 3. Words for the beginning of the input: longest first, down to single characters
        spans.filter { it.end < n }
            .sortedWith(compareByDescending<Span> { it.syllables }.thenByDescending { it.end })
            .forEach { span ->
                span.matches.filterNot { isEmoji(it.word) }.forEach { add(it.word, span.end, it.reading) }
            }
        return out.values.toList()
    }

    private fun decode(raw: String, edges: Array<List<Edge>>): List<Path> {
        val n = edges.size
        val best = Array(n + 1) { ArrayList<Path>(BEAM + 1) }
        best[0].add(Path(0, "", "", 0))

        fun push(end: Int, path: Path) {
            val beam = best[end]
            val same = beam.indexOfFirst { it.text == path.text }
            if (same >= 0) {
                if (beam[same].cost <= path.cost) return
                beam.removeAt(same)
            }
            val at = beam.indexOfFirst { it.cost > path.cost }.let { if (it < 0) beam.size else it }
            if (at >= BEAM) return
            beam.add(at, path)
            if (beam.size > BEAM) beam.removeAt(BEAM)
        }

        for (pos in 0 until n) {
            if (best[pos].isEmpty()) continue
            for (span in spansFrom(pos, edges, WORDS_PER_SPAN)) {
                for (match in span.matches) for (prev in best[pos]) {
                    val reading = if (prev.reading.isEmpty()) match.reading else "${prev.reading}'${match.reading}"
                    push(span.end, Path(prev.cost + match.cost, prev.text + match.word, reading, prev.words + 1))
                }
            }
            // Symbols that cannot be read as any word stay as they are, so nothing typed is ever lost.
            for (edge in edges[pos]) for (prev in best[pos]) {
                push(edge.end, Path(prev.cost + UNREADABLE_COST, prev.text + raw.substring(pos, edge.end), "", prev.words + 1))
            }
        }
        return best[n]
    }

    /** Syllables that can start at [pos]. */
    private fun edgesFrom(raw: String, pos: Int, marksTones: Boolean): List<Edge> {
        val out = ArrayList<Edge>(2)
        var end = pos
        while (end < raw.length && raw.substring(pos, end + 1) in basePrefixes) {
            end++
            val base = raw.substring(pos, end)
            val tone = raw.getOrNull(end)?.takeIf { ZhuyinSymbols.isTone(it) }
            // The tone of the last syllable may simply not be typed yet
            val otherToneCost = if (marksTones && end < raw.length) MARKED_TONE_COST else UNMARKED_TONE_COST
            val complete = end == raw.length || tone != null || raw.substring(pos, end + 1) !in basePrefixes
            if (complete) {
                out.add(Edge(if (tone != null) end + 1 else end, Pattern(base, tone, allowPrefix = true, otherToneCost), 0))
            } else if (base in bases) {
                // Could also be two syllables: ㄒㄧㄢ is 先 but also 西安
                out.add(Edge(end, Pattern(base, null, allowPrefix = false, otherToneCost), SPLIT_COST))
            }
        }
        // A stray tone mark
        if (out.isEmpty()) out.add(Edge(pos + 1, Pattern(raw.substring(pos, pos + 1), null, false, 0), 0))
        return out
    }

    private fun spansFrom(start: Int, edges: Array<List<Edge>>, limit: Int): List<Span> {
        val spans = ArrayList<Span>()
        val patterns = ArrayList<ShortArray>(MAX_SYLLABLES)
        fun extend(pos: Int, key: Long, edgeCost: Int) {
            if (pos >= edges.size || patterns.size == MAX_SYLLABLES) return
            for (edge in edges[pos]) {
                val first = edge.pattern.base[0]
                if (!ZhuyinSymbols.isLetter(first)) continue
                patterns.add(costsOf(edge.pattern))
                val nextKey = ZhuyinDictionary.appendToKey(key, first)
                val cost = edgeCost + edge.cost
                val matches = lookup(nextKey, patterns, cost, limit)
                if (matches.isNotEmpty()) spans.add(Span(edge.end, patterns.size, matches))
                extend(edge.end, nextKey, cost)
                patterns.removeAt(patterns.lastIndex)
            }
        }
        extend(start, 0L, 0)
        return spans
    }

    private fun costsOf(pattern: Pattern): ShortArray = patternCosts.getOrPut(pattern) {
        val prefixCost = when {
            pattern.base !in bases -> 0 // ㄋ can only be an abbreviation
            pattern.base.length == 1 && ZhuyinSymbols.isInitial(pattern.base[0]) -> SHORT_PREFIX_COST // ㄕ: 是, or 說
            else -> PREFIX_COST
        }
        ShortArray(dict.syllables.size) { id ->
            val syllable = dict.syllables[id]
            val tone = syllable.last().takeIf { ZhuyinSymbols.isTone(it) }
            val base = if (tone != null) syllable.dropLast(1) else syllable
            val toneCost = if (pattern.tone == null && tone != null) pattern.otherToneCost else 0
            when {
                pattern.tone != null && pattern.tone != tone -> NO_MATCH
                base == pattern.base -> toneCost.toShort()
                pattern.allowPrefix && base.startsWith(pattern.base) -> prefixCost.toShort()
                else -> NO_MATCH
            }
        }
    }

    /** The [limit] cheapest words of a group that match [patterns], without duplicates. */
    private fun lookup(key: Long, patterns: List<ShortArray>, extraCost: Int, limit: Int): List<Match> {
        fun patternCost(syllableAt: (Int) -> Int): Int {
            var sum = 0
            for (i in patterns.indices) {
                val c = patterns[i][syllableAt(i)]
                if (c == NO_MATCH) return -1
                sum += c
            }
            return sum
        }

        val user = userWords[key].orEmpty().mapNotNull { u ->
            val c = patternCost { u.syllableIds[it] }
            if (c < 0) null else Match(u.word, u.reading, (u.dictCost - u.bonus).coerceAtLeast(0) + c + extraCost, c)
        }
        // (cost, entry) pairs packed into longs. Entries come cheapest first, so once there are enough
        // matches, an entry that costs more than the worst of them without its pattern cost ends the search.
        val wanted = limit + user.size + demoted.size.coerceAtMost(8)
        var found = LongArray(64)
        var count = 0
        var cheap = 0
        var worst = 0
        for (e in dict.group(key)) {
            val base = dict.cost(e)
            if (cheap >= wanted && base > worst) break
            val c = patternCost { dict.syllableId(e, it) }
            if (c < 0) continue
            if (count == found.size) found = found.copyOf(count * 2)
            found[count++] = ((base + c).toLong() shl 32) or e.toLong()
            if (cheap < wanted) {
                cheap++
                worst = maxOf(worst, base + c)
            }
        }
        found.sort(0, count)

        val out = ArrayList<Match>(minOf(count, wanted) + user.size)
        out.addAll(user)
        val seen = user.mapTo(HashSet()) { it.word }
        for (i in 0 until count) {
            if (out.size >= wanted + user.size) break
            val e = found[i].toInt()
            val cost = (found[i] shr 32).toInt()
            val word = dict.word(e)
            if (!seen.add(word)) continue
            val demotion = if (word in demoted) DEMOTED_COST else 0
            out.add(Match(word, dict.reading(e), cost + demotion + extraCost, cost - dict.cost(e)))
        }
        out.sortBy { it.cost }
        return if (out.size > limit) out.subList(0, limit) else out
    }

    private fun isEmoji(word: String): Boolean = !Character.isLetter(word.codePointAt(0))

    companion object {
        private const val BEAM = 5
        private const val WORDS_PER_SPAN = 4
        private const val EMOJI_POSITION = 4
        private const val NO_MATCH: Short = -1

        // Costs are in 1/1000 of a log10 unit, like the lexicon.
        private const val SPLIT_COST = 700
        private const val MARKED_TONE_COST = 800
        private const val UNMARKED_TONE_COST = 150
        private const val PREFIX_COST = 1500
        private const val SHORT_PREFIX_COST = 600
        private const val DEMOTED_COST = 3000
        private const val UNREADABLE_COST = 20_000
        private const val NEW_WORD_COST = 5500
        private const val MAX_BONUS = 2200

        /** First pick is worth about 4x in probability; later picks add less and less. */
        fun nextBonus(bonus: Int): Int = bonus + (MAX_BONUS - bonus) * 3 / 10
    }
}
