package com.resq.sos.domain.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class KeywordMatcherTest {

    private val matcher = KeywordMatcher()

    @Test
    fun `matches the english phrase inside a sentence`() {
        val hit = matcher.match("please help me now")
        assertNotNull(hit)
        assertEquals("help me", hit!!.phrase)
        assertEquals(KeywordMatcher.Strength.EXACT, hit.strength)
    }

    @Test
    fun `matches shouting a single word`() {
        val hit = matcher.match("HELP!")
        assertNotNull(hit)
        assertEquals("help", hit!!.phrase)
        assertEquals(KeywordMatcher.Strength.SINGLE_WORD, hit.strength)
    }

    @Test
    fun `matches transliterated hindi`() {
        assertEquals("bachao", matcher.match("koi bachao mujhe")?.phrase)
    }

    @Test
    fun `matches devanagari`() {
        assertNotNull(matcher.match("कोई मुझे बचाओ"))
    }

    @Test
    fun `matches a one edit variation of a long word`() {
        assertNotNull(matcher.match("madaad karo"))
    }

    @Test
    fun `ignores benign sentences containing similar words`() {
        assertNull(matcher.match("helping hand with homework"))
        assertNull(matcher.match("she helped me yesterday"))
        assertNull(matcher.match("the helpful shop"))
    }

    @Test
    fun `ignores silence and punctuation`() {
        assertNull(matcher.match("   "))
        assertNull(matcher.match("..."))
        assertNull(matcher.match(""))
    }

    @Test
    fun `levenshtein distance is correct`() {
        assertEquals(0, KeywordMatcher.levenshtein("help", "help"))
        assertEquals(1, KeywordMatcher.levenshtein("help", "hellp"))
        assertEquals(2, KeywordMatcher.levenshtein("help", "helped"))
    }
}
