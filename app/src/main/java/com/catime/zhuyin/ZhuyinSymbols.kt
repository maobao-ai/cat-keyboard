package com.catime.zhuyin

/** Zhuyin (Bopomofo) symbol helpers. First tone has no mark, as in everyday writing. */
object ZhuyinSymbols {
    const val TONES = "ˊˇˋ˙"

    private val SYLLABLE = Regex("[ㄅ-ㄩ]{1,3}[$TONES]?")

    fun isLetter(c: Char): Boolean = c in 'ㄅ'..'ㄩ'

    fun isInitial(c: Char): Boolean = c in 'ㄅ'..'ㄙ'

    fun isTone(c: Char): Boolean = c in TONES

    fun isSyllable(s: String): Boolean = SYLLABLE.matches(s)

    /**
     * Appends a typed symbol. A second tone mark replaces the first one, so a wrong tone
     * is fixed by simply pressing the right one.
     */
    fun append(raw: CharSequence, symbol: Char): String {
        val base = if (isTone(symbol) && raw.isNotEmpty() && isTone(raw.last())) raw.dropLast(1) else raw
        return "$base$symbol"
    }
}
