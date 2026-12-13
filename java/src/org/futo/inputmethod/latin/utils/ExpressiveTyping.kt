package org.futo.inputmethod.latin.utils

import java.util.Locale

/**
 * How people actually text: stretched words ("heyyyy", "sooo"), short forms ("u", "wtvr",
 * "stfu") and words typed together when a thumb hits a key next to the spacebar
 * ("thatnwhy"). Autocorrect should leave the first two alone and split the third.
 */
object ExpressiveTyping {
    /**
     * True for a word with the same letter three or more times in a row, like "heyyyy",
     * "babeeee" or "hmmm". People stretch words on purpose; no English word does this.
     */
    @JvmStatic
    fun isStretched(word: String): Boolean {
        var run = 1
        for (i in 1 until word.length) {
            val c = word[i]
            run = if (c.isLetter() && c.lowercaseChar() == word[i - 1].lowercaseChar()) run + 1 else 1
            if (run >= 3) return true
        }
        return false
    }

    /** Common texting short forms and slang that are not in the dictionary. */
    private val textingWords: Set<String> = """
        u ur urs r y n k kk kkk ok okk okie okies okay okayy ohk ohkk oki
        pls plz plss plzz pliz thx thnx thanx tnx tq ty tysm tyvm np yw
        wtvr wtv whatevs whtvr stfu stfup lol lool lmao lmfao rofl roflmao omg omfg wtf wth
        idk idc idgaf ikr imo imho tbh ngl brb btw gtg g2g ttyl ttys nvm smh fr frfr frr fs
        bc bcz bcoz cuz coz cos cus bruh bro broo sis fam dude gurl gal ppl
        gonna wanna gotta lemme gimme dunno kinda sorta ya yaa yah yea yeh yep yup yuh nah naa nope
        hmm hm umm um uh uhh uhm ohh ohhh oof ugh aww awww yay yayy woah whoa haha hahaha hehe lmk
        sup wassup wazzup wbu hbu wyd hru hyd gm gn gnight tc dm dms irl asap fyi jk ily ilysm
        luv tho thru tmrw tmr tom tmw tdy rn atm afaik iirc istg ong fomo goat slay vibe vibes
        bday bf gf bff bffs pic pics vid vids txt msg msgs pm abt bout cya cu ttyl8r
        ig idek iykyk nm nbd ofc obv obvs prolly probs def deffo totes srsly srs sry soz
        """.trim().split(Regex("\\s+")).toHashSet()

    /** True for a texting short form such as "u", "wtvr" or "stfu", in any capitalization. */
    @JvmStatic
    fun isTextingWord(word: String): Boolean = word.lowercase(Locale.ROOT) in textingWords

    /** Keys just above the spacebar; a fast thumb often hits one instead of space. */
    private const val NEAR_SPACE_KEYS = "cvbnm"

    /**
     * Splits [typed] into two words if it looks like two words typed together: either a key
     * above the spacebar was hit instead of space ("thatnwhy" -> "that why"), or the space was
     * missed ("thatwhy" -> "that why"). [frequency] gives a word's dictionary frequency
     * (0 to 255, 0 if unknown). Both parts must be common words, so Telugu, Tamil or Hindi words
     * in English letters ("amma", "manam") are not split into rare English pieces. A one-letter
     * part must be "a" or "i" and come first. Returns null if there is no convincing split.
     * Capitalization follows [typed], and "i" becomes "I".
     */
    @JvmStatic
    fun splitRunTogether(typed: String, frequency: (String) -> Int): String? {
        if (typed.length < 4 || !typed.all { it.isLetter() }) return null
        val lower = typed.lowercase(Locale.ROOT)

        var best: String? = null
        var bestScore = 0
        fun consider(left: String, right: String, bonus: Int) {
            if (right.length == 1) return
            val l = partScore(left, frequency)
            val r = partScore(right, frequency)
            if (l == 0 || r == 0) return
            val score = minOf(l, r) + bonus
            if (score > bestScore) {
                bestScore = score
                best = "$left $right"
            }
        }
        // A key above the spacebar instead of space.
        for (i in 1 until lower.length - 1) {
            if (lower[i] !in NEAR_SPACE_KEYS) continue
            // "imnot" is "I'm not", not "i not".
            if (i == 1 && lower.startsWith("im")) continue
            consider(lower.substring(0, i), lower.substring(i + 1), 30)
        }
        // A missed space. Both parts need three letters or more, or this splits too eagerly.
        for (i in 3..lower.length - 3) {
            consider(lower.substring(0, i), lower.substring(i), 0)
        }
        var split = best ?: return null
        if (split.startsWith("i ")) split = "I" + split.substring(1)
        return when {
            typed.all { it.isUpperCase() } -> split.uppercase(Locale.ROOT)
            typed[0].isUpperCase() -> split.replaceFirstChar { it.titlecase(Locale.ROOT) }
            else -> split
        }
    }

    private fun partScore(part: String, frequency: (String) -> Int): Int {
        if (part.length == 1) return if (part == "a" || part == "i") 200 else 0
        val f = maxOf(frequency(part), frequency(part.replaceFirstChar { it.titlecase(Locale.ROOT) }))
        val needed = if (part.length == 2) 120 else 100
        return if (f >= needed) f else 0
    }
}
