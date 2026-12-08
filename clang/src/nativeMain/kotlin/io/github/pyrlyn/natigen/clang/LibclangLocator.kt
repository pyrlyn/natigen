package io.github.pyrlyn.natigen.clang

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

class LibclangNotFoundException(message: String) : Exception(message)

/** A place libclang may be, and the rule that put it on the list (shown by `--doctor` and in errors). */
data class LibclangCandidate(val path: String, val source: String)

/** The libclang natigen opened, how it was found, and the candidates that existed but failed to load. */
data class LocatedLibclang(val path: String, val source: String, val skipped: List<SkippedCandidate>)

data class SkippedCandidate(val candidate: LibclangCandidate, val reason: String)

/**
 * Finds the libclang shared library. Order: `--libclang` (or `libclang` in natigen.toml),
 * `LIBCLANG_PATH`, `llvm-config --libdir`, then the package managers and toolchains of the
 * host OS (see [defaultCandidates]).
 *
 * An explicit path or `LIBCLANG_PATH` that does not hold a loadable libclang is an error
 * instead of a silent fallback, so a typo is not masked by another LLVM. Candidates found on
 * their own are tried in order: one that exists but does not load (another CPU architecture, a
 * libclang too old to have every symbol) is skipped with its reason.
 */
class LibclangLocator(
    private val host: HostOs = HostPlatform.current().os,
    private val exists: (String) -> Boolean = { SystemFileSystem.exists(Path(it)) },
    private val isDirectory: (String) -> Boolean = { SystemFileSystem.metadataOrNull(Path(it))?.isDirectory == true },
    private val listDirectory: (String) -> List<String> = ::listNames,
    private val environment: (String) -> String? = ::environment,
    private val llvmConfigLibDir: () -> String? = { runForOutput("llvm-config --libdir") },
    private val xcodeDeveloperDir: () -> String? = { if (host == HostOs.MACOS) runForOutput("xcode-select -p") else null },
) {
    private val separator = if (host == HostOs.WINDOWS) '\\' else '/'

    /** The first existing candidate, without loading it. */
    fun locate(explicit: String?): String {
        explicitCandidate(explicit)?.let { return it.path }
        val candidates = defaultCandidates()
        return candidates.firstOrNull { exists(it.path) }?.path ?: throw notFound(candidates, emptyList())
    }

    /**
     * Finds libclang and opens it with [open], which returns null on success or why it failed.
     * Explicit settings are strict; automatic candidates fall through to the next one.
     */
    fun load(explicit: String?, open: (String) -> String?): LocatedLibclang {
        explicitCandidate(explicit)?.let { candidate ->
            open(candidate.path)?.let { throw LibclangNotFoundException("${candidate.source}: cannot load ${candidate.path}: $it") }
            return LocatedLibclang(candidate.path, candidate.source, emptyList())
        }
        val candidates = defaultCandidates()
        val skipped = mutableListOf<SkippedCandidate>()
        for (candidate in candidates.filter { exists(it.path) }) {
            val error = open(candidate.path) ?: return LocatedLibclang(candidate.path, candidate.source, skipped)
            skipped += SkippedCandidate(candidate, error)
        }
        throw notFound(candidates, skipped)
    }

    /**
     * The clang resource directory (builtin headers such as `stdarg.h`) that belongs to the
     * library at [libraryPath]: `<libdir>/clang/<version>`, newest version first. libclang does
     * not always find it on its own when it is opened with dlopen. On Windows the DLL sits in
     * `bin`, next to `lib`.
     */
    fun resourceDirectory(libraryPath: String): String? {
        val libraryDirectory = libraryPath.substringBeforeLast(separator)
        val libDirectory = if (host == HostOs.WINDOWS && libraryDirectory.endsWith("${separator}bin")) {
            libraryDirectory.substringBeforeLast(separator) + "${separator}lib"
        } else {
            libraryDirectory
        }
        val clangDirectory = join(libDirectory, "clang")
        return listDirectory(clangDirectory)
            .sortedWith(VERSION_DESCENDING)
            .map { join(clangDirectory, it) }
            .firstOrNull { exists(join(join(it, "include"), "stddef.h")) }
    }

    /** Every place searched after the explicit settings, in order, with the rule behind each. */
    fun defaultCandidates(): List<LibclangCandidate> {
        val directories = buildList {
            llvmConfigLibDir()?.let { add(it to "llvm-config --libdir") }
            addAll(
                when (host) {
                    HostOs.MACOS -> macOsDirectories()
                    HostOs.LINUX -> linuxDirectories()
                    HostOs.WINDOWS -> windowsDirectories()
                },
            )
        }
        return directories.flatMap { (directory, source) -> candidatesIn(directory).map { LibclangCandidate(it, source) } }
            .distinctBy { it.path }
    }

    private fun explicitCandidate(explicit: String?): LibclangCandidate? {
        explicit?.let { return LibclangCandidate(strict(it, "--libclang"), "--libclang") }
        environment(ENV_VARIABLE)?.let { return LibclangCandidate(strict(it, ENV_VARIABLE), ENV_VARIABLE) }
        return null
    }

    private fun strict(path: String, source: String): String = when {
        isDirectory(path) -> candidatesIn(path).firstOrNull(exists)
            ?: throw LibclangNotFoundException("$source: no ${libraryNames().first()} in directory $path")
        exists(path) -> path
        else -> throw LibclangNotFoundException("$source: no such file or directory: $path")
    }

    private fun notFound(candidates: List<LibclangCandidate>, skipped: List<SkippedCandidate>): LibclangNotFoundException {
        val failed = skipped.map { it.candidate.path }.toSet()
        val message = buildString {
            append("libclang not found.")
            if (skipped.isNotEmpty()) {
                append(" Found but could not load:\n")
                skipped.forEach { append("  ${it.candidate.path} (${it.candidate.source}): ${it.reason}\n") }
                append("Also tried:")
            } else {
                append(" Tried:")
            }
            candidates.filter { it.path !in failed }.forEach { append("\n  ${it.path} (${it.source})") }
            append("\nFix: ${installHint()}, or pass --libclang <file or directory>, set $ENV_VARIABLE, or set libclang in natigen.toml.")
        }
        return LibclangNotFoundException(message)
    }

    private fun installHint(): String = when (host) {
        HostOs.MACOS -> "install LLVM with `brew install llvm` (or Xcode command line tools: `xcode-select --install`)"
        HostOs.LINUX -> "install libclang (Debian/Ubuntu: `apt install libclang-dev`, Fedora: `dnf install clang-libs`, Arch: `pacman -S clang`)"
        HostOs.WINDOWS -> "install LLVM from https://github.com/llvm/llvm-project/releases (it puts libclang.dll in C:\\Program Files\\LLVM\\bin)"
    }

    /** Library file names for this OS inside [directory]; on Linux also versioned `.so` files, newest first. */
    private fun candidatesIn(directory: String): List<String> {
        val versioned = if (host == HostOs.LINUX) {
            listDirectory(directory).filter { name -> VERSIONED_SO.any { it.matches(name) } }.sortedWith(VERSION_DESCENDING)
        } else {
            emptyList()
        }
        return (libraryNames() + versioned).distinct().map { join(directory, it) }
    }

    private fun libraryNames(): List<String> = when (host) {
        HostOs.MACOS -> listOf("libclang.dylib")
        HostOs.LINUX -> listOf("libclang.so", "libclang.so.1")
        HostOs.WINDOWS -> listOf("libclang.dll")
    }

    private fun macOsDirectories(): List<Pair<String, String>> = buildList {
        for (prefix in HOMEBREW_PREFIXES) {
            add("$prefix/opt/llvm/lib" to "Homebrew llvm")
            // Versioned kegs (llvm@18) are keg-only: nothing links them into the prefix.
            listDirectory("$prefix/opt").filter { HOMEBREW_VERSIONED_LLVM.matches(it) }.sortedWith(VERSION_DESCENDING)
                .forEach { add("$prefix/opt/$it/lib" to "Homebrew $it") }
        }
        xcodeDeveloperDir()?.trimEnd('/')?.let { developer ->
            add("$developer/Toolchains/XcodeDefault.xctoolchain/usr/lib" to "xcode-select -p")
            add("$developer/usr/lib" to "xcode-select -p")
        }
        add("/Library/Developer/CommandLineTools/usr/lib" to "Xcode command line tools")
        add("/Applications/Xcode.app/Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr/lib" to "Xcode")
    }

    private fun linuxDirectories(): List<Pair<String, String>> = buildList {
        // Debian and Ubuntu: /usr/lib/llvm-18/lib.
        listDirectory("/usr/lib").filter { DEBIAN_LLVM.matches(it) }.sortedWith(VERSION_DESCENDING)
            .forEach { add("/usr/lib/$it/lib" to "apt $it") }
        // Fedora (llvm18 compat packages) and Arch (llvm18): /usr/lib64/llvm18/lib64, /usr/lib/llvm18/lib.
        listDirectory("/usr/lib64").filter { COMPAT_LLVM.matches(it) }.sortedWith(VERSION_DESCENDING)
            .forEach { add("/usr/lib64/$it/lib64" to "system $it") }
        listDirectory("/usr/lib").filter { COMPAT_LLVM.matches(it) }.sortedWith(VERSION_DESCENDING)
            .forEach { add("/usr/lib/$it/lib" to "system $it") }
        LINUX_DIRECTORIES.forEach { add(it to "system library directory") }
    }

    private fun windowsDirectories(): List<Pair<String, String>> = buildList {
        val programFiles = environment("ProgramFiles") ?: "C:\\Program Files"
        add("$programFiles\\LLVM\\bin" to "LLVM installer")
        MSYS2_DIRECTORIES.forEach { add(it to "MSYS2") }
    }

    private fun join(directory: String, name: String): String = directory.trimEnd('/', '\\') + separator + name

    companion object {
        const val ENV_VARIABLE = "LIBCLANG_PATH"
        private val VERSIONED_SO = listOf(Regex("""libclang-\d+(\.\d+)*\.so(\.\d+)*"""), Regex("""libclang\.so\.\d+(\.\d+)+|libclang\.so\.\d{2,}"""))
        private val DEBIAN_LLVM = Regex("""llvm-\d+""")
        private val COMPAT_LLVM = Regex("""llvm\d+""")
        private val HOMEBREW_VERSIONED_LLVM = Regex("""llvm@\d+""")
        private val HOMEBREW_PREFIXES = listOf("/opt/homebrew", "/usr/local")
        private val LINUX_DIRECTORIES = listOf(
            "/usr/lib/x86_64-linux-gnu",
            "/usr/lib/aarch64-linux-gnu",
            "/usr/lib64",
            "/usr/lib",
            "/usr/local/lib",
        )
        private val MSYS2_DIRECTORIES = listOf("C:\\msys64\\clang64\\bin", "C:\\msys64\\ucrt64\\bin", "C:\\msys64\\mingw64\\bin")

        /** Numbers inside names compare as numbers, so `llvm-18` comes before `llvm-9`. */
        internal val VERSION_DESCENDING: Comparator<String> = Comparator<String> { a, b -> compareVersions(a, b) }.reversed()

        private fun compareVersions(a: String, b: String): Int {
            val left = Regex("""\d+""").findAll(a).map { it.value.toLong() }.toList()
            val right = Regex("""\d+""").findAll(b).map { it.value.toLong() }.toList()
            for (i in 0 until minOf(left.size, right.size)) {
                if (left[i] != right[i]) return left[i].compareTo(right[i])
            }
            return if (left.size != right.size) left.size.compareTo(right.size) else a.compareTo(b)
        }
    }
}

private fun listNames(directory: String): List<String> {
    val path = Path(directory)
    if (SystemFileSystem.metadataOrNull(path)?.isDirectory != true) return emptyList()
    return runCatching { SystemFileSystem.list(path).map { it.name } }.getOrDefault(emptyList())
}
