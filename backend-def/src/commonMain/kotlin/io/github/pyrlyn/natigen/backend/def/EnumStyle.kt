package io.github.pyrlyn.natigen.backend.def

import io.github.pyrlyn.natigen.model.EnumDecl

/**
 * Decides how cinterop should map an enum. Flag sets (`A = 1, B = 2, C = 4, ALL = 7`) become
 * non-strict enums, i.e. plain integer constants that can be OR-ed; everything else becomes a
 * strict Kotlin enum class.
 */
object EnumStyle {
    /** At least two distinct bits are needed before a set of values reads as flags. */
    private const val MIN_FLAG_BITS = 2

    fun isFlagSet(enum: EnumDecl): Boolean {
        val values = enum.constants.map { it.value }.distinct().sorted()
        if (values.any { it < 0 }) return false
        val bits = values.filter { it != 0L && it and (it - 1) == 0L }
        if (bits.size < MIN_FLAG_BITS) return false
        val mask = bits.fold(0L) { acc, bit -> acc or bit }
        val onlyKnownBits = values.all { it and mask.inv() == 0L }
        return onlyKnownBits && !isConsecutive(values)
    }

    /** 0, 1, 2, 3 is a counter that happens to look like bits. */
    private fun isConsecutive(sorted: List<Long>): Boolean = sorted.zipWithNext().all { (a, b) -> b == a + 1 }
}
