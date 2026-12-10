package io.github.pyrlyn.natigen

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeneratorTest {
    private val root = "${SystemFileSystem.resolve(SystemTemporaryDirectory)}/natigen-generator-${Random.nextLong().toULong()}"
    private val header = "$root/api.h"
    private val output = "$root/out/api.def"

    private fun run(vararg extra: String, console: RecordingConsole = RecordingConsole()): ExitCode =
        runNatigen(listOf(header, "-o", output) + extra, console)

    @Test
    fun writesTheDefAndCheckDetectsDrift() {
        writeText(header, "int api(void);\n")
        assertEquals(ExitCode.OUT_OF_DATE, run("--check"), "missing output is out of date")
        assertEquals(ExitCode.OK, run())
        assertTrue(readTextOrNull(output).orEmpty().contains("headers = api.h"))
        assertEquals(ExitCode.OK, run("--check"))
        val console = RecordingConsole()
        assertEquals(ExitCode.OUT_OF_DATE, run("--check", "--linker-opt=-lapi", console = console))
        assertTrue("out of date: $output" in console.err, console.err)
        writeText(output, "edited")
        assertEquals(ExitCode.OUT_OF_DATE, run("--check"))
    }

    @Test
    fun documentedHeaderProducesKdocAndChecksSidecarWithoutChangingRawDef() {
        writeText(header, """
            /** Adds a value.
             * @param value Input.
             * @return Output.
             */
            int documented(int value);
            /** A record. */
            struct item { int count; /**< Number of items. */ };
            enum mode { MODE_READY /**< Ready. */ };
        """.trimIndent())
        assertEquals(ExitCode.OK, run())
        val original = readTextOrNull(output)
        assertEquals(ExitCode.OK, run("--documentation=kotlin"))
        assertEquals(original, readTextOrNull(output))
        val source = readTextOrNull("$output.kt").orEmpty()
        assertContains(source, "Adds a value.")
        assertContains(source, "@param value Input.")
        assertContains(source, "@return Output.")
        assertContains(source, "fun `documented`(`value`: kotlin.Int): kotlin.Int")
        assertEquals(ExitCode.OK, run("--documentation=kotlin", "--check"))
        writeText("$output.kt", "edited")
        assertEquals(ExitCode.OUT_OF_DATE, run("--documentation=kotlin", "--check"))
        assertEquals(ExitCode.OK, run("--documentation=markdown"))
        val markdown = readTextOrNull("$output.md").orEmpty()
        for (text in listOf("A record.", "Number of items.", "Ready.")) assertContains(markdown, text)
    }

    @Test
    fun missingInputIsAnIoError() {
        val console = RecordingConsole()
        assertEquals(ExitCode.IO_ERROR, run(console = console))
        assertTrue("no such file or directory" in console.err, console.err)
        assertEquals(false, SystemFileSystem.exists(Path(output)))
    }

    @Test
    fun badLibclangPathIsReported() {
        writeText(header, "int api(void);\n")
        val console = RecordingConsole()
        assertEquals(ExitCode.LIBCLANG_NOT_FOUND, run("--libclang", "$root/nowhere/libclang.so", console = console))
        assertTrue("--libclang" in console.err, console.err)
    }

    @Test
    fun checkNamesTheFirstChangedLine() {
        writeText(header, "int api(void);\n")
        assertEquals(ExitCode.OK, run())
        val console = RecordingConsole()
        assertEquals(ExitCode.OUT_OF_DATE, run("--check", "--linker-opt=-lapi", console = console))
        assertContains(console.err, "natigen writes 'linkerOpts = -lapi'")
        val missing = RecordingConsole()
        assertEquals(ExitCode.OUT_OF_DATE, runNatigen(listOf(header, "-o", "$root/none.def", "--check"), missing))
        assertContains(missing.err, "out of date: $root/none.def (missing)")
    }

    @Test
    fun generationIsRepeatable() {
        writeText(header, "struct point { int x, y; };\nenum mode { MODE_A, MODE_B };\nint api(struct point *p, enum mode m);\n")
        assertEquals(ExitCode.OK, run())
        val first = readTextOrNull(output)
        assertEquals(ExitCode.OK, run())
        assertEquals(first, readTextOrNull(output))
        assertEquals(ExitCode.OK, run("--check"))
    }

    @Test
    fun configFileSuppliesSettingsAndTheCommandLineWins() {
        writeText(header, "int api(void);\n")
        val config = "$root/natigen.toml"
        writeText(config, "inputs = [\"api.h\"]\noutput = \"out/from-config.def\"\n\n[def]\npackage = \"org.config\"\nlinker-opt = [\"-lconfig\"]\n")
        assertEquals(ExitCode.OK, runNatigen(listOf("--config", config), RecordingConsole()))
        val fromConfig = readTextOrNull("$root/out/from-config.def").orEmpty()
        assertContains(fromConfig, "package = org.config")
        assertContains(fromConfig, "linkerOpts = -lconfig")
        assertEquals(ExitCode.OK, runNatigen(listOf("--config", config, "-o", output, "--linker-opt=-lcli"), RecordingConsole()))
        val overridden = readTextOrNull(output).orEmpty()
        assertContains(overridden, "package = org.config")
        assertContains(overridden, "linkerOpts = -lcli")
        assertTrue("-lconfig" !in overridden, overridden)
    }

    @Test
    fun doctorReportsTheEnvironment() {
        writeText(header, "int api(void);\n")
        val console = RecordingConsole()
        assertEquals(ExitCode.OK, run("--doctor", console = console))
        assertContains(console.out, "libclang: ")
        assertContains(console.out, "result: ok")
        val broken = RecordingConsole()
        assertEquals(ExitCode.LIBCLANG_NOT_FOUND, run("--doctor", "--libclang", "$root/nowhere/libclang.so", console = broken))
        assertContains(broken.out, "result: problems found (exit 5")
    }

    @Test
    fun missingSysrootIsAnEnvironmentError() {
        writeText(header, "int api(void);\n")
        val console = RecordingConsole()
        assertEquals(ExitCode.ENVIRONMENT, run("--sysroot", "$root/no-sysroot", console = console))
        assertContains(console.err, "--sysroot")
    }

    @Test
    fun unsafePkgConfigNameIsRejectedBeforeTheShell() {
        writeText(header, "int api(void);\n")
        val console = RecordingConsole()
        assertEquals(ExitCode.ENVIRONMENT, run("--pkg-config", "zlib; touch $root/pwned", console = console))
        assertEquals(false, SystemFileSystem.exists(Path("$root/pwned")))
    }
}
