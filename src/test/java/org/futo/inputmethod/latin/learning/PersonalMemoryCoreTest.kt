package org.futo.inputmethod.latin.learning

import org.futo.inputmethod.latin.learning.PersonalMemoryCore.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalMemoryCoreTest {
    private fun write(m: PersonalMemoryCore, sentence: String, times: Int = 1, at: Long = 0) {
        repeat(times) {
            var prev: String? = null
            sentence.split(" ").forEach { w ->
                m.learn(prev, w, at)
                prev = w
            }
        }
    }

    @Test fun `counts words and pairs in any language, case insensitive`() {
        val m = PersonalMemoryCore()
        write(m, "em chestunnav ra", times = 2)
        write(m, "Enna panra")
        assertEquals(2, m.unigram("Chestunnav"))
        assertEquals(2, m.bigram("EM", "chestunnav"))
        assertEquals(1, m.bigram("enna", "panra"))
        assertEquals(0, m.bigram("ra", "em"))           // a new sentence each time
        assertEquals(0, m.bigram(null, "em"))
    }

    @Test fun `numbers and links are not remembered`() {
        val m = PersonalMemoryCore()
        m.learn(null, "1990", 0)
        m.learn(null, "www.x.com", 0)
        assertEquals(0, m.wordCount)
    }

    @Test fun `a word written often is kept`() {
        val m = PersonalMemoryCore()
        write(m, "chestunnav", times = PersonalMemoryCore.KNOWN_AFTER)
        assertTrue(m.isPersonalWord("chestunnav"))
        assertEquals(Decision.KeepTyped,
            m.decide("em", "chestunnav", listOf("chestnut"), true, false))
    }

    @Test fun `a new word is left to the keyboard`() {
        val m = PersonalMemoryCore()
        assertEquals(Decision.NoChange, m.decide("em", "chestunav", listOf("chestnut"), true, false))
        assertEquals(Decision.NoChange, m.decide("em", "chestunav", listOf("chestnut"), false, false))
    }

    @Test fun `the context picks the correction`() {
        val m = PersonalMemoryCore()
        write(m, "em chestunnav", times = 2)
        // "chestunav" would become "chestnut", but the user writes "chestunnav" after "em".
        assertEquals(Decision.UseCandidate(1),
            m.decide("em", "chestunav", listOf("chestnut", "chestunnav"), true, false))
    }

    @Test fun `a familiar phrase turns on a correction the keyboard would not make`() {
        val m = PersonalMemoryCore()
        write(m, "em chestunnav", times = 2)
        assertEquals(Decision.UseCandidate(0),
            m.decide("em", "chestunav", listOf("chestunnav", "chestnut"), false, false))
    }

    @Test fun `a correctly spelled word is not changed by context`() {
        val m = PersonalMemoryCore()
        write(m, "see you", times = 3)
        assertEquals(Decision.NoChange, m.decide("see", "yuo", listOf("you"), false, true))
    }

    @Test fun `context must be seen more than once and beat the typed word`() {
        val m = PersonalMemoryCore()
        write(m, "em chestunnav")
        assertEquals(Decision.NoChange,
            m.decide("em", "chestunav", listOf("chestunnav"), false, false))
        val n = PersonalMemoryCore()
        write(n, "em chestunnav", times = 2)
        write(n, "em chesta", times = 3)
        assertEquals("the typed word is more usual here", Decision.NoChange,
            n.decide("em", "chesta", listOf("chestunnav"), false, false))
    }

    @Test fun `a personal word is still corrected when the context clearly wants it`() {
        val m = PersonalMemoryCore()
        write(m, "ra", times = 3)
        write(m, "how are", times = 3)
        assertEquals(Decision.NoChange, m.decide("how", "ra", listOf("are"), true, false))
    }

    @Test fun `a word you write often beats one you never write`() {
        val m = PersonalMemoryCore()
        write(m, "that's", times = 3)
        // "tgats": "that'd" is the keyboard's pick, but the user writes "that's".
        assertEquals(Decision.UseCandidate(1),
            m.decide(null, "tgats", listOf("that'd", "that's"), true, false))
        // Not when the user also writes the first one.
        write(m, "that'd")
        assertEquals(Decision.NoChange,
            m.decide(null, "tgats", listOf("that'd", "that's"), true, false))
    }

    @Test fun `a habitual word must be as close to what was typed`() {
        val m = PersonalMemoryCore()
        write(m, "thanks", times = 3)
        assertEquals(Decision.NoChange, m.decide(null, "tgat", listOf("that", "thanks"), true, false))
    }

    @Test fun `the next word fixes a wrong autocorrection`() {
        val m = PersonalMemoryCore()
        write(m, "that's why", times = 2)
        assertEquals(1, m.revisePrevious("tgats", "that'd", listOf("that'd", "that's"), "why", false))
    }

    @Test fun `the next word fixes a word left uncorrected`() {
        val m = PersonalMemoryCore()
        write(m, "em chestunnav ra", times = 2)
        assertEquals(0, m.revisePrevious("chestunav", "chestunav", listOf("chestunnav"), "ra", false))
    }

    @Test fun `no fix without a familiar phrase`() {
        val m = PersonalMemoryCore()
        write(m, "that's why")                      // only once
        assertEquals(-1, m.revisePrevious("tgats", "that'd", listOf("that'd", "that's"), "why", false))
        assertEquals(-1, PersonalMemoryCore().revisePrevious("tgats", "that'd", listOf("that's"), "why", false))
    }

    @Test fun `a correctly spelled word is never changed`() {
        val m = PersonalMemoryCore()
        write(m, "they said", times = 5)
        assertEquals(-1, m.revisePrevious("the", "the", listOf("they"), "said", true))
    }

    @Test fun `the committed word already fits`() {
        val m = PersonalMemoryCore()
        write(m, "that's why", times = 2)
        write(m, "that'd why", times = 3)
        assertEquals(-1, m.revisePrevious("tgats", "that'd", listOf("that'd", "that's"), "why", false))
    }

    @Test fun `only plausible typos replace the word`() {
        val m = PersonalMemoryCore()
        write(m, "because why", times = 3)
        assertEquals(-1, m.revisePrevious("tgats", "that'd", listOf("because"), "why", false))
    }

    @Test fun `a word you use in this phrase is kept`() {
        val m = PersonalMemoryCore()
        write(m, "ra why", times = 3)
        write(m, "are why", times = 5)
        assertEquals(-1, m.revisePrevious("ra", "ra", listOf("are"), "why", false))
    }

    @Test fun `unlearn only takes back recent counts`() {
        val m = PersonalMemoryCore()
        m.learn("em", "chestnut", 0)
        m.unlearn("em", "chestnut", 1_000)
        assertEquals(0, m.unigram("chestnut"))
        assertEquals(0, m.bigram("em", "chestnut"))
        m.learn(null, "old", 0)
        m.unlearn(null, "old", PersonalMemoryCore.UNLEARN_WINDOW_MILLIS + 1)
        assertEquals(1, m.unigram("old"))
    }

    @Test fun `save and load adds counts`() {
        val a = PersonalMemoryCore()
        write(a, "em chestunnav", times = 2)
        val b = PersonalMemoryCore()
        write(b, "em chestunnav")
        b.mergeJson(a.toJson())
        assertEquals(3, b.bigram("em", "chestunnav"))
        b.mergeJson("not json")
        assertEquals(3, b.unigram("em"))
    }

    @Test fun `memory is capped`() {
        val m = PersonalMemoryCore()
        write(m, "keep", times = 5)
        for (i in 0 until PersonalMemoryCore.MAX_WORDS + PersonalMemoryCore.MAX_WORDS / 10 + 1) {
            m.learn(null, "w" + Integer.toString(i, 26).map { 'a' + Character.digit(it, 26) }.joinToString(""), i.toLong())
        }
        assertTrue(m.wordCount <= PersonalMemoryCore.MAX_WORDS + PersonalMemoryCore.MAX_WORDS / 10)
        assertTrue("frequent words survive", m.isPersonalWord("keep"))
        m.clear()
        assertFalse(m.isPersonalWord("keep"))
    }
}
