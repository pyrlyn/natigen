package io.github.pyrlyn.natigen

import io.github.pyrlyn.natigen.backend.BackendRegistry
import io.github.pyrlyn.natigen.clang.HostPlatform
import io.github.pyrlyn.natigen.clang.Libclang
import io.github.pyrlyn.natigen.clang.LibclangLocator
import io.github.pyrlyn.natigen.clang.LibclangNotFoundException
import io.github.pyrlyn.natigen.clang.PkgConfig
import io.github.pyrlyn.natigen.clang.PkgConfigException
import io.github.pyrlyn.natigen.clang.SysrootException
import io.github.pyrlyn.natigen.clang.SysrootResolver
import io.github.pyrlyn.natigen.config.ConfigKeys
import io.github.pyrlyn.natigen.discovery.CompilerFlags
import io.github.pyrlyn.natigen.discovery.HeaderDiscovery
import io.github.pyrlyn.natigen.discovery.HeaderDiscoveryException

/**
 * `natigen --doctor`: shows how natigen sees this machine and the merged settings, without
 * parsing anything, so a failing run can be explained. Each check prints what it found and,
 * when it fails, why and how to fix it. Exits with the code a real run would fail with.
 */
class Doctor(private val registry: BackendRegistry, private val console: Console) {
    fun run(invocation: Invocation): ExitCode {
        val failures = mutableListOf<ExitCode>()
        val host = HostPlatform.current()
        line("natigen ${NatigenCommand.VERSION}")
        line("host: ${host.os.name.lowercase()} ${host.arch}")
        line("config: ${invocation.configFile ?: "none (pass --config FILE or create ${ConfigKeys.FILE_NAME})"}")
        line("backend: ${invocation.backend} (available: ${registry.ids.joinToString()})")
        line("target: ${invocation.target ?: "host"}")
        failures += libclang(invocation)
        failures += sysroot(invocation)
        failures += pkgConfig(invocation)
        failures += inputs(invocation)
        val first = failures.firstOrNull { it != ExitCode.OK } ?: ExitCode.OK
        line(if (first == ExitCode.OK) "result: ok" else "result: problems found (exit ${first.code}: ${first.meaning})")
        return first
    }

    private fun libclang(invocation: Invocation): ExitCode {
        val locator = LibclangLocator()
        return try {
            val located = locator.load(invocation.libclang, Libclang::tryLoad)
            line("libclang: ${located.path} (${located.source})")
            line("  version: ${Libclang.version()}")
            line("  resource directory: ${locator.resourceDirectory(located.path) ?: "not found next to the library; builtin headers such as stddef.h may be missing"}")
            located.skipped.forEach { line("  skipped: ${it.candidate.path} (${it.candidate.source}): ${it.reason}") }
            ExitCode.OK
        } catch (e: LibclangNotFoundException) {
            line("libclang: NOT FOUND")
            e.message.orEmpty().lines().forEach { line("  $it") }
            ExitCode.LIBCLANG_NOT_FOUND
        }
    }

    private fun sysroot(invocation: Invocation): ExitCode = try {
        val sysroot = SysrootResolver().resolve(invocation.sysroot, CompilerFlags(invocation.compilerOptions), invocation.target)
        line("sysroot: ${sysroot.path ?: "none"} (${sysroot.source})")
        sysroot.warning?.let { line("  warning: $it") }
        ExitCode.OK
    } catch (e: SysrootException) {
        line("sysroot: ERROR ${e.message}")
        ExitCode.ENVIRONMENT
    }

    private fun pkgConfig(invocation: Invocation): ExitCode {
        if (invocation.pkgConfig.isEmpty()) {
            line("pkg-config: not requested")
            return ExitCode.OK
        }
        return try {
            val flags = PkgConfig().query(invocation.pkgConfig)
            line("pkg-config: ${flags.packages.joinToString()}")
            line("  compiler: ${flags.compilerOptions.joinToString(" ").ifEmpty { "(none)" }}")
            line("  linker: ${flags.linkerOptions.joinToString(" ").ifEmpty { "(none)" }}")
            ExitCode.OK
        } catch (e: PkgConfigException) {
            line("pkg-config: ERROR ${e.message}")
            ExitCode.ENVIRONMENT
        }
    }

    private fun inputs(invocation: Invocation): ExitCode {
        if (invocation.inputs.isEmpty()) {
            line("inputs: none given")
            return ExitCode.OK
        }
        return try {
            val headers = HeaderDiscovery().discover(invocation.inputs, invocation.include, invocation.exclude).headers
            line("inputs: ${headers.size} header(s) from ${invocation.inputs.joinToString()}")
            line("output: ${invocation.output.ifEmpty { "none given" }}")
            ExitCode.OK
        } catch (e: HeaderDiscoveryException) {
            line("inputs: ERROR ${e.message}")
            ExitCode.IO_ERROR
        }
    }

    private fun line(text: String) = console.out("$text\n")
}
