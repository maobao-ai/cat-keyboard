package com.catime.zhuyin

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs against the lexicon that ships in the app. */
class ZhuyinDecoderTest {

    private val decoder = ZhuyinDecoder(dictionary)

    private fun top(raw: String) = decoder.query(raw).first().text

    private fun texts(raw: String) = decoder.query(raw).map { it.text }

    @Test
    fun convertsSentencesWithTones() {
        assertEquals("你好", top("ㄋㄧˇㄏㄠˇ"))
        assertEquals("我要喝奶茶", top("ㄨㄛˇㄧㄠˋㄏㄜㄋㄞˇㄔㄚˊ"))
        assertEquals("他是我的朋友", top("ㄊㄚㄕˋㄨㄛˇㄉㄜ˙ㄆㄥˊㄧㄡˇ"))
        assertEquals("我們一起去吃飯吧", top("ㄨㄛˇㄇㄣ˙ㄧˋㄑㄧˇㄑㄩˋㄔㄈㄢˋㄅㄚ˙"))
    }

    @Test
    fun convertsSentencesWithoutTones() {
        assertEquals("你好", top("ㄋㄧㄏㄠ"))
        assertEquals("今天天氣很好", top("ㄐㄧㄣㄊㄧㄢㄊㄧㄢㄑㄧㄏㄣㄏㄠ"))
        assertEquals("明天幾點見面", top("ㄇㄧㄥㄊㄧㄢㄐㄧㄉㄧㄢㄐㄧㄢㄇㄧㄢ"))
    }

    @Test
    fun expandsAbbreviations() {
        assertEquals("你好", top("ㄋㄏ"))
        assertEquals("什麼", top("ㄕㄇ"))
        assertEquals("對不起", top("ㄉㄅㄑ"))
        assertEquals("輸入法", top("ㄕㄖㄈ"))
    }

    @Test
    fun splitsAmbiguousSyllables() {
        val candidates = texts("ㄒㄧㄢ")
        assertTrue("先" in candidates)
        assertTrue("西安" in candidates)
    }

    @Test
    fun toneMarksNarrowTheResult() {
        val candidates = decoder.query("ㄇㄚˇ").filter { it.consumedLen == 3 && !it.isEmoji }
        assertTrue(candidates.any { it.text == "馬" })
        assertTrue(candidates.none { it.text == "媽" || it.text == "罵" })
    }

    @Test
    fun offersWordsForTheBeginningOfTheInput() {
        val candidates = decoder.query("ㄐㄧㄣㄊㄧㄢㄊㄧㄢㄑㄧˋ")
        assertEquals(6, candidates.first { it.text == "今天" }.consumedLen)
        assertEquals(3, candidates.first { it.text == "金" }.consumedLen)
    }

    @Test
    fun keepsBareSymbolsWithinReach() {
        assertTrue(texts("ㄏㄏ").indexOf("ㄏㄏ") in 1..5)
        assertTrue(texts("ㄎ").indexOf("ㄎ") in 1..5)
    }

    @Test
    fun anyInputProducesACandidateForAllOfIt() {
        val symbols = ('ㄅ'..'ㄩ') + ZhuyinSymbols.TONES.toList()
        for (a in symbols) for (b in symbols) for (raw in listOf("$a", "$a$b", "ㄋㄧˇ$a$b")) {
            val first = decoder.query(raw).firstOrNull()
            assertEquals("no whole candidate for $raw", raw.length, first?.consumedLen)
        }
    }

    @Test
    fun candidateReadingsMatchTheirSyllables() {
        for (candidate in decoder.query("ㄨㄛˇㄧㄠˋㄏㄜㄋㄞˇㄔㄚˊ").filter { it.reading.isNotEmpty() }) {
            assertTrue(candidate.reading, candidate.reading.split('\'').all(ZhuyinSymbols::isSyllable))
        }
        assertEquals("ㄋㄧˇ'ㄏㄠˇ", decoder.query("ㄋㄏ").first().reading)
    }

    @Test
    fun aPickedWordMovesToTheTop() {
        assertNotEquals("事", top("ㄕˋ"))
        repeat(3) { decoder.learn("ㄕˋ", "事") }
        assertEquals("事", top("ㄕˋ"))
    }

    @Test
    fun learnsNewPhrasesAndForgetsThem() {
        assertFalse("橘喵" in texts("ㄐㄩˊㄇㄧㄠ"))
        repeat(2) { decoder.learn("ㄐㄩˊ'ㄇㄧㄠ", "橘喵") }
        assertEquals("橘喵", top("ㄐㄩˊㄇㄧㄠ"))
        assertTrue("橘喵" in texts("ㄐㄇ").take(20))
        decoder.forget("橘喵")
        assertFalse("橘喵" in texts("ㄐㄩˊㄇㄧㄠ"))
    }

    @Test
    fun aForgottenWordDropsBehindItsHomophones() {
        assertEquals("你好", top("ㄋㄧˇㄏㄠˇ"))
        decoder.forget("你好")
        assertEquals("妳好", top("ㄋㄧˇㄏㄠˇ"))
    }

    @Test
    fun malformedUserEntriesAreIgnored() {
        decoder.setUserLexicon(
            listOf(
                ZhuyinDecoder.UserEntry("", "空", 500),
                ZhuyinDecoder.UserEntry("ㄅㄅㄅ", "壞", 500),
                ZhuyinDecoder.UserEntry("ni'hao", "你好", 500)
            ),
            emptySet()
        )
        assertEquals("你好", top("ㄋㄧˇㄏㄠˇ"))
    }

    @Test
    fun aSecondToneReplacesTheFirst() {
        assertEquals("ㄇㄚˋ", ZhuyinSymbols.append("ㄇㄚˇ", 'ˋ'))
        assertEquals("ㄇㄚˇㄇ", ZhuyinSymbols.append("ㄇㄚˇ", 'ㄇ'))
        assertEquals("ㄇ", ZhuyinSymbols.append("", 'ㄇ'))
    }

    companion object {
        private val dictionary = ZhuyinDictionary(File("src/main/assets/zhuyin_dict.bin").readBytes())
    }
}
