package io.github.pyrlyn.natigen.discovery

import io.github.pyrlyn.natigen.model.HeaderRole
import kotlin.test.Test
import kotlin.test.assertEquals

class IncludeLayoutTest {
    private val system = listOf("/sdk/usr/local/include", "/sdk/usr/include")

    @Test
    fun inputUnderSystemRootKeepsOnlyItself() {
        val layout = IncludeLayout(emptyList(), system, listOf("/sdk/usr/include/zlib.h"), emptyList())
        assertEquals(emptyList(), layout.addedIncludeDirectories)
        assertEquals("zlib.h", layout.includeName("/sdk/usr/include/zlib.h"))
        assertEquals(HeaderRole.INPUT, layout.role("/sdk/usr/include/zlib.h"))
        assertEquals(HeaderRole.SYSTEM, layout.role("/sdk/usr/include/zconf.h"))
    }

    @Test
    fun siblingsOfAnInputInALibraryDirectoryAreProject() {
        val layout = IncludeLayout(emptyList(), system, listOf("/sdk/usr/include/curl/curl.h"), emptyList())
        assertEquals("curl/easy.h", layout.includeName("/sdk/usr/include/curl/easy.h"))
        assertEquals(HeaderRole.PROJECT, layout.role("/sdk/usr/include/curl/easy.h"))
        assertEquals(HeaderRole.SYSTEM, layout.role("/sdk/usr/include/stdio.h"))
    }

    @Test
    fun uncoveredInputGetsItsDirectoryAdded() {
        val layout = IncludeLayout(emptyList(), system, listOf("/work/lib/api.h"), emptyList())
        assertEquals(listOf("/work/lib"), layout.addedIncludeDirectories)
        assertEquals("api.h", layout.includeName("/work/lib/api.h"))
    }

    @Test
    fun userIncludeDirectoryNamesNestedInputs() {
        val layout = IncludeLayout(listOf("/work/include"), system, listOf("/work/include/mylib/a.h"), listOf("/work/include/mylib"))
        assertEquals(emptyList(), layout.addedIncludeDirectories)
        assertEquals("mylib/a.h", layout.includeName("/work/include/mylib/a.h"))
        assertEquals(HeaderRole.PROJECT, layout.role("/work/include/mylib/detail/b.h"))
        assertEquals(HeaderRole.SYSTEM, layout.role("/work/include/other/c.h"))
    }

    @Test
    fun multiarchDirectoryNamesHeadersBeforeUsrInclude() {
        val linux = listOf("/usr/local/include", "/usr/include/x86_64-linux-gnu", "/usr/include")
        val layout = IncludeLayout(emptyList(), linux, listOf("/usr/include/x86_64-linux-gnu/curl/curl.h"), emptyList())
        assertEquals("curl/curl.h", layout.includeName("/usr/include/x86_64-linux-gnu/curl/curl.h"))
        assertEquals(HeaderRole.PROJECT, layout.role("/usr/include/x86_64-linux-gnu/curl/easy.h"))
    }
}
