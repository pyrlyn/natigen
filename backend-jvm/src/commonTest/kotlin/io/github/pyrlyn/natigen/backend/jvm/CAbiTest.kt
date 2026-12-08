package io.github.pyrlyn.natigen.backend.jvm

import kotlin.test.Test
import kotlin.test.assertEquals

class CAbiTest {
    @Test
    fun dataModelsFollowTheTriple() {
        assertEquals("LP64", CAbi.of("arm64-apple-macosx15.0.0").name)
        assertEquals("LP64", CAbi.of("x86_64-unknown-linux-gnu").name)
        assertEquals("LLP64", CAbi.of("x86_64-w64-windows-gnu").name)
        assertEquals("ILP32", CAbi.of("armv7-unknown-linux-gnueabihf").name)
        // watchOS arm64_32 runs AArch64 code with 32-bit pointers.
        assertEquals(4L, CAbi.of("arm64_32-apple-watchos10.0").pointerBytes)
    }

    @Test
    fun plainCharIsSignedOnAppleAndWindowsArmButUnsignedOnArmLinux() {
        assertEquals(false, CAbi.of("aarch64-unknown-linux-gnu").plainCharSigned)
        assertEquals(true, CAbi.of("arm64-apple-macosx15.0.0").plainCharSigned)
        assertEquals(true, CAbi.of("armv7k-apple-watchos10.0").plainCharSigned)
        assertEquals(true, CAbi.of("arm64_32-apple-watchos10.0").plainCharSigned)
        assertEquals(false, CAbi.of("armv7-unknown-linux-gnueabihf").plainCharSigned)
        assertEquals(true, CAbi.of("aarch64-pc-windows-msvc").plainCharSigned)
    }

    @Test
    fun longDoubleIsDoubleOnArm32AndMsvcAndX87OnMinGw() {
        assertEquals(CAbi.LongDouble.DOUBLE, CAbi.of("armv7-unknown-linux-gnueabihf").longDouble)
        assertEquals(CAbi.LongDouble.DOUBLE, CAbi.of("x86_64-pc-windows-msvc").longDouble)
        assertEquals(CAbi.LongDouble.X87, CAbi.of("x86_64-w64-windows-gnu").longDouble)
        assertEquals(CAbi.LongDouble.QUAD, CAbi.of("aarch64-unknown-linux-gnu").longDouble)
        assertEquals(CAbi.LongDouble.DOUBLE, CAbi.of("arm64-apple-macosx15.0.0").longDouble)
    }
}
