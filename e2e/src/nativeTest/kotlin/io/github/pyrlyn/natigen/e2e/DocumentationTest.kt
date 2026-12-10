package io.github.pyrlyn.natigen.e2e

import e2e.documentation.documented_increment as rawIncrement
import e2e.documentation.documented.documented_increment
import kotlin.test.Test
import kotlin.test.assertEquals

class DocumentationTest {
    @Test
    fun documentedFacadeDelegatesToRawCinterop() {
        assertEquals(42, documented_increment(41))
        assertEquals(rawIncrement(-2), documented_increment(-2))
    }
}
