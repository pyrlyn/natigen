package io.github.pyrlyn.natigen

import io.github.pyrlyn.natigen.backend.def.DefBackend
import io.github.pyrlyn.natigen.backend.jvm.JvmBackend
import io.github.pyrlyn.natigen.model.Language
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CommandLineTest {
    private fun parse(vararg argv: String, console: Console = RecordingConsole()): CommandLine =
        NatigenCommand(defaultRegistry(), console).parseCommandLine(argv.toList())

    private fun invocation(vararg argv: String): Invocation =
        Settings(defaultRegistry()) { null }.resolve(assertIs<CommandLine.Run>(parse(*argv)).values)

    private fun run(vararg argv: String): ExitCode = runNatigen(argv.toList() + "--no-config", RecordingConsole())

    @Test
    fun mapsFlagsInOrderAndDefaultsTheBackend() {
        val invocation = invocation("a.h", "dir", "-o", "out.def", "-Iinc", "-D", "X=1", "--compiler-opt=-std=c11", "--target", "x86_64-linux-gnu")
        assertEquals(listOf("a.h", "dir"), invocation.inputs)
        assertEquals("out.def", invocation.output)
        assertEquals("def", invocation.backend)
        assertEquals(listOf("-Iinc", "-DX=1", "-std=c11"), invocation.compilerOptions)
        assertEquals("x86_64-linux-gnu", invocation.target)
        assertEquals(null, invocation.language)
        assertEquals(false, invocation.check)
    }

    @Test
    fun backendOptionsAreRegisteredFromTheRegistry() {
        val invocation = invocation(
            "a.h", "-o", "a.def", "--package", "org.a", "--linker-opt=-lz", "--linker-opt=-lm", "--language", "c++", "--check",
        )
        assertEquals(mapOf(DefBackend.PACKAGE to listOf("org.a"), DefBackend.LINKER_OPT to listOf("-lz", "-lm")), invocation.backendOptions)
        assertEquals(Language.CPP, invocation.language)
        assertEquals(true, invocation.check)
    }

    @Test
    fun jvmBackendIsSelectableWithItsOptions() {
        val invocation = invocation("a.h", "-o", "a.java", "--backend", "jvm", "--class-name", "Api", "--library", "z", "--library", "m")
        assertEquals("jvm", invocation.backend)
        assertEquals(mapOf(JvmBackend.CLASS_NAME to listOf("Api"), JvmBackend.LIBRARY to listOf("z", "m")), invocation.backendOptions)
    }

    @Test
    fun usageErrorsExitWithUsageCode() {
        assertEquals(ExitCode.USAGE, run("a.h"), "no output")
        assertEquals(ExitCode.USAGE, run("-o", "a.def"), "no inputs")
        assertEquals(CommandLine.Stop(ExitCode.USAGE), parse("a.h", "-o", "a.def", "--backend", "kotlin"))
        assertEquals(CommandLine.Stop(ExitCode.USAGE), parse("a.h", "-o", "a.def", "--no-such-flag"))
    }

    @Test
    fun helpListsBackendOptionsAndExitCodes() {
        val console = RecordingConsole()
        assertEquals(CommandLine.Stop(ExitCode.OK), parse("--help", console = console))
        assertTrue("--linker-opt" in console.out, console.out)
        assertTrue("--class-name" in console.out, console.out)
        ExitCode.entries.forEach { assertTrue("\n  ${it.code}  ${it.meaning}\n" in console.out, "exit code ${it.code} on its own line") }
        assertTrue('\u0085' !in console.out, "no raw line-break characters")
        assertTrue("repeatable; repeatable" !in console.out, console.out)
    }

    @Test
    fun versionPrintsAndExitsZero() {
        val console = RecordingConsole()
        assertEquals(CommandLine.Stop(ExitCode.OK), parse("--version", console = console))
        assertTrue(NatigenCommand.VERSION in console.out)
    }
}
