package io.github.pyrlyn.natigen

import io.github.pyrlyn.natigen.backend.def.DefBackend
import io.github.pyrlyn.natigen.config.ConfigException
import io.github.pyrlyn.natigen.model.Language
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class SettingsTest {
    private val files = mutableMapOf<String, String>()

    private fun resolve(vararg argv: String): Invocation {
        val values = assertIs<CommandLine.Run>(NatigenCommand(defaultRegistry(), RecordingConsole()).parseCommandLine(argv.toList())).values
        return Settings(defaultRegistry()) { files[it] }.resolve(values)
    }

    private val config = """
        inputs = ["include/zlib.h"]
        output = "build/zlib.def"
        include-dir = ["include"]
        define = ["Z_SOLO"]
        compiler-opt = ["-std=c11"]
        target = "x86_64-unknown-linux-gnu"
        language = "c"
        pkg-config = ["zlib"]
        sysroot = "sysroot"

        [def]
        package = "org.zlib"
        linker-opt = ["-lz"]

        [jvm]
        library = ["z"]
    """.trimIndent()

    @Test
    fun theConfigInTheWorkingDirectoryFillsEverySetting() {
        files["natigen.toml"] = config
        val invocation = resolve()
        assertEquals("natigen.toml", invocation.configFile)
        assertEquals(listOf("include/zlib.h"), invocation.inputs)
        assertEquals("build/zlib.def", invocation.output)
        assertEquals("def", invocation.backend)
        assertEquals(listOf("-Iinclude", "-DZ_SOLO", "-std=c11"), invocation.compilerOptions)
        assertEquals("x86_64-unknown-linux-gnu", invocation.target)
        assertEquals(Language.C, invocation.language)
        assertEquals(listOf("zlib"), invocation.pkgConfig)
        assertEquals("sysroot", invocation.sysroot)
        assertEquals(mapOf(DefBackend.PACKAGE to listOf("org.zlib"), DefBackend.LINKER_OPT to listOf("-lz")), invocation.backendOptions)
    }

    @Test
    fun theCommandLineWinsKeyByKeyAndItsListsReplaceTheConfigs() {
        files["natigen.toml"] = config
        val invocation = resolve("other.h", "-o", "other.def", "-I", "cli", "--linker-opt=-lother", "--target", "aarch64-linux-gnu")
        assertEquals(listOf("other.h"), invocation.inputs)
        assertEquals("other.def", invocation.output)
        assertEquals(listOf("-Icli", "-DZ_SOLO", "-std=c11"), invocation.compilerOptions, "-I replaced, -D and flags kept")
        assertEquals("aarch64-linux-gnu", invocation.target)
        assertEquals(mapOf(DefBackend.PACKAGE to listOf("org.zlib"), DefBackend.LINKER_OPT to listOf("-lother")), invocation.backendOptions)
    }

    @Test
    fun theTableOfTheChosenBackendIsUsed() {
        files["natigen.toml"] = config
        assertEquals(mapOf("library" to listOf("z")), resolve("--backend", "jvm").backendOptions)
    }

    @Test
    fun pathsOfAConfigElsewhereAreResolvedAgainstItsDirectory() {
        files["bindings/zlib.toml"] = config
        val invocation = resolve("--config", "bindings/zlib.toml")
        assertEquals("bindings/zlib.toml", invocation.configFile)
        assertEquals(listOf("bindings/include/zlib.h"), invocation.inputs)
        assertEquals("bindings/build/zlib.def", invocation.output)
        assertEquals("-Ibindings/include", invocation.compilerOptions.first())
        assertEquals("bindings/sysroot", invocation.sysroot)
        assertEquals("-std=c11", invocation.compilerOptions.last(), "plain flags are not paths")
    }

    @Test
    fun withoutAConfigTheDefaultsApply() {
        val invocation = resolve("a.h", "-o", "a.def")
        assertNull(invocation.configFile)
        assertEquals("def", invocation.backend)
        assertEquals(emptyList(), invocation.compilerOptions)
        assertNull(invocation.sysroot)
    }

    @Test
    fun noConfigIgnoresTheFileAndConflictsWithConfig() {
        files["natigen.toml"] = config
        assertNull(resolve("a.h", "-o", "a.def", "--no-config").configFile)
        assertFailsWith<UsageException> { resolve("--no-config", "--config", "natigen.toml") }
    }

    @Test
    fun missingInputsOutputOrConfigAreUsageErrors() {
        assertEquals("no input headers: pass HEADERS or set 'inputs' in natigen.toml", assertFailsWith<UsageException> { resolve("-o", "a.def") }.message)
        assertEquals("no output file: pass -o FILE or set 'output' in natigen.toml", assertFailsWith<UsageException> { resolve("a.h") }.message)
        assertEquals(listOf("--config: no such file: none.toml"), assertFailsWith<ConfigException> { resolve("a.h", "--config", "none.toml") }.problems)
    }

    @Test
    fun doctorNeedsNoInputs() {
        assertEquals(true, resolve("--doctor").doctor)
    }
}
