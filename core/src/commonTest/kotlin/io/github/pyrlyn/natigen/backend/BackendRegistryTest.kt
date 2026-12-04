package io.github.pyrlyn.natigen.backend

import io.github.pyrlyn.natigen.model.ApiModel
import io.github.pyrlyn.natigen.model.Diagnostic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class BackendRegistryTest {
    private class FakeBackend(override val id: String) : Backend {
        override fun options(): List<BackendOption> = emptyList()

        override fun validate(model: ApiModel, config: BackendConfig): List<Diagnostic> = emptyList()

        override fun generate(model: ApiModel, config: BackendConfig): List<GeneratedFile> = emptyList()
    }

    @Test
    fun looksUpByIdAndListsSortedIds() {
        val def = FakeBackend("def")
        val kotlin = FakeBackend("kotlin")
        val registry = BackendRegistry(listOf(kotlin, def))
        assertSame(def, registry["def"])
        assertNull(registry["c-wrapper"])
        assertEquals(listOf("def", "kotlin"), registry.ids)
        assertEquals(listOf(def, kotlin), registry.all)
    }

    @Test
    fun rejectsDuplicateIds() {
        assertFailsWith<IllegalArgumentException> { BackendRegistry(listOf(FakeBackend("def"), FakeBackend("def"))) }
    }

    @Test
    fun configReadsSingleAndRepeatedValues() {
        val config = BackendConfig("out.def", mapOf("package" to listOf("a", "b"), "linker-opt" to listOf("-lz", "-lm")))
        assertEquals("b", config.single("package"))
        assertEquals(listOf("-lz", "-lm"), config.all("linker-opt"))
        assertEquals(emptyList(), config.all("missing"))
        assertNull(config.single("missing"))
    }
}
