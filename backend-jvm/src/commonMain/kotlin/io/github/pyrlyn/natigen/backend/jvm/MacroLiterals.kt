package io.github.pyrlyn.natigen.backend.jvm

/** A Java constant translated from an object-like macro whose body is a single literal. */
internal data class MacroConstant(val name: String, val javaType: String, val literal: String)

/**
 * Translates object-like macros that are a single literal, optionally in parentheses:
 * integers (`2`, `0xFFu`, `1 << 2` is not), floating-point numbers, string and character literals.
 * Anything else (expressions, references to other macros) cannot be evaluated without the
 * preprocessor and is skipped. C escapes are decoded and written again as Java escapes, because
 * the two languages disagree (`\x41`, `\a`, `\v`, `\?` do not exist in Java); a string whose
 * escapes make raw bytes above 0x7F, or a character literal that is not one character, is skipped.
 */
internal object MacroLiterals {
    private val INTEGER = Regex("""([+-]?)\s*(0[xX][0-9a-fA-F]+|0[0-7]*|[1-9][0-9]*)([uU]?)([lL]{0,2})""")
    private val FLOAT = Regex("""[+-]?([0-9]+\.[0-9]*|\.[0-9]+|[0-9]+)([eE][+-]?[0-9]+)?([fF]?)""")
    private val STRING = Regex(""""((?:[^"\\]|\\.)*)"""")
    private val CHARACTER = Regex("""'((?:[^'\\]|\\.)+)'""")
    private const val HEX_RADIX = 16
    private const val OCTAL_RADIX = 8
    private const val DECIMAL_RADIX = 10
    private const val UNSIGNED_INT_LIMIT = 1L shl 32
    private const val MAX_CHAR_CODE = 0x7F
    private const val MAX_OCTAL_DIGITS = 3
    private const val SHORT_UCN_DIGITS = 4
    private const val LONG_UCN_DIGITS = 8
    private const val PRINTABLE_START = 0x20
    private const val DELETE = 0x7F
    private const val ASCII_LIMIT = 0x80
    private const val SUPPLEMENTARY_BASE = 0x10000
    private const val HIGH_SURROGATE_BASE = 0xD800
    private const val LOW_SURROGATE_BASE = 0xDC00
    private const val SURROGATE_SHIFT = 10
    private const val SURROGATE_MASK = 0x3FF
    private val SIMPLE_ESCAPES = mapOf(
        'n' to '\n'.code, 't' to '\t'.code, 'r' to '\r'.code, 'b' to '\b'.code, 'f' to 0x0C, 'a' to 0x07, 'v' to 0x0B,
        '\\' to '\\'.code, '\'' to '\''.code, '"' to '"'.code, '?' to '?'.code,
    )
    private val JAVA_NAMED_ESCAPES = mapOf('\n'.code to "\\n", '\t'.code to "\\t", '\r'.code to "\\r", '\b'.code to "\\b", 0x0C to "\\f")

    fun translate(name: String, body: String): MacroConstant? {
        val text = unwrapParentheses(body.trim())
        integer(text)?.let { return MacroConstant(name, it.first, it.second) }
        if (FLOAT.matches(text) && text.any { it == '.' || it == 'e' || it == 'E' }) {
            val float = text.endsWith("f") || text.endsWith("F")
            return MacroConstant(name, if (float) "float" else "double", if (float) text else text.trimEnd('f', 'F'))
        }
        STRING.matchEntire(text)?.let { match ->
            val decoded = decodeEscapes(match.groupValues[1]) ?: return null
            return MacroConstant(name, "String", "\"${decoded.joinToString("") { javaEscape(it, quote = '"') }}\"")
        }
        CHARACTER.matchEntire(text)?.let { match ->
            val decoded = decodeEscapes(match.groupValues[1])?.singleOrNull() ?: return null
            if (decoded > MAX_CHAR_CODE) return null
            return MacroConstant(name, "int", "'${javaEscape(decoded, quote = '\'')}'")
        }
        return null
    }

    /** The code points of a C literal's body, or null for escapes natigen cannot carry over. */
    private fun decodeEscapes(body: String): List<Int>? {
        val result = mutableListOf<Int>()
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (c != '\\') {
                val codePoint = if (c.isHighSurrogate() && i + 1 < body.length) {
                    ((c.code - HIGH_SURROGATE_BASE) shl SURROGATE_SHIFT) + (body[i + 1].code - LOW_SURROGATE_BASE) + SUPPLEMENTARY_BASE
                } else {
                    c.code
                }
                result += codePoint
                i += if (codePoint >= SUPPLEMENTARY_BASE) 2 else 1
                continue
            }
            val escape = body.getOrNull(i + 1) ?: return null
            i += 2
            when (escape) {
                in SIMPLE_ESCAPES -> result += SIMPLE_ESCAPES.getValue(escape)
                'x' -> {
                    val digits = body.drop(i).takeWhile { it.isHexDigit() }
                    if (digits.isEmpty()) return null
                    result += digits.toInt(HEX_RADIX).takeIf { it <= MAX_CHAR_CODE } ?: return null
                    i += digits.length
                }
                in '0'..'7' -> {
                    val digits = body.drop(i - 1).take(MAX_OCTAL_DIGITS).takeWhile { it in '0'..'7' }
                    result += digits.toInt(OCTAL_RADIX).takeIf { it <= MAX_CHAR_CODE } ?: return null
                    i += digits.length - 1
                }
                'u', 'U' -> {
                    val length = if (escape == 'u') SHORT_UCN_DIGITS else LONG_UCN_DIGITS
                    val digits = body.drop(i).take(length)
                    if (digits.length != length || !digits.all { it.isHexDigit() }) return null
                    result += digits.toInt(HEX_RADIX)
                    i += length
                }
                else -> return null
            }
        }
        return result
    }

    /** One code point inside a Java string or character literal delimited by [quote]. */
    private fun javaEscape(codePoint: Int, quote: Char): String = when {
        codePoint == quote.code || codePoint == '\\'.code -> "\\" + codePoint.toChar()
        codePoint in JAVA_NAMED_ESCAPES -> JAVA_NAMED_ESCAPES.getValue(codePoint)
        // \u000a would end the line before javac lexes the literal, so control characters use octal.
        codePoint < PRINTABLE_START || codePoint == DELETE -> "\\" + codePoint.toString(OCTAL_RADIX)
        codePoint < ASCII_LIMIT -> codePoint.toChar().toString()
        codePoint < SUPPLEMENTARY_BASE -> unicodeEscape(codePoint)
        else -> {
            val offset = codePoint - SUPPLEMENTARY_BASE
            unicodeEscape(HIGH_SURROGATE_BASE + (offset shr SURROGATE_SHIFT)) + unicodeEscape(LOW_SURROGATE_BASE + (offset and SURROGATE_MASK))
        }
    }

    private fun unicodeEscape(unit: Int): String = "\\u" + unit.toString(HEX_RADIX).padStart(SHORT_UCN_DIGITS, '0')

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private fun integer(text: String): Pair<String, String>? {
        val match = INTEGER.matchEntire(text) ?: return null
        val (sign, digits, unsignedSuffix, longSuffix) = match.destructured
        val radix = when {
            digits.startsWith("0x") || digits.startsWith("0X") -> HEX_RADIX
            digits.length > 1 && digits.startsWith("0") -> OCTAL_RADIX
            else -> DECIMAL_RADIX
        }
        val magnitude = digits.removePrefix("0x").removePrefix("0X").toULongOrNull(radix) ?: return null
        val negative = sign == "-"
        val unsigned = unsignedSuffix.isNotEmpty()
        // Values above Long.MAX_VALUE only exist as unsigned literals; keep their bit pattern in a Java long.
        if (magnitude > Long.MAX_VALUE.toULong()) {
            if (negative || !unsigned) return null
            return "long" to "${sign}0x${magnitude.toString(HEX_RADIX)}L"
        }
        val value = magnitude.toLong().let { if (negative) -it else it }
        val javaLong = longSuffix.isNotEmpty() || value > Int.MAX_VALUE || (unsigned && magnitude >= UNSIGNED_INT_LIMIT.toULong())
        return if (javaLong) "long" to "${value}L" else "int" to "$value"
    }

    private fun unwrapParentheses(text: String): String {
        var result = text
        while (result.startsWith("(") && result.endsWith(")") && balanced(result.substring(1, result.length - 1))) {
            result = result.substring(1, result.length - 1).trim()
        }
        return result
    }

    private fun balanced(text: String): Boolean {
        var depth = 0
        for (c in text) {
            if (c == '(') depth++
            if (c == ')') depth--
            if (depth < 0) return false
        }
        return depth == 0
    }
}
