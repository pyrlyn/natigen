package io.github.pyrlyn.natigen

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.test.Test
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
}
