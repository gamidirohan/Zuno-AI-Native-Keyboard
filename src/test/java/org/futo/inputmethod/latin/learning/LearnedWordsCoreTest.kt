package org.futo.inputmethod.latin.learning

import org.junit.Assert.*
import org.junit.Test

class LearnedWordsCoreTest {
    @Test fun `new word is not kept`() {
        assertFalse(LearnedWordsCore().isKept("vastanu"))
    }

    @Test fun `one rejection stops autocorrect, case insensitive`() {
        val c = LearnedWordsCore()
        val r = c.recordRejection("vastanu", 1000)!!
        assertEquals(1, r.entry.rejections)
        assertFalse(r.shouldSaveToDictionary)
        assertTrue(c.isKept("vastanu"))
        assertTrue(c.isKept("Vastanu"))
        assertTrue(c.isKept("VASTANU"))
        assertFalse(c.isKept("vastan"))
    }

    @Test fun `second rejection asks to save to dictionary exactly once`() {
        val c = LearnedWordsCore()
        assertFalse(c.recordRejection("kya", 1)!!.shouldSaveToDictionary)
        assertTrue(c.recordRejection("Kya", 2)!!.shouldSaveToDictionary)
        assertFalse(c.recordRejection("kya", 3)!!.shouldSaveToDictionary)
        assertEquals(3, c.get("KYA")!!.rejections)
        assertEquals("kya", c.get("kya")!!.word)  // latest capitalization
    }

    @Test fun `non words are ignored`() {
        val c = LearnedWordsCore()
        for (w in listOf("", " ", "1", "?", "abc123", "www.x.com", "hi there", "1990", "ok!", "-ab", "ab-", "'ab")) {
            assertNull("should ignore '$w'", c.recordRejection(w, 1))
        }
        assertNotNull(c.recordRejection("don't", 1))
        assertNotNull(c.recordRejection("ek-do", 1))
        assertNotNull(c.recordRejection("  panra  ", 1))
        assertTrue(c.isKept("panra"))
        assertNotNull(c.recordRejection("నేను", 1))   // Telugu, ends in a vowel sign
        assertNotNull(c.recordRejection("नमस्ते", 1))  // Hindi, with a virama
        assertNotNull(c.recordRejection("என்ன", 1))    // Tamil
        assertNull(c.recordRejection("\u0947ab", 1))   // cannot start with a vowel sign
        assertNotNull(c.recordRejection("u", 1))       // texting "u" can be kept
        assertTrue(c.isKept("u"))
    }

    @Test fun `deleting the latest autocorrection and retyping the word rejects it`() {
        val c = LearnedWordsCore()
        c.onAutocorrected("enna", "Emma", 10_000)
        assertFalse(c.onWordDeleted("Emma", 12_000))
        assertFalse("not yet", c.isKept("enna"))
        val r = c.onWordCommitted("enna", 14_000)!!
        assertEquals("enna", r.rejection!!.entry.word)
        assertNull(r.correction)
        assertTrue(c.isKept("enna"))
    }

    @Test fun `deleting an autocorrection and typing something else is not a rejection`() {
        val c = LearnedWordsCore()
        c.onAutocorrected("helo", "hello", 0)
        c.onWordDeleted("hello", 100)
        assertNull(c.onWordCommitted("hi", 200)?.rejection)
        assertFalse(c.isKept("helo"))
    }

    @Test fun `rewriting a sentence does not reject earlier autocorrections`() {
        val c = LearnedWordsCore()
        c.onWordCommitted("hello", 0)
        c.onAutocorrected("helo", "hello", 0)
        c.onWordCommitted("world", 100)          // a later word: "hello" is settled
        c.onWordDeleted("world", 200)
        c.onWordDeleted("hello", 300)
        assertNull(c.onWordCommitted("helo", 400)?.rejection)
        assertFalse(c.isKept("helo"))
    }

    @Test fun `deleting after the window does nothing`() {
        val c = LearnedWordsCore()
        c.onAutocorrected("enna", "Emma", 0)
        c.onWordDeleted("Emma", LearnedWordsCore.DELETE_WINDOW_MILLIS + 1)
        assertNull(c.onWordCommitted("enna", LearnedWordsCore.DELETE_WINDOW_MILLIS + 2)?.rejection)
    }

    @Test fun `only the most recent autocorrection is tracked`() {
        val c = LearnedWordsCore()
        c.onAutocorrected("nenu", "menu", 0)
        c.onAutocorrected("enna", "Emma", 100)
        c.onWordDeleted("menu", 200)
        assertNull(c.onWordCommitted("nenu", 250)?.rejection)
        c.onAutocorrected("enna", "Emma", 300)
        c.onWordDeleted("Emma", 400)
        assertNotNull(c.onWordCommitted("enna", 500)?.rejection)
    }

    @Test fun `undo counts at once`() {
        val c = LearnedWordsCore()
        c.onAutocorrected("vastanu", "vastness", 0)
        assertNotNull(c.onAutocorrectReverted("vastanu", 10))
        assertTrue(c.isKept("vastanu"))
    }

    @Test fun `undo is taken back if the user then fixes the word`() {
        val c = LearnedWordsCore()
        c.onAutocorrectReverted("helo", 10)
        assertTrue(c.isKept("helo"))
        assertTrue(c.onWordDeleted("hel", 20))   // backspaced into the restored word
        assertFalse(c.isKept("helo"))
        assertNull(c.get("helo"))
    }

    @Test fun `taking back an undo restores the earlier count`() {
        val c = LearnedWordsCore()
        c.recordRejection("ra", 1)
        c.onAutocorrectReverted("ra", 10)
        assertEquals(2, c.get("ra")!!.rejections)
        c.onWordDeleted("r", 20)
        assertEquals(1, c.get("ra")!!.rejections)
    }

    @Test fun `deleting only the punctuation after an undo keeps it`() {
        val c = LearnedWordsCore()
        c.onAutocorrectReverted("ra", 10)
        assertFalse(c.onWordDeleted("ra", 20))   // "ra," -> "ra": the word is untouched
        assertTrue(c.isKept("ra"))
    }

    @Test fun `an undo is final once the next word is typed`() {
        val c = LearnedWordsCore()
        c.onAutocorrectReverted("ra", 10)
        c.onWordCommitted("ikkada", 20)
        assertFalse(c.onWordDeleted("r", 30))
        assertTrue(c.isKept("ra"))
    }

    @Test fun `tapping the word as typed keeps it`() {
        val c = LearnedWordsCore()
        assertNotNull(c.onTypedWordPicked("cheppu", 10))
        assertTrue(c.isKept("cheppu"))
        assertNull("no double count", c.onWordCommitted("cheppu", 20)?.rejection)
        assertEquals(1, c.get("cheppu")!!.rejections)
    }

    @Test fun `nothing is learned when learning is off`() {
        val c = LearnedWordsCore()
        c.onAutocorrected("enna", "Emma", 0)
        c.onWordDeleted("Emma", 10)
        assertNull(c.onWordCommitted("enna", 20, learn = false))
        assertFalse(c.isKept("enna"))
    }

    @Test fun `clearing pending stops a double count after an undo`() {
        val c = LearnedWordsCore()
        c.onAutocorrected("enna", "Emma", 0)
        c.clearPendingAutocorrection()
        c.onWordDeleted("Emma", 10)
        assertNull(c.onWordCommitted("enna", 20)?.rejection)
    }

    @Test fun `json round trip and merge adds counts`() {
        val a = LearnedWordsCore()
        a.recordRejection("vastanu", 100)
        a.recordRejection("vastanu", 200)
        a.recordRejection("kya", 300)
        val json = a.toJson()

        val b = LearnedWordsCore()
        b.recordRejection("Vastanu", 400)   // recorded before the saved list loaded
        b.mergeJson(json)
        assertEquals(3, b.get("vastanu")!!.rejections)
        assertEquals("Vastanu", b.get("vastanu")!!.word)
        assertEquals(400, b.get("vastanu")!!.lastRejectedMillis)
        assertEquals(1, b.get("kya")!!.rejections)
        assertEquals(listOf("Vastanu", "kya"), b.all().map { it.word })
    }

    @Test fun `bad json is ignored`() {
        val c = LearnedWordsCore()
        c.recordRejection("kya", 1)
        c.mergeJson("not json")
        c.mergeJson("[{\"word\":\"1x\",\"rejections\":3,\"lastRejectedMillis\":1}]")
        assertEquals(listOf("kya"), c.all().map { it.word })
    }

    @Test fun `list is capped, oldest dropped`() {
        val c = LearnedWordsCore()
        for (i in 0 until LearnedWordsCore.MAX_WORDS + 20) {
            c.recordRejection("word" + ('a' + i % 26) + ('a' + i / 26 % 26) + ('a' + i / 676), i.toLong())
        }
        assertEquals(LearnedWordsCore.MAX_WORDS, c.all().size)
        assertFalse(c.isKept("wordaaa"))       // i = 0, oldest
        assertTrue(c.isKept(c.all().first().word))
    }

    @Test fun `remove and clear`() {
        val c = LearnedWordsCore()
        c.recordRejection("kya", 1)
        assertTrue(c.remove("KYA"))
        assertFalse(c.isKept("kya"))
        c.recordRejection("nenu", 2)
        c.onAutocorrected("x", "y", 3)
        c.clear()
        assertTrue(c.all().isEmpty())
        assertFalse(c.onWordDeleted("y", 4))
    }
}
