package io.github.pyrlyn.natigen.clang

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PkgConfigTest {
    private val commands = mutableListOf<String>()

    private fun pkgConfig(installed: Map<String, Pair<String, String>>, available: Boolean = true) = PkgConfig { command ->
        commands += command
        val parts = command.split(' ')
        when {
            !available -> CommandResult(127, "")
            parts[1] == "--version" -> CommandResult(0, "2.3.0")
            parts[1] == "--exists" -> CommandResult(if (parts[2] in installed) 0 else 1, "")
            parts[1] == "--cflags" -> CommandResult(0, parts.drop(2).joinToString(" ") { installed.getValue(it).first })
            parts[1] == "--libs" -> CommandResult(0, parts.drop(2).joinToString(" ") { installed.getValue(it).second })
            else -> null
        }
    }

    @Test
    fun nothingRunsWhenNoPackageIsNamed() {
        assertEquals(PkgConfigFlags.NONE, pkgConfig(emptyMap()).query(emptyList()))
        assertEquals(emptyList(), commands)
    }

    @Test
    fun flagsOfEveryPackageAreSplitLikeAShellWould() {
        val flags = pkgConfig(mapOf("zlib" to ("-I/opt/z/include" to "-L/opt/z/lib -lz"), "my-lib" to ("-I/opt/My\\ Lib/include -DX" to "-lmy"))).query(listOf("zlib", "my-lib"))
        assertEquals(listOf("-I/opt/z/include", "-I/opt/My Lib/include", "-DX"), flags.compilerOptions)
        assertEquals(listOf("-L/opt/z/lib", "-lz", "-lmy"), flags.linkerOptions)
    }

    @Test
    fun aMissingPackageOrToolSaysHowToFixIt() {
        val missing = assertFailsWith<PkgConfigException> { pkgConfig(emptyMap()).query(listOf("zlib")) }
        assertTrue("'zlib' not found" in missing.message.orEmpty() && "PKG_CONFIG_PATH" in missing.message.orEmpty(), missing.message)
        val tool = assertFailsWith<PkgConfigException> { pkgConfig(emptyMap(), available = false).query(listOf("zlib")) }
        assertTrue("pkg-config not found" in tool.message.orEmpty(), tool.message)
    }

    @Test
    fun namesThatCouldReachTheShellAreRejectedBeforeAnythingRuns() {
        for (name in listOf("zlib; rm -rf ~", "\$(id)", "-v", "a b")) {
            assertFailsWith<PkgConfigException>(name) { pkgConfig(emptyMap()).query(listOf(name)) }
        }
        assertEquals(emptyList(), commands)
    }

    @Test
    fun shellWordsHonourQuotesAndBackslashes() {
        assertEquals(listOf("a", "b c", "d e", "f'g"), splitShellWords("""a "b c" 'd e' f\'g"""))
        assertEquals(emptyList(), splitShellWords("   "))
    }
}
