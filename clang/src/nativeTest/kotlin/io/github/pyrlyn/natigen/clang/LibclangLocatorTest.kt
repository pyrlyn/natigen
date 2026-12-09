package io.github.pyrlyn.natigen.clang

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibclangLocatorTest {
    private class FakeFileSystem(files: Set<String>) {
        val files = files
        val directories: Set<String> = files.flatMap { file ->
            generateSequence(file.substringBeforeLast('/')) { it.substringBeforeLast('/', "").ifEmpty { null } }.toList()
        }.toSet()

        fun list(directory: String): List<String> =
            files.filter { it.substringBeforeLast('/') == directory }.map { it.substringAfterLast('/') } +
                directories.filter { it.substringBeforeLast('/') == directory }.map { it.substringAfterLast('/') }
    }

    private fun locator(
        files: Set<String>,
        macOs: Boolean = false,
        env: Map<String, String> = emptyMap(),
        llvmConfig: String? = null,
    ): LibclangLocator {
        val fs = FakeFileSystem(files)
        return LibclangLocator(
            isMacOs = macOs,
            exists = { it in fs.files || it in fs.directories },
            isDirectory = { it in fs.directories },
            listDirectory = fs::list,
            environment = { env[it] },
            llvmConfigLibDir = { llvmConfig },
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
    fun versionedHomebrewKegsAreFoundNewestFirstAndUnversionedWins() {
        val llvm18 = "/opt/homebrew/opt/llvm@18/lib/libclang.dylib"
        assertEquals(llvm18, locator(setOf(llvm18), macOs = true).locate(null))
        val llvm21 = "/opt/homebrew/opt/llvm@21/lib/libclang.dylib"
        assertEquals(llvm21, locator(setOf(llvm18, llvm21), macOs = true).locate(null))
        val unversioned = "/opt/homebrew/opt/llvm/lib/libclang.dylib"
        assertEquals(unversioned, locator(setOf(llvm18, llvm21, unversioned), macOs = true).locate(null))
    }

    @Test
    fun macOsLooksAtHomebrewFirst() {
        val files = setOf("/opt/homebrew/opt/llvm/lib/libclang.dylib", "/Library/Developer/CommandLineTools/usr/lib/libclang.dylib")
        assertEquals("/opt/homebrew/opt/llvm/lib/libclang.dylib", locator(files, macOs = true).locate(null))
    }

    @Test
    fun notFoundListsEveryCandidate() {
        val error = assertFailsWith<LibclangNotFoundException> { locator(emptySet(), macOs = true).locate(null) }
        assertTrue("/opt/homebrew/opt/llvm/lib/libclang.dylib" in error.message.orEmpty())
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
