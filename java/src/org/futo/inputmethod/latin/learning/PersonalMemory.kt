package org.futo.inputmethod.latin.learning

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.futo.inputmethod.latin.uix.isDirectBootUnlocked
import java.io.File

private const val TAG = "PersonalMemory"
private const val FILE_NAME = "personal_memory.json"

/** Saving waits this long after a word, so a burst of typing is written once. */
private const val SAVE_DELAY_MILLIS = 20_000L

/**
 * Saves and loads [PersonalMemoryCore], the memory of the user's own writing, and gives the
 * keyboard thread-safe access to it. Everything stays on the phone, in the app's private
 * storage. Nothing is read or written while the phone is locked after a restart.
 */
object PersonalMemory {
    private val core = PersonalMemoryCore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var appContext: Context? = null
    @Volatile private var loaded = false
    private var pendingSave: Job? = null

    data class Size(val words: Int, val pairs: Int)

    private val _size = MutableStateFlow(Size(0, 0))

    /** How much is remembered, for the settings page. */
    val size: StateFlow<Size> = _size.asStateFlow()

    // Call with the lock held.
    private fun publish() {
        _size.value = Size(core.wordCount, core.pairCount)
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    @JvmStatic
    fun load(context: Context) {
        appContext = context.applicationContext
        if (loaded) return
        scope.launch {
            val ctx = appContext ?: return@launch
            if (!ctx.isDirectBootUnlocked) return@launch
            val json = runCatching { file(ctx).takeIf { it.exists() }?.readText() }.getOrNull()
            synchronized(core) {
                if (loaded) return@launch
                if (json != null) core.mergeJson(json)
                loaded = true
                publish()
            }
        }
    }

    /** The user wrote [word] after [prev] (null at the start of a sentence or field). */
    @JvmStatic
    fun learn(prev: String?, word: String) {
        synchronized(core) { core.learn(prev, word, System.currentTimeMillis()) }
        scheduleSave()
    }

    /** Takes back a recent [learn]: an undone autocorrection or a just-typed word deleted. */
    @JvmStatic
    fun unlearn(prev: String?, word: String) {
        synchronized(core) { core.unlearn(prev, word, System.currentTimeMillis()) }
        scheduleSave()
    }

    /** See [PersonalMemoryCore.revisePrevious]. */
    @JvmStatic
    fun revisePrevious(
        typed: String,
        committed: String,
        candidates: List<String>,
        next: String,
        typedIsDictionaryWord: Boolean
    ): Int = synchronized(core) {
        core.revisePrevious(typed, committed, candidates, next, typedIsDictionaryWord)
    }

    @JvmStatic
    fun isPersonalWord(word: String): Boolean = synchronized(core) { core.isPersonalWord(word) }

    @JvmStatic
    fun decide(
        prev: String?,
        typed: String,
        candidates: List<String>,
        willAutoCorrect: Boolean,
        typedIsDictionaryWord: Boolean
    ): PersonalMemoryCore.Decision = synchronized(core) {
        core.decide(prev, typed, candidates, willAutoCorrect, typedIsDictionaryWord)
    }

    fun clear() {
        synchronized(core) {
            core.clear()
            publish()
        }
        appContext?.let { saveNow(it) }
    }

    private fun scheduleSave() {
        val ctx = appContext ?: return
        // Until the saved memory is loaded, saving would overwrite it with a partial one.
        if (!loaded) return
        synchronized(this) {
            if (pendingSave?.isActive == true) return
            pendingSave = scope.launch {
                delay(SAVE_DELAY_MILLIS)
                saveNow(ctx)
            }
        }
    }

    private fun saveNow(context: Context) {
        if (!loaded) return
        scope.launch {
            if (!context.isDirectBootUnlocked) return@launch
            val json = synchronized(core) {
                publish()
                core.toJson()
            }
            runCatching {
                val target = file(context)
                val temp = File(target.parentFile, "$FILE_NAME.tmp")
                temp.writeText(json)
                if (!temp.renameTo(target)) {
                    target.writeText(json)
                    temp.delete()
                }
            }.onFailure { Log.w(TAG, "Could not save personal memory", it) }
        }
    }
}
