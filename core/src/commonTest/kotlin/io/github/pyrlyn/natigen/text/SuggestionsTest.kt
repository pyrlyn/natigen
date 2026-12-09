package io.github.pyrlyn.natigen.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SuggestionsTest {
    private val keys = listOf("include-dir", "include", "exclude", "define")

    @Test
    fun distanceCountsEdits() {
        assertEquals(0, Suggestions.distance("osx", "osx"))
        assertEquals(1, Suggestions.distance("include-dirs", "include-dir"))
        assertEquals(3, Suggestions.distance("", "abc"))
        assertEquals(2, Suggestions.distance("linux", "lnix"))
    }

    @Test
    fun closestIgnoresCaseAndPicksTheNearest() {
        assertEquals("include-dir", Suggestions.closest("Include-Dirs", keys))
        assertEquals("exclude", Suggestions.closest("exlude", keys))
    }

    @Test
    fun farOrTinyNamesGetNoSuggestion() {
        assertNull(Suggestions.closest("package", keys))
        // Two edits would turn any two-letter name into another one, so it would be noise.
        assertNull(Suggestions.closest("ab", listOf("cd")))
        assertEquals("", Suggestions.hint("package", keys))
    }

    @Test
    fun hintIsReadyToAppend() {
        assertEquals(" (did you mean 'define'?)", Suggestions.hint("defin", keys))
    }
}
