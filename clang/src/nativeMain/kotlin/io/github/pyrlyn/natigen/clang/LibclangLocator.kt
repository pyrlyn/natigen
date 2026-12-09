package io.github.pyrlyn.natigen.clang

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.experimental.ExperimentalNativeApi

class LibclangNotFoundException(message: String) : Exception(message)

/**
 * Finds the libclang shared library. Order: `--libclang`, `LIBCLANG_PATH`, `llvm-config --libdir`,
 * then Homebrew/apt/Xcode defaults. An explicit path or `LIBCLANG_PATH` that does not hold a
 * libclang is an error instead of a silent fallback, so a typo is not masked by another LLVM.
 */
class LibclangLocator(
    private val isMacOs: Boolean = hostIsMacOs(),
    private val exists: (String) -> Boolean = { SystemFileSystem.exists(Path(it)) },
    private val isDirectory: (String) -> Boolean = { SystemFileSystem.metadataOrNull(Path(it))?.isDirectory == true },
    private val listDirectory: (String) -> List<String> = ::listNames,
    private val environment: (String) -> String? = ::environment,
    private val llvmConfigLibDir: () -> String? = { runForOutput("llvm-config --libdir") },
) {
    fun locate(explicit: String?): String {
        explicit?.let { return strict(it, "--libclang") }
        environment(ENV_VARIABLE)?.let { return strict(it, ENV_VARIABLE) }
        val candidates = defaultCandidates()
        return candidates.firstOrNull(exists)
            ?: throw LibclangNotFoundException(
                "libclang not found; pass --libclang <path> or set $ENV_VARIABLE. Tried:\n" +
                    candidates.joinToString("\n") { "  $it" },
            )
    }

    /**
     * The clang resource directory (builtin headers such as `stdarg.h`) that belongs to the
     * library at [libraryPath]: `<libdir>/clang/<version>`, newest version first. libclang does
     * not always find it on its own when it is opened with dlopen.
     */
    fun resourceDirectory(libraryPath: String): String? {
        val clangDirectory = libraryPath.substringBeforeLast('/') + "/clang"
        return listDirectory(clangDirectory)
            .sortedByDescending { it.substringBefore('.').toIntOrNull() ?: 0 }
            .map { "$clangDirectory/$it" }
            .firstOrNull { exists("$it/include/stddef.h") }
    }

    /** Every place searched after the explicit settings, in order. */
    fun defaultCandidates(): List<String> {
        val directories = listOfNotNull(llvmConfigLibDir()) + if (isMacOs) macosDirectories() else linuxDirectories()
        return directories.flatMap(::candidatesIn).distinct()
    }

    private fun strict(path: String, source: String): String = when {
        isDirectory(path) -> candidatesIn(path).firstOrNull(exists)
            ?: throw LibclangNotFoundException("$source: no libclang in directory $path")
        exists(path) -> path
        else -> throw LibclangNotFoundException("$source: no such file or directory: $path")
    }

    /** Library names for this OS inside [directory]; on Linux also versioned libclang-N.so files. */
    private fun candidatesIn(directory: String): List<String> {
        val versioned = if (isMacOs) emptyList() else listDirectory(directory).filter { VERSIONED_SO.matches(it) }.sortedDescending()
        return (libraryNames() + versioned).map { "${directory.trimEnd('/')}/$it" }
    }

    private fun libraryNames(): List<String> = if (isMacOs) listOf("libclang.dylib") else listOf("libclang.so", "libclang.so.1")

    /**
     * Unversioned Homebrew `llvm` first, then `llvm@N` kegs (newest first). `llvm` is keg-only;
     * the opt symlink still points at the shared library the release formula depends on.
     * Versioned kegs cover `brew install llvm@18` when the unversioned formula is absent.
     */
    private fun macosDirectories(): List<String> {
        val versioned = HOMEBREW_OPTS.flatMap { opt ->
            listDirectory(opt).filter { LLVM_KEG.matches(it) }
                .sortedByDescending { it.removePrefix("llvm@").toIntOrNull() ?: 0 }
                .map { "$opt/$it/lib" }
        }
        return HOMEBREW_OPTS.map { "$it/llvm/lib" } + versioned + MACOS_TOOLCHAINS
    }

    private fun linuxDirectories(): List<String> {
        val llvmDirectories = listDirectory("/usr/lib").filter { LLVM_DIRECTORY.matches(it) }
            .sortedByDescending { it.removePrefix("llvm-").toIntOrNull() ?: 0 }
            .map { "/usr/lib/$it/lib" }
        return llvmDirectories + LINUX_DIRECTORIES
    }

    companion object {
        const val ENV_VARIABLE = "LIBCLANG_PATH"
        private val VERSIONED_SO = Regex("""libclang-\d+(\.\d+)*\.so(\.\d+)*""")
        private val LLVM_DIRECTORY = Regex("""llvm-\d+""")
        private val LLVM_KEG = Regex("""llvm@\d+""")
        private val HOMEBREW_OPTS = listOf("/opt/homebrew/opt", "/usr/local/opt")
        private val MACOS_TOOLCHAINS = listOf(
            "/Library/Developer/CommandLineTools/usr/lib",
            "/Applications/Xcode.app/Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr/lib",
        )
        private val LINUX_DIRECTORIES = listOf(
            "/usr/lib/x86_64-linux-gnu",
            "/usr/lib/aarch64-linux-gnu",
            "/usr/lib64",
            "/usr/lib",
            "/usr/local/lib",
        )
    }
}

@OptIn(ExperimentalNativeApi::class)
internal fun hostIsMacOs(): Boolean = Platform.osFamily == OsFamily.MACOSX

private fun listNames(directory: String): List<String> {
    val path = Path(directory)
    if (SystemFileSystem.metadataOrNull(path)?.isDirectory != true) return emptyList()
    return runCatching { SystemFileSystem.list(path).map { it.name } }.getOrDefault(emptyList())
}
