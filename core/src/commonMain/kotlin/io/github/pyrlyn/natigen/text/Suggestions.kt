package io.github.pyrlyn.natigen.text

/** "Did you mean" hints for misspelled keys, options and platform names. */
object Suggestions {
    private const val MAX_DISTANCE = 2

    /** The candidate closest to [name] within a small edit distance, or null. Ties go to the first candidate. */
    fun closest(name: String, candidates: Collection<String>): String? = candidates
        .map { it to distance(name.lowercase(), it.lowercase()) }
        .filter { (_, distance) -> distance <= MAX_DISTANCE && distance < name.length }
        .minByOrNull { it.second }?.first

    /** ` (did you mean 'x'?)` or an empty string, ready to append to a message. */
    fun hint(name: String, candidates: Collection<String>): String = closest(name, candidates)?.let { " (did you mean '$it'?)" }.orEmpty()

    /** Levenshtein distance. */
    internal fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, substitution)
            }
            previous = current
        }
        return previous[b.length]
    }
}
