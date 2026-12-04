package io.github.pyrlyn.natigen.backend.jvm

/** Java identifiers, keywords and literals used by the generated source. */
internal object JavaNames {
    /** Words that cannot be identifiers: keywords, literals and (since Java 9) `_`. */
    val RESERVED: Set<String> = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue",
        "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if",
        "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private",
        "protected", "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
        "throw", "throws", "transient", "try", "void", "volatile", "while", "true", "false", "null", "_",
    )

    /** Members of `java.lang.Object` that a static member of the bindings class cannot redeclare. */
    val OBJECT_METHODS: Set<String> = setOf("clone", "equals", "finalize", "getClass", "hashCode", "notify", "notifyAll", "toString", "wait")

    private val IDENTIFIER = Regex("""[A-Za-z_$][A-Za-z0-9_$]*""")
    private val PACKAGE = Regex("""[A-Za-z_$][A-Za-z0-9_$]*(\.[A-Za-z_$][A-Za-z0-9_$]*)*""")
    private const val ESCAPE = "_"

    fun isIdentifier(name: String): Boolean = IDENTIFIER.matches(name) && name !in RESERVED

    fun isPackageName(name: String): Boolean = PACKAGE.matches(name) && name.split('.').none { it in RESERVED }

    /** A Java identifier for a C name: reserved words and names of `Object` methods get a trailing underscore. */
    fun identifier(name: String): String = when {
        name.isEmpty() -> ESCAPE
        name in RESERVED || name in OBJECT_METHODS -> name + ESCAPE
        isIdentifier(name) -> name
        else -> sanitize(name)
    }

    /** `my-lib 2` -> `my_lib_2`. */
    fun sanitize(name: String): String {
        val cleaned = name.map { if (it.isLetterOrDigit() || it == '_' || it == '$') it else '_' }.joinToString("")
        return if (cleaned.first().isDigit() || cleaned in RESERVED) ESCAPE + cleaned else cleaned
    }

    /** `libfoo-2.0` -> `libfoo_2_0`, the same rule as the `def` backend uses for `--package`. */
    fun defaultPackage(stem: String): String {
        val cleaned = stem.lowercase().map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
        return if (cleaned.first().isDigit()) ESCAPE + cleaned else cleaned
    }

    /** `function_pointers` -> `FunctionPointers`; `3d` -> `_3d`. */
    fun defaultClassName(stem: String): String {
        val words = stem.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }
        val joined = words.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }.ifEmpty { DEFAULT_CLASS }
        return if (joined.first().isDigit() || joined in RESERVED) ESCAPE + joined else joined
    }

    /** A Java string literal for [text]. */
    fun stringLiteral(text: String): String = buildString {
        append('"')
        for (c in text) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.isISOControl()) append(unicodeEscape(c)) else append(c)
            }
        }
        append('"')
    }

    private fun unicodeEscape(c: Char): String = "\\u" + c.code.toString(HEX_RADIX).padStart(UNICODE_ESCAPE_DIGITS, '0')

    private const val HEX_RADIX = 16
    private const val UNICODE_ESCAPE_DIGITS = 4
    private const val DEFAULT_CLASS = "Bindings"
}
