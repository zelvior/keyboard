package com.zelvior.keyboard.engine

import java.io.InputStream
import java.util.Locale
import kotlin.math.abs

/**
 * Tiny on-device dictionary used for suggestions, autocorrect and swipe
 * decoding. The word list is ordered most-frequent first, which doubles
 * as the ranking signal, so no scoring model or ML runtime is needed.
 *
 * Pure Kotlin with no Android dependencies so it is unit-testable on the JVM.
 */
class Dictionary(words: List<String>) {

    private val words: List<String> =
        words.map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .distinct()

    private val wordSet: Set<String> = words.toSet()
    private val frequencyIndex: Map<String, Int> =
        words.withIndex().associate { (index, word) -> word to index }

    /** Words the user typed and kept (names, slang); never autocorrected. */
    private val learnedWords = LinkedHashSet<String>()

    val size: Int get() = words.size

    fun contains(word: String): Boolean {
        val normalized = word.lowercase(Locale.ROOT)
        return normalized in wordSet || normalized in learnedWords
    }

    fun addLearnedWord(word: String) {
        val normalized = word.trim().lowercase(Locale.ROOT)
        if (normalized.isNotEmpty() && normalized.all { it.isLetter() }) {
            learnedWords.add(normalized)
        }
    }

    fun learnedSnapshot(): List<String> = learnedWords.toList()

    fun topWords(count: Int): List<String> = words.take(count)

    /**
     * Up to [limit] suggestions for a partially typed [prefix].
     * Prefix matches win; otherwise the closest words by edit distance.
     */
    fun suggestions(prefix: String, limit: Int = 9): List<String> {
        val p = prefix.lowercase(Locale.ROOT)
        if (p.isEmpty()) return words.take(limit)

        val out = ArrayList<String>(limit)
        // Learned words first: they are what this user actually types.
        for (word in learnedWords) {
            if (word.startsWith(p)) {
                out.add(word)
                if (out.size >= limit) return out
            }
        }
        for (word in words) {
            if (word.startsWith(p)) {
                out.add(word)
                if (out.size >= limit) return out
            }
        }

        val maxDistance = if (p.length >= 7) 2 else 1
        val fuzzy = ArrayList<Pair<Int, Int>>() // (distance, frequency index)
        for ((index, word) in words.withIndex()) {
            if (abs(word.length - p.length) > maxDistance) continue
            val distance = editDistance(p, word, maxDistance)
            if (distance <= maxDistance) fuzzy.add(distance to index)
        }
        fuzzy.sortWith(compareBy({ it.first }, { it.second }))
        for ((_, index) in fuzzy) {
            val word = words[index]
            if (word !in out) out.add(word)
            if (out.size >= limit) break
        }
        return out
    }

    /**
     * Best correction for [word], or null when the word is already correct
     * or no confident correction exists. Latin-script words use generated
     * one-edit variants first (fast set lookups); longer words fall back to
     * a bounded edit-distance scan.
     */
    fun autocorrect(word: String): String? {
        val w = word.lowercase(Locale.ROOT)
        if (w.length < 3 || w in wordSet || w in learnedWords) return null
        if (!w.all { it.isLetter() }) return null

        if (w.all { it.code < 128 }) {
            val variants = generatedEdits(w)
            var best: String? = null
            var bestIndex = Int.MAX_VALUE
            for (variant in variants) {
                val index = frequencyIndex[variant] ?: continue
                if (index < bestIndex) {
                    bestIndex = index
                    best = variant
                }
            }
            if (best != null) return best
        }

        val maxDistance = if (w.length >= 7) 2 else 1
        var best: String? = null
        var bestDistance = Int.MAX_VALUE
        var bestIndex = Int.MAX_VALUE
        for ((index, candidate) in words.withIndex()) {
            if (abs(candidate.length - w.length) > maxDistance) continue
            val distance = editDistance(w, candidate, maxDistance)
            if (distance < bestDistance ||
                (distance == bestDistance && index < bestIndex)
            ) {
                bestDistance = distance
                bestIndex = index
                best = candidate
            }
        }
        return if (bestDistance <= maxDistance) best else null
    }

    /**
     * Decode a swipe trail (the collapsed sequence of keys the finger
     * crossed) into the most likely dictionary word.
     */
    fun swipeDecode(visitedRaw: String): String? {
        val visited = collapseRepeats(visitedRaw.lowercase(Locale.ROOT))
        if (visited.isEmpty()) return null
        if (visited.length == 1) return visited

        var best: String? = null
        var bestScore = Float.MAX_VALUE
        for (word in words) {
            if (abs(word.length - visited.length) > 3) continue
            val score = editDistance(visited, word).toFloat() +
                abs(word.length - visited.length) * 0.35f
            if (score < bestScore) {
                bestScore = score
                best = word
            }
        }
        return if (best != null && bestScore <= 3.2f) best else visited
    }

    private fun generatedEdits(word: String): Set<String> {
        val out = HashSet<String>()
        // Deletions.
        for (i in word.indices) {
            out.add(word.substring(0, i) + word.substring(i + 1))
        }
        // Transpositions.
        for (i in 0 until word.length - 1) {
            val chars = word.toCharArray()
            val tmp = chars[i]
            chars[i] = chars[i + 1]
            chars[i + 1] = tmp
            out.add(String(chars))
        }
        // Replacements and insertions.
        val alphabet = "abcdefghijklmnopqrstuvwxyz"
        for (i in word.indices) {
            for (c in alphabet) {
                out.add(word.substring(0, i) + c + word.substring(i + 1))
                out.add(word.substring(0, i) + c + word.substring(i))
            }
        }
        for (c in alphabet) out.add(word + c)
        return out
    }

    companion object {
        /**
         * Re-apply the casing pattern of [original] to a [corrected] word:
         * "Teh" -> "The" style fixes keep their capital, "TEH" stays loud.
         */
        fun matchCase(original: String, corrected: String): String {
            if (original.isEmpty()) return corrected
            val letters = original.filter { it.isLetter() }
            if (letters.isNotEmpty() && letters.all { it.isUpperCase() }) {
                return corrected.uppercase(Locale.ROOT)
            }
            val first = original.firstOrNull()
            return if (first != null && first.isUpperCase()) {
                corrected.replaceFirstChar { it.uppercaseChar() }
            } else {
                corrected
            }
        }

        fun collapseRepeats(value: String): String {
            val builder = StringBuilder(value.length)
            var previous = '\u0000'
            for (ch in value) {
                if (ch != previous) builder.append(ch)
                previous = ch
            }
            return builder.toString()
        }

        fun load(stream: InputStream): Dictionary {
            val words = stream.bufferedReader(Charsets.UTF_8)
                .use { it.readLines() }
            return Dictionary(words)
        }
    }
}

/** Levenshtein distance with an early-exit bound. */
fun editDistance(a: String, b: String, max: Int = Int.MAX_VALUE): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length
    if (abs(a.length - b.length) > max) return max + 1

    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        var rowMin = current[0]
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(
                previous[j] + 1,
                current[j - 1] + 1,
                previous[j - 1] + cost
            )
            if (current[j] < rowMin) rowMin = current[j]
        }
        if (rowMin > max) return max + 1
        val swap = previous
        previous = current
        current = swap
    }
    return previous[b.length]
}
