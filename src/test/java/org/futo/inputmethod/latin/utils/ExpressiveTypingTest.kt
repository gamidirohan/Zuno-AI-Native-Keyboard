package org.futo.inputmethod.latin.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressiveTypingTest {
    // Frequencies like the English dictionary's, 0 to 255.
    private val dictionary = mapOf(
        "that" to 192, "why" to 132, "is" to 200, "it" to 184, "the" to 222, "best" to 150,
        "how" to 180, "are" to 190, "you" to 210, "a" to 208, "I" to 230, "am" to 129,
        "in" to 210, "at" to 190, "th" to 10, "ok" to 0, "see" to 160, "can" to 170,
        "come" to 150, "now" to 170, "hat" to 90, "ion" to 30
    )
    private val frequency: (String) -> Int = { dictionary[it] ?: 0 }

    @Test fun `stretched words`() {
        for (w in listOf("heyyyy", "babeeee", "Helloooo", "wassupppp", "sooo", "hmmm", "NOOOO")) {
            assertTrue(w, ExpressiveTyping.isStretched(w))
        }
        for (w in listOf("hello", "coffee", "bookkeeper", "heyy", "a", "")) {
            assertFalse(w, ExpressiveTyping.isStretched(w))
        }
    }

    @Test fun `texting words`() {
        for (w in listOf("u", "wtvr", "STFU", "Lol", "idk", "tbh")) {
            assertTrue(w, ExpressiveTyping.isTextingWord(w))
        }
        assertFalse(ExpressiveTyping.isTextingWord("chestnut"))
    }

    @Test fun `a key above the spacebar instead of space is split`() {
        assertEquals("that why", ExpressiveTyping.splitRunTogether("thatnwhy", frequency))
        assertEquals("how are", ExpressiveTyping.splitRunTogether("howbare", frequency))
        assertEquals("That why", ExpressiveTyping.splitRunTogether("Thatnwhy", frequency))
    }

    @Test fun `a missed space is split`() {
        assertEquals("that why", ExpressiveTyping.splitRunTogether("thatwhy", frequency))
        assertEquals("see you", ExpressiveTyping.splitRunTogether("seeyou", frequency))
    }

    @Test fun `no split into rare or unknown pieces`() {
        assertNull(ExpressiveTyping.splitRunTogether("chestunnav", frequency))
        assertNull("manam is not man am", ExpressiveTyping.splitRunTogether("manam",
            mapOf("man" to 151, "am" to 129).let { m -> { w: String -> m[w] ?: 0 } }))
        assertNull("rare part", ExpressiveTyping.splitRunTogether("thmwhy", frequency))
        assertNull("one letter must be a or i", ExpressiveTyping.splitRunTogether("ucnwhy", frequency))
        assertNull("too short", ExpressiveTyping.splitRunTogether("isn", frequency))
        assertNull("not letters", ExpressiveTyping.splitRunTogether("that1why", frequency))
    }

    @Test fun `single letter words a and i`() {
        assertEquals("I am", ExpressiveTyping.splitRunTogether("inam", frequency))
        assertNull("I'm, not i", ExpressiveTyping.splitRunTogether("imnot", mapOf("not" to 179).let { m -> { w: String -> m[w] ?: 0 } }))
        assertNull("a single letter cannot come last", ExpressiveTyping.splitRunTogether("thatna", frequency))
    }
}
