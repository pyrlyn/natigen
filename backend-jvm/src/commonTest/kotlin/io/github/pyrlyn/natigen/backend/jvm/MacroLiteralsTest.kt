package io.github.pyrlyn.natigen.backend.jvm

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MacroLiteralsTest {
    private fun literal(body: String): String? = MacroLiterals.translate("M", body)?.literal

    @Test
    fun stringEscapesThatJavaLacksAreRewritten() {
        assertEquals("\"A\\7?\\13\"", literal("\"\\x41\\a\\?\\v\""))
        assertEquals("\"tab\\there\\n\"", literal("\"tab\\there\\n\""))
        assertEquals("\"q\\\"s\\\\\"", literal("\"q\\\"s\\\\\""))
        assertEquals("\"\\u00e9\"", literal("\"\\u00e9\""))
        assertEquals("\"\\ud83d\\ude00\"", literal("\"\\U0001F600\""))
    }

    @Test
    fun rawBytesAboveAsciiAndUnknownEscapesAreSkipped() {
        assertNull(literal("\"\\xff\""))
        assertNull(literal("\"\\q\""))
        assertNull(literal("\"\\u12\""))
    }

    @Test
    fun characterLiteralsMustBeOneAsciiCharacter() {
        assertEquals("'a'", literal("'a'"))
        assertEquals("'\\''", literal("'\\''"))
        assertEquals("'A'", literal("'\\x41'"))
        assertEquals("'\\0'", literal("'\\0'"))
        assertNull(literal("'ab'"), "multi-character constants have an implementation-defined value")
        assertNull(literal("'\\xff'"))
    }

    @Test
    fun integersAndFloatsAreUnchanged() {
        assertEquals("255", literal("0xFFu"))
        assertEquals("1.5f", literal("1.5f"))
        assertEquals(null, literal("1 << 2"))
    }
}
