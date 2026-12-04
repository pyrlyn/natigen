package io.github.pyrlyn.natigen.discovery

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlobTest {
    @Test
    fun patternWithoutSlashMatchesFileNameAnywhere() {
        assertTrue(Glob("*.h").matches("a/b/c.h"))
        assertFalse(Glob("*.h").matches("a/b/c.hpp"))
    }

    @Test
    fun singleStarStaysInsideOneSegment() {
        assertTrue(Glob("internal/*.h").matches("internal/x.h"))
        assertFalse(Glob("internal/*.h").matches("internal/deep/x.h"))
    }

    @Test
    fun doubleStarCrossesSegments() {
        assertTrue(Glob("internal/**").matches("internal/deep/x.h"))
        assertTrue(Glob("**/private.h").matches("private.h"))
        assertTrue(Glob("**/private.h").matches("a/b/private.h"))
    }

    @Test
    fun questionMarkAndRegexCharactersAreLiteralEnough() {
        assertTrue(Glob("v?.h").matches("v1.h"))
        assertFalse(Glob("v?.h").matches("v12.h"))
        assertTrue(Glob("a+b.h").matches("a+b.h"))
    }
}
