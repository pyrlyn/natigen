package io.github.pyrlyn.natigen.discovery

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CompilerFlagsTest {
    @Test
    fun readsGluedAndSeparateForms() {
        val flags = CompilerFlags(listOf("-Iinclude", "-I", "vendor", "-isystem", "/opt/sys", "-isystem=/opt/sys2", "-DX=1"))
        assertEquals(listOf("include", "vendor"), flags.includeDirectories)
        assertEquals(listOf("/opt/sys", "/opt/sys2"), flags.systemIncludeDirectories)
    }

    @Test
    fun lastSysrootAndTargetWin() {
        val flags = CompilerFlags(listOf("-isysroot", "/a", "--sysroot=/b", "-target", "x86_64-linux-gnu", "--target=aarch64-linux-gnu"))
        assertEquals("/b", flags.sysroot)
        assertEquals("aarch64-linux-gnu", flags.target)
    }

    @Test
    fun longFlagsDoNotMatchByPrefix() {
        assertEquals(emptyList(), CompilerFlags(listOf("-isystemfoo")).includeDirectories)
        assertNull(CompilerFlags(listOf("-isysrootX")).sysroot)
    }

    @Test
    fun mergeKeepsBaseOrderAndSkipsDuplicates() {
        assertEquals(
            listOf("-DA", "-Iinc", "-I/extra"),
            CompilerFlags.merge(listOf("-DA", "-Iinc"), listOf("-Iinc", "-I/extra", "-I/extra")),
        )
    }
}
