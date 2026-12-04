package io.github.pyrlyn.natigen.backend.jvm

/** A Java constant translated from an object-like macro whose body is a single literal. */
internal data class MacroConstant(val name: String, val javaType: String, val literal: String)

/**
 * Translates object-like macros that are a single literal, optionally in parentheses:
 * integers (`2`, `0xFFu`, `1 << 2` is not), floating-point numbers, string and character literals.
 * Anything else (expressions, references to other macros) cannot be evaluated without the
 * preprocessor and is skipped.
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

    fun translate(name: String, body: String): MacroConstant? {
        val text = unwrapParentheses(body.trim())
        integer(text)?.let { return MacroConstant(name, it.first, it.second) }
        if (FLOAT.matches(text) && text.any { it == '.' || it == 'e' || it == 'E' }) {
            val float = text.endsWith("f") || text.endsWith("F")
            return MacroConstant(name, if (float) "float" else "double", if (float) text else text.trimEnd('f', 'F'))
        }
        STRING.matchEntire(text)?.let { return MacroConstant(name, "String", "\"${it.groupValues[1]}\"") }
        CHARACTER.matchEntire(text)?.let { return MacroConstant(name, "int", "'${it.groupValues[1]}'") }
        return null
    }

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
