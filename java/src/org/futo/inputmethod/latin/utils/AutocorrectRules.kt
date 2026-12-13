package org.futo.inputmethod.latin.utils

import java.util.Locale

/** Small rules that stop autocorrect from making changes people do not want. */
object AutocorrectRules {
    /**
     * True if autocorrecting [typed] to [correction] would only capitalise a single lowercase
     * letter, such as "u" to "U" or "r" to "R". People write "u" and "r" on purpose when
     * texting. "i" to "I" is still allowed, since that is almost always wanted in English.
     * Capitals at the start of a sentence come from auto-capitalisation, not from this.
     */
    @JvmStatic
    fun isUnwantedCaseChange(typed: String?, correction: String?): Boolean {
        if (typed == null || correction == null) return false
        if (typed.codePointCount(0, typed.length) != 1) return false
        val c = typed.codePointAt(0)
        if (!Character.isLetter(c) || !Character.isLowerCase(c)) return false
        if (typed == "i") return false
        return correction != typed && correction.lowercase(Locale.ROOT) == typed.lowercase(Locale.ROOT)
    }
}
