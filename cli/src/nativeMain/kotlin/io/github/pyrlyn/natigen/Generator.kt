package io.github.pyrlyn.natigen

import io.github.pyrlyn.natigen.backend.BackendConfig
import io.github.pyrlyn.natigen.backend.BackendRegistry
import io.github.pyrlyn.natigen.backend.def.DefBackend
import io.github.pyrlyn.natigen.backend.jvm.JvmBackend
import io.github.pyrlyn.natigen.clang.ClangParser
import io.github.pyrlyn.natigen.clang.Libclang
import io.github.pyrlyn.natigen.clang.LibclangLocator
import io.github.pyrlyn.natigen.clang.LibclangNotFoundException
import io.github.pyrlyn.natigen.clang.ParseRequest
import io.github.pyrlyn.natigen.clang.ParseResult
import io.github.pyrlyn.natigen.discovery.HeaderDiscovery
import io.github.pyrlyn.natigen.discovery.HeaderDiscoveryException
import io.github.pyrlyn.natigen.model.Diagnostic
import io.github.pyrlyn.natigen.model.hasErrors
import kotlinx.io.IOException

fun defaultRegistry(): BackendRegistry = BackendRegistry(listOf(DefBackend(), JvmBackend()))

/** Parses [argv] and runs natigen; everything is printed to [console]. */
fun runNatigen(argv: List<String>, console: Console, registry: BackendRegistry = defaultRegistry()): ExitCode =
    when (val commandLine = NatigenCommand(registry, console).parseCommandLine(argv)) {
        is CommandLine.Stop -> commandLine.exitCode
        is CommandLine.Run -> Generator(registry, console).run(commandLine.invocation)
    }

/** Discover headers, parse them, validate and generate with the chosen backend, then write or check. */
class Generator(private val registry: BackendRegistry, private val console: Console) {
    fun run(invocation: Invocation): ExitCode = try {
        generate(invocation)
    } catch (e: HeaderDiscoveryException) {
        fail(ExitCode.IO_ERROR, e.message)
    } catch (e: LibclangNotFoundException) {
        fail(ExitCode.LIBCLANG_NOT_FOUND, e.message)
    } catch (e: IOException) {
        fail(ExitCode.IO_ERROR, e.message)
    }

    /** Discovers and parses the headers of [invocation]; throws on discovery and libclang errors. */
    fun parse(invocation: Invocation): ParseResult {
        val discovered = HeaderDiscovery().discover(invocation.inputs, invocation.include, invocation.exclude)
        val locator = LibclangLocator()
        val libclangPath = locator.locate(invocation.libclang)
        Libclang.load(libclangPath)
        return ClangParser(locator.resourceDirectory(libclangPath)).parse(
            ParseRequest(
                headers = discovered.headers,
                inputDirectories = discovered.inputDirectories,
                language = invocation.language ?: HeaderDiscovery.detectLanguage(discovered.headers),
                compilerOptions = invocation.compilerOptions,
                target = invocation.target,
            ),
        )
    }

    private fun generate(invocation: Invocation): ExitCode {
        val backend = checkNotNull(registry[invocation.backend]) { "unknown backend ${invocation.backend}" }
        val parsed = parse(invocation)
        report(parsed.diagnostics)
        val model = parsed.model ?: return ExitCode.PARSE_ERROR
        val config = BackendConfig(invocation.output, invocation.backendOptions)
        val diagnostics = backend.validate(model, config)
        report(diagnostics)
        if (diagnostics.hasErrors()) return ExitCode.UNSUPPORTED
        val files = backend.generate(model, config)
        if (invocation.check) return check(files.map { it.path to it.content })
        files.forEach { writeText(it.path, it.content) }
        return ExitCode.OK
    }

    private fun check(files: List<Pair<String, String>>): ExitCode {
        val stale = files.filter { (path, content) -> readTextOrNull(path) != content }.map { it.first }
        stale.forEach { console.err("out of date: $it\n") }
        return if (stale.isEmpty()) ExitCode.OK else ExitCode.OUT_OF_DATE
    }

    private fun report(diagnostics: List<Diagnostic>) = diagnostics.forEach { console.err(it.render() + "\n") }

    private fun fail(code: ExitCode, message: String?): ExitCode {
        console.err("natigen: ${message ?: code.meaning}\n")
        return code
    }
}
