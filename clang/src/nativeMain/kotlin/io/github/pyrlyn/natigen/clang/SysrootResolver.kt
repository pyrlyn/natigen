package io.github.pyrlyn.natigen.clang

import io.github.pyrlyn.natigen.clang.TargetTriple.TargetOs
import io.github.pyrlyn.natigen.discovery.CompilerFlags
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

class SysrootException(message: String) : Exception(message)

/**
 * The sysroot clang parses against. [path] is null when clang should use the host's own
 * headers. [source] says which rule chose it; [warning] explains a missing sysroot that will
 * probably make parsing fail, and how to fix it.
 */
data class Sysroot(val path: String?, val source: String, val warning: String? = null)

/**
 * Chooses the sysroot. The first rule that applies wins:
 *
 * 1. `--sysroot` (or `sysroot` in natigen.toml); it must exist.
 * 2. `-isysroot`/`--sysroot` among the compiler flags.
 * 3. Apple targets (and no target on a macOS host): `SDKROOT`, then
 *    `xcrun --show-sdk-path` for macOS, `xcrun --sdk <sdk> --show-sdk-path` for the SDK of
 *    other targets (`iphoneos`, `iphonesimulator`, ...). libclang does not find the SDK on its own.
 * 4. A Linux target that is not the host: the sysroot Kotlin/Native itself uses for that target,
 *    from `~/.konan/dependencies` (or `$KONAN_DATA_DIR/dependencies`), newest first. cinterop
 *    parses against the same headers.
 * 5. Otherwise the host's headers.
 *
 * The sysroot is used for parsing only and is never written to the `.def`: cinterop brings
 * its own for every target.
 */
class SysrootResolver(
    private val host: HostPlatform = HostPlatform.current(),
    private val environment: (String) -> String? = ::environment,
    private val isDirectory: (String) -> Boolean = { SystemFileSystem.metadataOrNull(Path(it))?.isDirectory == true },
    private val listDirectory: (String) -> List<String> = { directory ->
        runCatching { SystemFileSystem.list(Path(directory)).map { it.name } }.getOrDefault(emptyList())
    },
    private val xcrunSdkPath: (sdk: String) -> String? = { sdk -> runForOutput(xcrunCommand(sdk)) },
) {
    fun resolve(explicit: String?, flags: CompilerFlags, target: String?): Sysroot {
        explicit?.let {
            if (!isDirectory(it)) throw SysrootException("--sysroot: no such directory: $it")
            return Sysroot(it, "--sysroot")
        }
        flags.sysroot?.let { return Sysroot(it, "-isysroot in the compiler flags") }
        val triple = (target ?: flags.target)?.let(TargetTriple::parse)
        if (triple?.isApple ?: (host.os == HostOs.MACOS)) return apple(triple)
        val isHost = triple != null && triple.arch == host.arch && host.sameOs(triple)
        if (triple != null && triple.os == TargetOs.LINUX && !isHost) return kotlinNativeLinux(triple)
        return Sysroot(null, "host headers")
    }

    private fun apple(triple: TargetTriple?): Sysroot {
        environment(SDKROOT)?.let { return Sysroot(it, SDKROOT) }
        val sdk = triple?.let(::appleSdk) ?: MACOS_SDK
        if (host.os != HostOs.MACOS) {
            return Sysroot(null, "host headers", "Apple SDKs exist only on macOS; pass --sysroot <SDK directory> to parse for $sdk")
        }
        val path = xcrunSdkPath(sdk)
            ?: return Sysroot(null, "host headers", "xcrun found no $sdk SDK; install Xcode or the command line tools (`xcode-select --install`), or pass --sysroot")
        return Sysroot(path, xcrunCommand(sdk).removeSuffix(" --show-sdk-path"))
    }

    private fun appleSdk(triple: TargetTriple): String = when (triple.os) {
        TargetOs.IOS -> if (triple.simulator) "iphonesimulator" else "iphoneos"
        TargetOs.TVOS -> if (triple.simulator) "appletvsimulator" else "appletvos"
        TargetOs.WATCHOS -> if (triple.simulator) "watchsimulator" else "watchos"
        TargetOs.VISIONOS -> if (triple.simulator) "xrsimulator" else "xros"
        else -> MACOS_SDK
    }

    private fun kotlinNativeLinux(triple: TargetTriple): Sysroot {
        val gnuTriple = "${triple.arch}-unknown-linux-gnu"
        val dependencies = (environment(KONAN_DATA_DIR) ?: environment("HOME")?.let { "$it/.konan" })?.let { "$it/dependencies" }
        val sysroot = dependencies?.let { directory ->
            listDirectory(directory).filter { it.startsWith("$gnuTriple-gcc-") }
                .sortedWith(LibclangLocator.VERSION_DESCENDING)
                .map { "$directory/$it/$gnuTriple/sysroot" }
                .firstOrNull(isDirectory)
        }
        return if (sysroot != null) {
            Sysroot(sysroot, "Kotlin/Native sysroot for $gnuTriple")
        } else {
            Sysroot(
                null,
                "host headers",
                "no sysroot for $gnuTriple: pass --sysroot, or build any Kotlin/Native target for it once so that it " +
                    "downloads one into ~/.konan/dependencies",
            )
        }
    }

    private companion object {
        const val SDKROOT = "SDKROOT"
        const val KONAN_DATA_DIR = "KONAN_DATA_DIR"
        const val MACOS_SDK = "macosx"

        /**
         * The macOS SDK is asked for without `--sdk`: that is the SDK `xcode-select` and the clang
         * driver use, while `--sdk macosx` may pick another installed Xcode and then headers taken
         * from the active SDK no longer look like system headers.
         */
        fun xcrunCommand(sdk: String): String =
            if (sdk == MACOS_SDK) "xcrun --show-sdk-path" else "xcrun --sdk $sdk --show-sdk-path"
    }
}
