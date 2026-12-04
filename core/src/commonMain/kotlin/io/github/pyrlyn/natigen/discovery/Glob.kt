package io.github.pyrlyn.natigen.discovery

/**
 * A shell-style glob: `*` and `?` stay within one path segment, `**` crosses segments. A
 * pattern without `/` is matched against the file name only, so `*.h` means "any .h file".
 */
class Glob(val pattern: String) {
    private val matchesNameOnly = '/' !in pattern
    private val regex = Regex(toRegex(pattern))

    fun matches(relativePath: String): Boolean {
        val subject = if (matchesNameOnly) relativePath.substringAfterLast('/') else relativePath
        return regex.matches(subject)
    }

    private companion object {
        fun toRegex(glob: String): String = buildString {
            var i = 0
            while (i < glob.length) {
                val c = glob[i]
                when {
                    glob.startsWith("**/", i) -> {
                        append("(?:.*/)?")
                        i += "**/".length
                        continue
                    }
                    glob.startsWith("**", i) -> {
                        append(".*")
                        i += "**".length
                        continue
                    }
                    c == '*' -> append("[^/]*")
                    c == '?' -> append("[^/]")
                    else -> append(Regex.escape(c.toString()))
                }
                i++
            }
        }
    }
}
