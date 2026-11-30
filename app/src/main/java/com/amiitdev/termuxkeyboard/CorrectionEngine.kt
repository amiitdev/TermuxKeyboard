package com.amiitdev.termuxkeyboard

import java.util.Locale

/**
 * Lightweight SymSpell-style correction: delete-variant index up to edit
 * distance 2, ranked by word frequency. Offered as a tappable suggestion —
 * never silently rewrites what the user typed.
 */
class CorrectionEngine(
    private val knownWords: Set<String>,
    private val frequency: Map<String, Int>,
    private val learnedWords: () -> Set<String>
) {

    private val deletes = HashMap<String, HashSet<String>>()

    init {
        for (word in knownWords) {
            if (word.length !in 3..12) continue
            deletedVariants(word).forEach { key ->
                deletes.getOrPut(key) { HashSet() }.add(word)
            }
        }
    }

    fun enabled(prefsEnabled: Boolean) = prefsEnabled

    /** Return a confident correction for [raw], or null when it looks intentional. */
    fun suggest(raw: String): String? {
        val word = raw.lowercase(Locale.ROOT)
        if (word == "i") return "I"
        if (word.length < 3 || word.length > 12) return null
        if (knownWords.contains(word) || learnedWords().contains(word)) return null

        val candidates = HashSet<String>()
        deletedVariants(word).forEach { key -> deletes[key]?.let { candidates.addAll(it) } }
        val best = candidates
            .asSequence()
            .filter { editDistance(it, word) <= 2 }
            .filterNot { learnedWords().contains(it) }
            .maxByOrNull { frequency[it] ?: 0 }
            ?: return null
        // Require a reasonably frequent word so rare dictionary noise is not corrected to.
        return if ((frequency[best] ?: 0) >= 20) best else null
    }

    private fun deletedVariants(word: String): Set<String> {
        val out = HashSet<String>()
        var current = setOf(word)
        repeat(2) { depth ->
            val next = HashSet<String>()
            current.forEach { w ->
                if (w.length > 1) {
                    for (i in w.indices) {
                        val del = w.substring(0, i) + w.substring(i + 1)
                        out.add(del)
                        if (depth == 0) next.add(del)
                    }
                }
            }
            current = next
        }
        return out
    }

    private fun editDistance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                current[j] = minOf(
                    current[j - 1] + 1,
                    previous[j] + 1,
                    previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                )
            }
            previous = current
        }
        return previous[b.length]
    }
}
