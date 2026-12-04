package io.github.pyrlyn.natigen.backend.def

import kotlin.test.Test
import kotlin.test.assertEquals

class DefWriterTest {
    private val empty = DefFile(
        headers = listOf("a.h"),
        headerFilter = listOf("a.h"),
        packageName = "a",
        compilerOptions = emptyList(),
        platformCompilerOptions = emptyMap(),
        linkerOptions = emptyList(),
        platformLinkerOptions = emptyMap(),
        staticLibraries = emptyList(),
        libraryPaths = emptyList(),
        excludedFunctions = emptyList(),
        strictEnums = emptyList(),
        nonStrictEnums = emptyList(),
    )

    @Test
    fun omitsEmptyKeys() {
        assertEquals("${DefWriter.HEADER_COMMENT}\nheaders = a.h\nheaderFilter = a.h\npackage = a\n", DefWriter.write(empty))
    }

    @Test
    fun writesEveryKeyInFixedOrderWithSortedPlatforms() {
        val def = empty.copy(
            compilerOptions = listOf("-DX"),
            platformCompilerOptions = mapOf("osx" to listOf("-DMAC"), "linux" to listOf("-DLINUX")),
            linkerOptions = listOf("-lz"),
            platformLinkerOptions = mapOf("linux" to listOf("-ldl")),
            staticLibraries = listOf("libz.a"),
            libraryPaths = listOf("/lib"),
            excludedFunctions = listOf("f"),
            strictEnums = listOf("color"),
            nonStrictEnums = listOf("flags"),
        )
        val keys = DefWriter.write(def).lines().drop(1).filter { it.isNotEmpty() }.map { it.substringBefore(" =") }
        assertEquals(
            listOf(
                "headers", "headerFilter", "package", "compilerOpts", "compilerOpts.linux", "compilerOpts.osx",
                "linkerOpts", "linkerOpts.linux", "staticLibraries", "libraryPaths", "excludedFunctions",
                "strictEnums", "nonStrictEnums",
            ),
            keys,
        )
    }

    @Test
    fun quotesValuesWithSpacesQuotesOrBackslashes() {
        assertEquals("-lz", DefWriter.quote("-lz"))
        assertEquals("\"-L/opt/my lib\"", DefWriter.quote("-L/opt/my lib"))
        assertEquals("\"-DNAME=\\\"x\\\"\"", DefWriter.quote("-DNAME=\"x\""))
        assertEquals("\"C:\\\\x\"", DefWriter.quote("C:\\x"))
    }
}
