package io.github.pyrlyn.natigen.discovery

import io.github.pyrlyn.natigen.model.Language
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HeaderDiscoveryTest {
    private val root: Path = SystemFileSystem.resolve(SystemTemporaryDirectory).let { Path(it, "natigen-discovery-${Random.nextLong().toULong()}") }

    private fun file(relative: String) {
        val path = Path(root, relative)
        path.parent?.let { SystemFileSystem.createDirectories(it) }
        SystemFileSystem.sink(path).buffered().use { it.writeString("") }
    }

    @Test
    fun walksDirectoriesWithIncludeAndExcludeGlobs() {
        listOf("a.h", "b.hpp", "notes.txt", "sub/c.h", "internal/d.h").forEach(::file)
        val found = HeaderDiscovery().discover(listOf(root.toString()), include = emptyList(), exclude = listOf("internal/**"))
        assertEquals(listOf("a.h", "b.hpp", "sub/c.h"), found.headers.map { it.removePrefix("$root/") })
        assertEquals(listOf(root.toString()), found.inputDirectories)
    }

    @Test
    fun keepsFileOrderAndDropsDuplicates() {
        listOf("x.h", "y.h").forEach(::file)
        val x = Path(root, "x.h").toString()
        val y = Path(root, "y.h").toString()
        assertEquals(listOf(y, x), HeaderDiscovery().discover(listOf(y, x, y), emptyList(), emptyList()).headers)
    }

    @Test
    fun missingInputAndEmptyDirectoryAreErrors() {
        SystemFileSystem.createDirectories(root)
        assertFailsWith<HeaderDiscoveryException> { HeaderDiscovery().discover(listOf("$root/missing.h"), emptyList(), emptyList()) }
        assertFailsWith<HeaderDiscoveryException> { HeaderDiscovery().discover(listOf(root.toString()), emptyList(), emptyList()) }
    }

    @Test
    fun cppExtensionsSelectCpp() {
        assertEquals(Language.C, HeaderDiscovery.detectLanguage(listOf("/a.h")))
        assertEquals(Language.CPP, HeaderDiscovery.detectLanguage(listOf("/a.h", "/b.hpp")))
    }
}
