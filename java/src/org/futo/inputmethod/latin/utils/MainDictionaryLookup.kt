package org.futo.inputmethod.latin.utils

/**
 * Lets code without access to the dictionaries (such as static suggestion helpers) ask how
 * common a word is. The keyboard sets [frequency] when it starts.
 */
object MainDictionaryLookup {
    /** Main dictionary frequency of a word, 0 to 255; 0 if unknown. */
    @Volatile
    @JvmStatic
    var frequency: (String) -> Int = { 0 }

    @JvmStatic
    fun frequencyOf(word: String): Int = try { frequency(word) } catch (e: Exception) { 0 }
}
