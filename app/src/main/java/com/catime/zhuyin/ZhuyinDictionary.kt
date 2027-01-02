package com.catime.zhuyin

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Read-only Traditional Chinese lexicon with toned Zhuyin readings (assets/zhuyin_dict.bin,
 * see tools/build_zhuyin_dict.py for the format).
 *
 * All 177,000+ words live in a few flat arrays instead of one object per word, which keeps
 * loading fast and memory low. Words are grouped by the first symbol of each syllable and sorted
 * by cost inside a group. Every way to type a word (full, without tones, abbreviated) starts each
 * syllable with that symbol, so a single index serves all of them.
 */
class ZhuyinDictionary(bytes: ByteArray) {

    val syllables: Array<String>
    val size: Int

    private val syllableCounts: ByteArray
    private val textLengths: ByteArray
    private val costs: ShortArray
    private val syllableIds: ShortArray
    private val text: CharArray
    private val syllableStarts: IntArray
    private val textStarts: IntArray

    // Group i holds entries groupStarts[i] until groupStarts[i + 1]; groupKeys is ascending.
    private val groupKeys: LongArray
    private val groupStarts: IntArray

    init {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4).also { buf.get(it) }
        require(String(magic, Charsets.US_ASCII) == "CATZ" && buf.short.toInt() == 1) { "Not a Zhuyin dictionary" }
        val syllableTotal = buf.short.toInt() and 0xFFFF
        size = buf.int
        val idTotal = buf.int
        val charTotal = buf.int

        syllables = Array(syllableTotal) {
            String(CharArray(buf.get().toInt()) { buf.char })
        }
        syllableCounts = ByteArray(size).also { buf.get(it) }
        textLengths = ByteArray(size).also { buf.get(it) }
        costs = ShortArray(size).also { buf.asShortBuffer().get(it) }
        buf.position(buf.position() + size * 2)
        syllableIds = ShortArray(idTotal).also { buf.asShortBuffer().get(it) }
        buf.position(buf.position() + idTotal * 2)
        text = CharArray(charTotal).also { buf.asCharBuffer().get(it) }

        syllableStarts = IntArray(size)
        textStarts = IntArray(size)
        val keys = LongArray(size)
        val starts = IntArray(size + 1)
        var groups = 0
        var idPos = 0
        var textPos = 0
        for (e in 0 until size) {
            syllableStarts[e] = idPos
            textStarts[e] = textPos
            val count = syllableCounts[e].toInt()
            var key = 0L
            for (k in 0 until count) {
                key = appendToKey(key, syllables[syllableIds[idPos + k].toInt()][0])
            }
            if (groups == 0 || keys[groups - 1] != key) {
                keys[groups] = key
                starts[groups++] = e
            }
            idPos += count
            textPos += textLengths[e]
        }
        starts[groups] = size
        groupKeys = keys.copyOf(groups)
        groupStarts = starts.copyOf(groups + 1)
    }

    /** Entries whose syllables start with the symbols packed in [key], cheapest first. */
    fun group(key: Long): IntRange {
        val i = groupKeys.binarySearch(key)
        return if (i < 0) IntRange.EMPTY else groupStarts[i] until groupStarts[i + 1]
    }

    /** -1000 * log10(probability) */
    fun cost(entry: Int): Int = costs[entry].toInt() and 0xFFFF

    fun syllableId(entry: Int, index: Int): Int = syllableIds[syllableStarts[entry] + index].toInt()

    fun word(entry: Int): String = String(text, textStarts[entry], textLengths[entry].toInt())

    fun reading(entry: Int): String =
        (0 until syllableCounts[entry]).joinToString("'") { syllables[syllableId(entry, it)] }

    companion object {
        const val MAX_SYLLABLES = 6

        /** Packs the first symbol of one more syllable into a group key (6 bits per syllable). */
        fun appendToKey(key: Long, firstSymbol: Char): Long = (key shl 6) or (firstSymbol - 'ㄅ' + 1).toLong()
    }
}
