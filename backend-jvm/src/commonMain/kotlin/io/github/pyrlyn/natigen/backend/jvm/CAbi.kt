package io.github.pyrlyn.natigen.backend.jvm

import io.github.pyrlyn.natigen.model.IntegerKind

internal const val BYTE_BYTES = 1L
internal const val SHORT_BYTES = 2L
internal const val INT_BYTES = 4L
internal const val LONG_BYTES = 8L

/**
 * Sizes and alignments (in bytes) of the C scalar types that depend on the data model of the
 * target: LP64 (Linux, macOS: `long` and pointers are 8 bytes), LLP64 (Windows: `long` is
 * 4 bytes) and ILP32 (32-bit targets).
 */
internal data class CAbi(
    val name: String,
    val pointerBytes: Long,
    val longBytes: Long,
    val wcharBytes: Long,
    /** Plain `char` is unsigned on ARM and AArch64 Linux and Android, signed on Apple, Windows and x86. */
    val plainCharSigned: Boolean,
    /**
     * 80-bit x87 `long double` on x86 (MinGW included), 128-bit quad on AArch64 Linux, the same
     * as `double` on Apple ARM, 32-bit ARM (AAPCS) and MSVC.
     */
    val longDouble: LongDouble,
) {
    enum class LongDouble { X87, QUAD, DOUBLE }

    fun sizeOf(kind: IntegerKind): Long = when (kind) {
        IntegerKind.CHAR, IntegerKind.SIGNED_CHAR, IntegerKind.UNSIGNED_CHAR -> BYTE_BYTES
        IntegerKind.SHORT, IntegerKind.UNSIGNED_SHORT, IntegerKind.CHAR16 -> SHORT_BYTES
        IntegerKind.INT, IntegerKind.UNSIGNED_INT, IntegerKind.CHAR32 -> INT_BYTES
        IntegerKind.LONG, IntegerKind.UNSIGNED_LONG -> longBytes
        IntegerKind.LONG_LONG, IntegerKind.UNSIGNED_LONG_LONG -> LONG_BYTES
        IntegerKind.WCHAR -> wcharBytes
    }

    /** True for the unsigned integer kinds, taking the target's plain-`char` signedness into account. */
    fun isUnsigned(kind: IntegerKind): Boolean = when (kind) {
        IntegerKind.CHAR -> !plainCharSigned
        IntegerKind.UNSIGNED_CHAR, IntegerKind.UNSIGNED_SHORT, IntegerKind.UNSIGNED_INT, IntegerKind.UNSIGNED_LONG,
        IntegerKind.UNSIGNED_LONG_LONG, IntegerKind.CHAR16, IntegerKind.CHAR32,
        -> true
        IntegerKind.SIGNED_CHAR, IntegerKind.SHORT, IntegerKind.INT, IntegerKind.LONG, IntegerKind.LONG_LONG -> false
        // C leaves the signedness of wchar_t to the implementation; FFM has no unsigned 32-bit carrier anyway.
        IntegerKind.WCHAR -> false
    }

    companion object {
        private val WINDOWS = listOf("windows", "mingw", "cygwin")
        // arm64_32 (watchOS) runs AArch64 code with 32-bit pointers and long.
        private val ARCH_32 = listOf("i386", "i486", "i586", "i686", "armv6", "armv7", "armv7k", "armv7s", "thumbv7", "arm64_32")
        private val ARM = listOf("aarch64", "arm64", "armv", "thumbv")

        /** [target] is the clang target triple stored in the model, e.g. `arm64-apple-macosx15.0.0`. */
        fun of(target: String): CAbi {
            val triple = target.lowercase()
            val arch = triple.substringBefore('-')
            val windows = WINDOWS.any { it in triple }
            val is32Bit = ARCH_32.any { arch == it } || (arch.startsWith("armv") && "apple" !in triple && "aarch64" !in arch)
            val arm = ARM.any { arch.startsWith(it) }
            val apple = "apple" in triple
            val msvc = "msvc" in triple
            return when {
                windows -> CAbi("LLP64", LONG_BYTES, INT_BYTES, SHORT_BYTES, plainCharSigned = true, if (msvc || arm) LongDouble.DOUBLE else LongDouble.X87)
                is32Bit -> CAbi(
                    name = "ILP32",
                    pointerBytes = INT_BYTES,
                    longBytes = INT_BYTES,
                    wcharBytes = INT_BYTES,
                    plainCharSigned = !arm || apple,
                    longDouble = if (arm) LongDouble.DOUBLE else LongDouble.X87,
                )
                else -> CAbi(
                    name = "LP64",
                    pointerBytes = LONG_BYTES,
                    longBytes = LONG_BYTES,
                    wcharBytes = INT_BYTES,
                    plainCharSigned = !(arm && !apple),
                    longDouble = when {
                        arm && apple -> LongDouble.DOUBLE
                        arm -> LongDouble.QUAD
                        else -> LongDouble.X87
                    },
                )
            }
        }
    }
}
