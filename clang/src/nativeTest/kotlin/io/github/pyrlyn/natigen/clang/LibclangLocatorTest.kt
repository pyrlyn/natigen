package io.github.pyrlyn.natigen.clang

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A set of files, with every parent directory implied; `/` or `\` separates segments. */
internal class FakeFileSystem(val files: Set<String>, private val separator: Char = '/') {
    val directories: Set<String> = files.flatMap { file ->
        generateSequence(file.substringBeforeLast(separator)) { it.substringBeforeLast(separator, "").ifEmpty { null } }.toList()
    }.toSet()

    fun exists(path: String): Boolean = path in files || path in directories

    fun list(directory: String): List<String> = (files + directories)
        .filter { it.substringBeforeLast(separator) == directory }
        .map { it.substringAfterLast(separator) }
}

class LibclangLocatorTest {
    private fun locator(
        files: Set<String>,
        host: HostOs = HostOs.LINUX,
        env: Map<String, String> = emptyMap(),
        llvmConfig: String? = null,
        xcode: String? = null,
    ): LibclangLocator {
        val fs = FakeFileSystem(files, if (host == HostOs.WINDOWS) '\\' else '/')
        return LibclangLocator(
            host = host,
            exists = fs::exists,
            isDirectory = { it in fs.directories },
            listDirectory = fs::list,
            environment = { env[it] },
            llvmConfigLibDir = { llvmConfig },
            xcodeDeveloperDir = { xcode },
        )
    }

    @Test
    fun explicitPathWinsAndMayBeADirectory() {
        val files = setOf("/custom/libclang.so", "/usr/lib/llvm-18/lib/libclang.so.1")
        assertEquals("/custom/libclang.so", locator(files).locate("/custom/libclang.so"))
        assertEquals("/custom/libclang.so", locator(files).locate("/custom"))
    }

    @Test
    fun explicitPathThatDoesNotExistIsAnErrorNotAFallback() {
        val files = setOf("/usr/lib/llvm-18/lib/libclang.so.1")
        assertFailsWith<LibclangNotFoundException> { locator(files).locate("/missing/libclang.so") }
        assertFailsWith<LibclangNotFoundException> {
            locator(files + "/empty/readme.txt", env = mapOf(LibclangLocator.ENV_VARIABLE to "/empty")).locate(null)
        }
    }

    @Test
    fun environmentComesBeforeLlvmConfigAndDefaults() {
        val files = setOf("/env/libclang.so", "/llvm/lib/libclang.so")
        val located = locator(files, env = mapOf(LibclangLocator.ENV_VARIABLE to "/env"), llvmConfig = "/llvm/lib").locate(null)
        assertEquals("/env/libclang.so", located)
    }

    @Test
    fun llvmConfigComesBeforeDefaults() {
        val files = setOf("/llvm/lib/libclang.so", "/usr/lib/llvm-18/lib/libclang.so.1")
        assertEquals("/llvm/lib/libclang.so", locator(files, llvmConfig = "/llvm/lib").locate(null))
    }

    @Test
    fun newestAptLlvmIsPreferredAndVersionedNamesAreFound() {
        val files = setOf("/usr/lib/llvm-9/lib/libclang.so.1", "/usr/lib/llvm-18/lib/libclang-18.so.18", "/usr/lib/llvm-14/lib/libclang.so.1")
        assertEquals("/usr/lib/llvm-18/lib/libclang-18.so.18", locator(files).locate(null))
    }

    @Test
    fun versionsCompareAsNumbersNotText() {
        // As text, "libclang-9" sorts after "libclang-18".
        val files = setOf("/opt/l/libclang-9.so", "/opt/l/libclang-18.so")
        assertEquals("/opt/l/libclang-18.so", locator(files, llvmConfig = "/opt/l").locate(null))
    }

    @Test
    fun fedoraAndArchVersionedLibrariesAreFound() {
        assertEquals("/usr/lib64/libclang.so.19.1", locator(setOf("/usr/lib64/libclang.so.19.1", "/usr/lib64/libclang.so.18.1")).locate(null))
        assertEquals("/usr/lib64/llvm18/lib64/libclang.so.18", locator(setOf("/usr/lib64/llvm18/lib64/libclang.so.18")).locate(null))
        assertEquals("/usr/lib/llvm17/lib/libclang.so", locator(setOf("/usr/lib/llvm17/lib/libclang.so")).locate(null))
    }

    @Test
    fun macOsLooksAtHomebrewFirstThenVersionedKegsThenXcode() {
        val files = setOf(
            "/opt/homebrew/opt/llvm@17/lib/libclang.dylib",
            "/opt/homebrew/opt/llvm@19/lib/libclang.dylib",
            "/Applications/Xcode-beta.app/Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr/lib/libclang.dylib",
            "/Library/Developer/CommandLineTools/usr/lib/libclang.dylib",
        )
        val xcode = "/Applications/Xcode-beta.app/Contents/Developer"
        assertEquals("/opt/homebrew/opt/llvm@19/lib/libclang.dylib", locator(files, HostOs.MACOS, xcode = xcode).locate(null))
        assertEquals("/opt/homebrew/opt/llvm/lib/libclang.dylib", locator(files + "/opt/homebrew/opt/llvm/lib/libclang.dylib", HostOs.MACOS).locate(null))
        val withoutBrew = files.filterNot { it.startsWith("/opt/homebrew") }.toSet()
        assertEquals("$xcode/Toolchains/XcodeDefault.xctoolchain/usr/lib/libclang.dylib", locator(withoutBrew, HostOs.MACOS, xcode = xcode).locate(null))
    }

    @Test
    fun windowsLooksInProgramFilesAndMsys2() {
        val files = setOf("C:\\msys64\\clang64\\bin\\libclang.dll")
        assertEquals("C:\\msys64\\clang64\\bin\\libclang.dll", locator(files, HostOs.WINDOWS).locate(null))
        val programFiles = setOf("D:\\Apps\\LLVM\\bin\\libclang.dll", "C:\\msys64\\clang64\\bin\\libclang.dll")
        assertEquals("D:\\Apps\\LLVM\\bin\\libclang.dll", locator(programFiles, HostOs.WINDOWS, env = mapOf("ProgramFiles" to "D:\\Apps")).locate(null))
    }

    @Test
    fun windowsResourceDirectoryIsInLibNextToBin() {
        val files = setOf("C:\\LLVM\\bin\\libclang.dll", "C:\\LLVM\\lib\\clang\\19\\include\\stddef.h")
        assertEquals("C:\\LLVM\\lib\\clang\\19", locator(files, HostOs.WINDOWS).resourceDirectory("C:\\LLVM\\bin\\libclang.dll"))
    }

    @Test
    fun notFoundListsEveryCandidateWithItsSourceAndAFix() {
        val error = assertFailsWith<LibclangNotFoundException> { locator(emptySet(), HostOs.MACOS).locate(null) }
        val message = error.message.orEmpty()
        assertTrue("/opt/homebrew/opt/llvm/lib/libclang.dylib (Homebrew llvm)" in message, message)
        assertTrue("brew install llvm" in message, message)
        assertTrue("--libclang" in message, message)
    }

    @Test
    fun automaticCandidatesThatDoNotLoadAreSkippedWithTheirReason() {
        val files = setOf("/usr/local/opt/llvm/lib/libclang.dylib", "/Library/Developer/CommandLineTools/usr/lib/libclang.dylib")
        val located = locator(files, HostOs.MACOS).load(null) { path -> if ("/usr/local" in path) "wrong architecture" else null }
        assertEquals("/Library/Developer/CommandLineTools/usr/lib/libclang.dylib", located.path)
        assertEquals("Xcode command line tools", located.source)
        assertEquals(listOf("/usr/local/opt/llvm/lib/libclang.dylib" to "wrong architecture"), located.skipped.map { it.candidate.path to it.reason })
    }

    @Test
    fun anExplicitLibraryThatDoesNotLoadIsAnErrorNotAFallback() {
        val files = setOf("/custom/libclang.so", "/usr/lib/llvm-18/lib/libclang.so.1")
        val error = assertFailsWith<LibclangNotFoundException> { locator(files).load("/custom") { "missing symbol clang_x" } }
        assertTrue("--libclang: cannot load /custom/libclang.so: missing symbol clang_x" in error.message.orEmpty(), error.message)
    }

    @Test
    fun whenNothingLoadsTheErrorNamesEveryFailure() {
        val files = setOf("/usr/lib/llvm-18/lib/libclang.so.1")
        val error = assertFailsWith<LibclangNotFoundException> { locator(files).load(null) { "too old" } }
        assertTrue("/usr/lib/llvm-18/lib/libclang.so.1 (apt llvm-18): too old" in error.message.orEmpty(), error.message)
        assertTrue("apt install libclang-dev" in error.message.orEmpty(), error.message)
    }

    @Test
    fun resourceDirectoryIsNewestClangVersionWithBuiltinHeaders() {
        val files = setOf(
            "/llvm/lib/libclang.so",
            "/llvm/lib/clang/9/include/stddef.h",
            "/llvm/lib/clang/18/include/stddef.h",
            "/llvm/lib/clang/19/share/readme",
        )
        val locator = locator(files)
        assertEquals("/llvm/lib/clang/18", locator.resourceDirectory("/llvm/lib/libclang.so"))
        assertNull(locator.resourceDirectory("/other/libclang.so"))
    }
}
