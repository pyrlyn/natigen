package io.github.pyrlyn.natigen.backend.def

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EnumStyleTest {
    @Test
    fun powersOfTwoWithCombinationsAreFlags() {
        assertTrue(EnumStyle.isFlagSet(enumOf("perm", 0, 1, 2, 4, 7)))
        assertTrue(EnumStyle.isFlagSet(enumOf("bits", 1, 4)))
    }

    @Test
    fun countersAndArbitraryValuesAreNotFlags() {
        assertFalse(EnumStyle.isFlagSet(enumOf("counter", 0, 1, 2, 3)))
        assertFalse(EnumStyle.isFlagSet(enumOf("pair", 1, 2)))
        assertFalse(EnumStyle.isFlagSet(enumOf("codes", 10, 20, 30)))
        assertFalse(EnumStyle.isFlagSet(enumOf("single", 0, 8)))
        assertFalse(EnumStyle.isFlagSet(enumOf("negative", -1, 1, 4)))
        assertFalse(EnumStyle.isFlagSet(enumOf("stray", 1, 4, 9)))
    }
}
