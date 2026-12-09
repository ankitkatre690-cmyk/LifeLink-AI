package com.resq.sos.domain.voice

/**
 * Matches the women-safety distress keyword in a speech-recogniser transcript.
 *
 * English and transliterated Hindi are both covered because Indian speech
 * recognisers usually return "bachao" for बचाओ in en-IN mode, while hi-IN mode
 * returns Devanagari — so normalisation keeps any Unicode letter.
 *
 * Fuzzy matching is deliberately conservative (length ≥ 5, edit distance ≤ 1) so
 * "helping" or "held me" cannot silently trigger a police alert.
 */
class KeywordMatcher(private val phrases: List<String> = DEFAULT_PHRASES) {

    enum class Strength { EXACT, FUZZY, SINGLE_WORD }

    data class Hit(val phrase: String, val strength: Strength, val transcript: String)

    private val compiled: List<Pair<String, List<String>>> =
        phrases.map { phrase -> phrase to tokenize(phrase) }.filter { it.second.isNotEmpty() }

    fun match(transcript: String): Hit? {
        val tokens = tokenize(transcript)
        if (tokens.isEmpty()) return null

        // exact phrase anywhere in the transcript
        for ((phrase, words) in compiled) {
            if (containsPhrase(tokens, words)) {
                val strength = if (words.size == 1) Strength.SINGLE_WORD else Strength.EXACT
                return Hit(phrase, strength, transcript)
            }
        }

        // one-edit tolerance for longer words ("banchao", "helpp me")
        for ((phrase, words) in compiled) {
            if (words.size < 2) continue
            if (containsFuzzyPhrase(tokens, words)) return Hit(phrase, Strength.FUZZY, transcript)
        }
        return null
    }

    private fun containsPhrase(tokens: List<String>, words: List<String>): Boolean {
        if (words.size > tokens.size) return false
        for (start in 0..tokens.size - words.size) {
            var all = true
            for (offset in words.indices) {
                if (tokens[start + offset] != words[offset]) {
                    all = false
                    break
                }
            }
            if (all) return true
        }
        return false
    }

    private fun containsFuzzyPhrase(tokens: List<String>, words: List<String>): Boolean {
        if (words.size > tokens.size) return false
        for (start in 0..tokens.size - words.size) {
            var all = true
            for (offset in words.indices) {
                val expected = words[offset]
                val heard = tokens[start + offset]
                val tolerant = expected.length >= 5 && heard.length >= 5 && levenshtein(expected, heard) <= 1
                if (heard != expected && !tolerant) {
                    all = false
                    break
                }
            }
            if (all) return true
        }
        return false
    }

    companion object {
        val DEFAULT_PHRASES: List<String> = listOf(
            "help me",
            "save me",
            "bachao",
            "bachaao",
            "mujhe bachao",
            "madad karo",
            "madad",
            "help",
            "emergency",
            "police bulao",
            "बचाओ",
            "मुझे बचाओ",
            "मदद करो",
        )

        /** Lowercase, keep Unicode letters/digits, collapse whitespace. */
        fun tokenize(text: String): List<String> =
            text.lowercase()
                .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .split(' ')
                .filter { it.isNotEmpty() }

        fun levenshtein(a: String, b: String): Int {
            if (a == b) return 0
            if (a.isEmpty()) return b.length
            if (b.isEmpty()) return a.length
            var previous = IntArray(b.length + 1) { it }
            var current = IntArray(b.length + 1)
            for (i in 1..a.length) {
                current[0] = i
                for (j in 1..b.length) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
                }
                val swap = previous
                previous = current
                current = swap
            }
            return previous[b.length]
        }
    }
}
