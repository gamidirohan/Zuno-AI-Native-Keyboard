package org.futo.inputmethod.latin.learning

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

/**
 * A memory of how the user writes: which words they use and which word they put after which.
 * It does not care about language, so English, Telugu, Tamil or Hindi typed in English letters
 * are all just "your words". It learns from every word the moment it is committed, with no
 * model training, and is used to make autocorrect follow the user (see [decide]).
 *
 * Plain Kotlin so it can be tested on a JVM. Not thread-safe: [PersonalMemory] serialises access.
 */
class PersonalMemoryCore {
    private class Count(var count: Int, var lastMillis: Long)

    private val unigrams = HashMap<String, Count>()
    private val bigrams = HashMap<String, Count>()

    val wordCount: Int get() = unigrams.size
    val pairCount: Int get() = bigrams.size

    /** Records that the user wrote [word] after [prev] (null at the start of a sentence). */
    fun learn(prev: String?, word: String, nowMillis: Long) {
        val w = normalise(word) ?: return
        bump(unigrams, w, nowMillis)
        prev?.let { normalise(it) }?.let { p -> bump(bigrams, pairKey(p, w), nowMillis) }
        trimIfNeeded()
    }

    /**
     * Takes back one [learn] of [word] after [prev], for example when an autocorrection is
     * undone (the user did not write the corrected word) or a just-typed word is deleted.
     * Only counts recorded within [UNLEARN_WINDOW_MILLIS] are taken back, so deleting old text
     * to rewrite it does not erase what was learned.
     */
    fun unlearn(prev: String?, word: String, nowMillis: Long) {
        val w = normalise(word) ?: return
        drop(unigrams, w, nowMillis)
        val p = prev?.let { normalise(it) } ?: return
        drop(bigrams, pairKey(p, w), nowMillis)
    }

    fun unigram(word: String): Int = normalise(word)?.let { unigrams[it]?.count } ?: 0

    fun bigram(prev: String?, word: String): Int {
        val p = prev?.let { normalise(it) } ?: return 0
        val w = normalise(word) ?: return 0
        return bigrams[pairKey(p, w)]?.count ?: 0
    }

    /** True once the user has written [word] often enough that it is clearly theirs. */
    fun isPersonalWord(word: String): Boolean = unigram(word) >= KNOWN_AFTER

    sealed class Decision {
        /** Leave the suggestions as they are. */
        object NoChange : Decision()
        /** Do not autocorrect: the typed word is the user's own. */
        object KeepTyped : Decision()
        /** Autocorrect to the candidate at this index. */
        data class UseCandidate(val index: Int) : Decision()
    }

    /**
     * Decides how the user's own writing should change an autocorrection of [typed], which
     * follows [prev]. [candidates] are the suggestions in order, the first being what would be
     * autocorrected to. [willAutoCorrect] is the keyboard's own decision. [typedIsDictionaryWord]
     * stops guessing a correction for a word that is already spelled right.
     *
     * - A word the user writes often is not corrected, unless the context clearly calls for the
     *   correction (they often write that word after [prev]).
     * - Among the candidates, one the user often writes after [prev] wins. If the keyboard was
     *   not going to autocorrect at all, it does so when the typed word is new and the
     *   candidate is a plausible typo of it, so one fix in a familiar phrase is enough.
     */
    fun decide(
        prev: String?,
        typed: String,
        candidates: List<String>,
        willAutoCorrect: Boolean,
        typedIsDictionaryWord: Boolean
    ): Decision {
        val typedKey = normalise(typed) ?: return Decision.NoChange
        val typedAfterPrev = bigram(prev, typed)

        var bestIndex = -1
        var bestCount = 0
        candidates.take(MAX_CANDIDATES).forEachIndexed { i, candidate ->
            val key = normalise(candidate) ?: return@forEachIndexed
            if (key == typedKey) return@forEachIndexed
            val count = bigram(prev, candidate)
            if (count > bestCount) {
                bestCount = count
                bestIndex = i
            }
        }
        val contextFavours = bestIndex >= 0 && bestCount >= CONTEXT_MIN && bestCount > typedAfterPrev

        if (willAutoCorrect) {
            if (contextFavours && bestIndex != 0 && bestCount > bigram(prev, candidates[0])) {
                return Decision.UseCandidate(bestIndex)
            }
            val topIsFavoured = contextFavours && bestIndex == 0
            if (isPersonalWord(typed) && !topIsFavoured) return Decision.KeepTyped
            if (!topIsFavoured) habitualCandidate(typed, candidates)?.let { return Decision.UseCandidate(it) }
            return Decision.NoChange
        }

        if (contextFavours && !typedIsDictionaryWord && !isPersonalWord(typed)
                && LearnedWordsCore.isPlausibleTypo(typed, candidates[bestIndex])) {
            return Decision.UseCandidate(bestIndex)
        }
        return Decision.NoChange
    }

    /**
     * Looks back at the previous word once the next one is known, like SwiftKey. The user
     * typed [typed], the keyboard committed [committed], and [candidates] were the suggestions
     * for it; now [next] follows. Returns the index of a candidate the user often writes before
     * [next] ("tgats" became "that'd", but "that's why" is a usual phrase), or -1 to leave it.
     *
     * A correctly spelled word that was left as typed is never changed, nor is a word the user
     * writes often, unless they have never written it before [next] and the candidate is a
     * phrase they use. The candidate must be a plausible typo of what was typed.
     */
    fun revisePrevious(
        typed: String,
        committed: String,
        candidates: List<String>,
        next: String,
        typedIsDictionaryWord: Boolean
    ): Int {
        val typedKey = normalise(typed) ?: return -1
        val committedKey = normalise(committed) ?: return -1
        if (normalise(next) == null) return -1
        val leftAsTyped = typedKey == committedKey
        if (leftAsTyped && typedIsDictionaryWord) return -1

        val committedAfter = bigram(committed, next)
        val typedAfter = bigram(typed, next)
        if (leftAsTyped && isPersonalWord(typed) && typedAfter > 0) return -1

        var bestIndex = -1
        var bestCount = 0
        candidates.take(MAX_CANDIDATES).forEachIndexed { i, candidate ->
            val key = normalise(candidate) ?: return@forEachIndexed
            if (key == committedKey || key == typedKey) return@forEachIndexed
            if (!LearnedWordsCore.isPlausibleTypo(typed, candidate)) return@forEachIndexed
            val count = bigram(candidate, next)
            if (count > bestCount) {
                bestCount = count
                bestIndex = i
            }
        }
        if (bestIndex < 0 || bestCount < CONTEXT_MIN) return -1
        if (bestCount <= committedAfter || bestCount <= typedAfter) return -1
        return bestIndex
    }

    /**
     * Index of a candidate (after the first) that the user writes often while they have never
     * written the first, and that is at least as close to [typed]: "tgats" becomes "that's",
     * which the user writes all the time, rather than "that'd". Null if there is none.
     */
    private fun habitualCandidate(typed: String, candidates: List<String>): Int? {
        val top = candidates.firstOrNull() ?: return null
        if (unigram(top) > 0) return null
        val t = typed.lowercase(Locale.ROOT)
        val topDistance = LearnedWordsCore.editDistance(t, top.lowercase(Locale.ROOT))
        for (i in 1 until minOf(HABIT_CANDIDATES, candidates.size)) {
            val c = candidates[i]
            if (normalise(c) == normalise(typed)) continue
            if (unigram(c) >= KNOWN_AFTER
                    && LearnedWordsCore.editDistance(t, c.lowercase(Locale.ROOT)) <= topDistance) {
                return i
            }
        }
        return null
    }

    fun clear() {
        unigrams.clear()
        bigrams.clear()
    }

    fun toJson(): String = json.encodeToString(Saved(
        unigrams = unigrams.map { (w, c) -> SavedWord(w, c.count, c.lastMillis) },
        bigrams = bigrams.map { (k, c) ->
            val (p, w) = k.split(PAIR_SEPARATOR, limit = 2)
            SavedPair(p, w, c.count, c.lastMillis)
        }
    ))

    /** Adds saved counts to what is in memory. Invalid input is ignored. */
    fun mergeJson(text: String) {
        val saved = try { json.decodeFromString<Saved>(text) } catch (e: Exception) { return }
        saved.unigrams.forEach { s ->
            val w = normalise(s.word) ?: return@forEach
            if (s.count > 0) add(unigrams, w, s.count, s.lastMillis)
        }
        saved.bigrams.forEach { s ->
            val p = normalise(s.prev) ?: return@forEach
            val w = normalise(s.word) ?: return@forEach
            if (s.count > 0) add(bigrams, pairKey(p, w), s.count, s.lastMillis)
        }
        trimIfNeeded()
    }

    private fun bump(map: HashMap<String, Count>, key: String, nowMillis: Long) {
        val c = map[key]
        if (c == null) map[key] = Count(1, nowMillis) else {
            c.count = (c.count + 1).coerceAtMost(MAX_COUNT)
            c.lastMillis = nowMillis
        }
    }

    private fun drop(map: HashMap<String, Count>, key: String, nowMillis: Long) {
        val c = map[key] ?: return
        if (nowMillis - c.lastMillis > UNLEARN_WINDOW_MILLIS) return
        c.count -= 1
        if (c.count <= 0) map.remove(key)
    }

    private fun add(map: HashMap<String, Count>, key: String, count: Int, lastMillis: Long) {
        val c = map[key]
        if (c == null) map[key] = Count(count.coerceAtMost(MAX_COUNT), lastMillis) else {
            c.count = (c.count + count).coerceAtMost(MAX_COUNT)
            c.lastMillis = maxOf(c.lastMillis, lastMillis)
        }
    }

    // Trimming sorts the whole map, so only do it once a map is well over its limit.
    private fun trimIfNeeded() {
        trim(unigrams, MAX_WORDS)
        trim(bigrams, MAX_PAIRS)
    }

    private fun trim(map: HashMap<String, Count>, max: Int) {
        if (map.size <= max + max / 10) return
        // Keep the most used, then the most recent.
        val keep = map.entries
            .sortedWith(compareByDescending<Map.Entry<String, Count>> { it.value.count }
                .thenByDescending { it.value.lastMillis })
            .take(max)
            .map { it.key }
            .toHashSet()
        map.keys.retainAll(keep)
    }

    @Serializable
    private data class SavedWord(
        @SerialName("w") val word: String,
        @SerialName("c") val count: Int,
        @SerialName("t") val lastMillis: Long
    )

    @Serializable
    private data class SavedPair(
        @SerialName("p") val prev: String,
        @SerialName("w") val word: String,
        @SerialName("c") val count: Int,
        @SerialName("t") val lastMillis: Long
    )

    @Serializable
    private data class Saved(
        @SerialName("u") val unigrams: List<SavedWord> = emptyList(),
        @SerialName("b") val bigrams: List<SavedPair> = emptyList()
    )

    companion object {
        /** Written this many times, a word is the user's own and is not autocorrected away. */
        const val KNOWN_AFTER = 3
        /** How often a pair must have been written before it changes a correction. */
        const val CONTEXT_MIN = 2
        const val MAX_CANDIDATES = 5
        /** How far down the suggestions a habitual word may be picked from. */
        const val HABIT_CANDIDATES = 3
        const val MAX_WORDS = 20_000
        const val MAX_PAIRS = 40_000
        const val UNLEARN_WINDOW_MILLIS = 2 * 60_000L
        private const val MAX_COUNT = 100_000
        private const val PAIR_SEPARATOR = '\u0001'

        private val json = Json { ignoreUnknownKeys = true }

        private fun pairKey(prev: String, word: String) = "$prev$PAIR_SEPARATOR$word"

        /** Lowercase key for a plain word, or null for numbers, links and other non-words. */
        fun normalise(word: String): String? {
            val w = word.trim()
            if (!LearnedWordsCore.isKeepable(w)) return null
            return w.lowercase(Locale.ROOT)
        }
    }
}
