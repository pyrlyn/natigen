package io.github.pyrlyn.natigen.model

import kotlin.test.*

class DocumentationTest {
    @Test
    fun preservesRawBriefAndMultilineTags() {
        val raw = """
            /** @brief Adds values.
             * Second line.
             * @param[in] left Left value
             *   continuation.
             * \param right Right value.
             * @return Sum.
             * @deprecated Use next.
             */
        """.trimIndent()
        val doc = assertNotNull(Documentation.fromClang(raw, "Adds values."))
        assertEquals(raw, doc.raw)
        assertEquals("Adds values.", doc.brief)
        assertEquals("Adds values.\nSecond line.", doc.description)
        assertEquals(mapOf("left" to "Left value\n  continuation.", "right" to "Right value."), doc.parameters)
        assertEquals("Sum.", doc.returns)
        assertEquals("Use next.", doc.deprecated)
    }

    @Test
    fun noCommentAndTrailingFieldComment() {
        assertNull(Documentation.fromClang("", ""))
        assertEquals("Field text.", Documentation.fromClang("/**< Field text. */", "Field text.")?.description)
    }
}
