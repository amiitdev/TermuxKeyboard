package com.amiitdev.termuxkeyboard

import android.content.Context
import java.util.Locale

/**
 * Tiny word-level n-gram next-word predictor.
 *
 * The bundled table (assets/next_word_model.txt) is built offline from NLTK's
 * Brown + Gutenberg corpora plus seeded Hindi/Hinglish phrase pairs. It is
 * ~2.5 MB, loaded once into memory, and only consulted on a word boundary.
 * No network, no large model, no dependency beyond Android's SDK.
 */
class NextWordPredictor(private val context: Context) {

    private val prefs = context.getSharedPreferences(AiSettings.PREFS, Context.MODE_PRIVATE)
    private val bigrams = HashMap<String, HashMap<String, Int>>()
    private val trigrams = HashMap<String, HashMap<String, Int>>()
    private val personal = HashMap<String, HashMap<String, Int>>()
    private val lock = Any()
    private var loaded = false
    private var saves = 0

    var enabled: Boolean
        get() = prefs.getBoolean(AiSettings.KEY_NEXT_WORD, AiSettings.DEFAULT_NEXT_WORD)
        set(value) = prefs.edit().putBoolean(AiSettings.KEY_NEXT_WORD, value).apply()

    private val wordRegex = Regex("[A-Za-z\u0900-\u097F]+")

    fun tokenize(text: String): List<String> =
        wordRegex.findAll(text.lowercase(Locale.ROOT)).map { it.value }.toList()

    /**
     * Last one or two complete words before the cursor, for context.
     * If the cursor sits directly after a word character that is the partial
     * word being typed, so drop it; after a separator it is already complete.
     */
    fun recentWords(textBeforeCursor: String): List<String> {
        val words = tokenize(textBeforeCursor)
        if (words.isEmpty()) return emptyList()
        val endsWithWord = textBeforeCursor.lastOrNull()?.toString()?.let {
            wordRegex.matches(it)
        } == true
        return if (endsWithWord) words.dropLast(1).takeLast(2) else words.takeLast(2)
    }

    /** Load once. Safe to call repeatedly; warm up from the IME's onCreate. */
    fun ensureLoaded() = synchronized(lock) {
        if (loaded) return@synchronized
        try {
            context.assets.open("next_word_model.txt").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    if (line.isEmpty() || line[0] == '#') return@forEach
                    val parts = line.split('\t')
                    if (parts.size != 4) return@forEach
                    val table = if (parts[0] == "B") bigrams else trigrams
                    table.getOrPut(parts[1]) { HashMap() }[parts[2]] = parts[3].toInt()
                }
            }
            prefs.getString(KEY_PERSONAL, "").orEmpty().lineSequence().forEach { line ->
                val parts = line.split('\t')
                if (parts.size == 3) {
                    personal.getOrPut(parts[0]) { HashMap() }[parts[1]] = parts[2].toInt()
                }
            }
        } catch (e: Exception) {
            // A missing/corrupt asset must never break typing.
            bigrams.clear()
            trigrams.clear()
        }
        loaded = true
    }

    /**
     * Ranked next-word scores for [prefix] (0..200), best first.
     * Trigram context wins; bigram is the fallback. Personal sequences are
     * weighted above the corpus.
     */
    fun predict(contextWords: List<String>, prefix: String, limit: Int): Map<String, Int> {
        if (!enabled || contextWords.isEmpty()) return emptyMap()
        ensureLoaded()
        val needle = prefix.lowercase(Locale.ROOT)
        val last = contextWords.last()
        val trigramKey = if (contextWords.size >= 2)
            "${contextWords[contextWords.size - 2]} $last" else null

        val candidates = HashMap<String, Int>()
        if (trigramKey != null) trigrams[trigramKey]?.let { candidates.putAll(it) }
        bigrams[last]?.let { fallback ->
            fallback.forEach { (word, count) ->
                candidates[word] = maxOf(candidates[word] ?: 0, if (trigramKey != null) count / 3 else count)
            }
        }
        personal[last]?.let { mine ->
            mine.forEach { (word, count) -> candidates[word] = (candidates[word] ?: 0) + count }
        }
        if (trigramKey != null) personal[trigramKey]?.let { candidates.putAll(it) }

        val matches = candidates.filter { it.key.startsWith(needle) }
        if (matches.isEmpty()) return emptyMap()
        val max = matches.values.maxOrNull() ?: 1
        return matches.entries
            .sortedByDescending { it.value }
            .take(limit)
            .associate { it.key to (200L * it.value / max).toInt().coerceAtLeast(1) }
    }

    /** Learn what the user typed after a context word, locally only. */
    fun learn(contextWords: List<String>, word: String) {
        if (!enabled || contextWords.isEmpty() || word.length < 2) return
        ensureLoaded()
        val key = contextWords.last()
        val map = personal.getOrPut(key) { HashMap() }
        map[word] = (map[word] ?: 0) + 20
        if (map.size > 400) {
            val keep = map.entries.sortedByDescending { it.value }.take(200)
            map.clear()
            keep.forEach { map[it.key] = it.value }
        }
        if (++saves % 5 == 0) savePersonal()
    }

    private fun savePersonal() {
        val sb = StringBuilder()
        personal.forEach { (ctx, nexts) ->
            nexts.forEach { (word, count) ->
                sb.append(ctx).append('\t').append(word).append('\t').append(count).append('\n')
            }
        }
        prefs.edit().putString(KEY_PERSONAL, sb.toString()).apply()
    }

    private companion object {
        const val KEY_PERSONAL = "personal_sequences"
    }
}
