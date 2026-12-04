package io.github.pyrlyn.natigen.backend.def

import io.github.pyrlyn.natigen.backend.BackendConfig
import io.github.pyrlyn.natigen.model.CppDeclaration
import io.github.pyrlyn.natigen.model.CppKind
import io.github.pyrlyn.natigen.model.FloatingKind
import io.github.pyrlyn.natigen.model.FunctionDecl
import io.github.pyrlyn.natigen.model.Header
import io.github.pyrlyn.natigen.model.HeaderRole
import io.github.pyrlyn.natigen.model.NamedKind
import io.github.pyrlyn.natigen.model.Parameter
import io.github.pyrlyn.natigen.model.Severity
import io.github.pyrlyn.natigen.model.TypeRef
import io.github.pyrlyn.natigen.model.Typedef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DefBackendTest {
    private val backend = DefBackend()

    private fun generate(config: BackendConfig, model: io.github.pyrlyn.natigen.model.ApiModel = model()): String =
        backend.generate(model, config).single().content

    @Test
    fun headersKeepInputOrderAndFilterIsSortedWithoutSystemHeaders() {
        val headers = listOf(
            Header("/lib/z.h", "lib/z.h", HeaderRole.INPUT),
            Header("/lib/a.h", "lib/a.h", HeaderRole.INPUT),
            Header("/lib/m.h", "lib/m.h", HeaderRole.PROJECT),
            Header("/usr/include/stdio.h", "stdio.h", HeaderRole.SYSTEM),
        )
        val text = generate(BackendConfig("out/lib.def", emptyMap()), model(headers))
        assertTrue("headers = lib/z.h lib/a.h\n" in text, text)
        assertTrue("headerFilter = lib/a.h lib/m.h lib/z.h\n" in text, text)
    }

    @Test
    fun packageDefaultsToSanitizedOutputName() {
        assertTrue("package = libfoo_2\n" in generate(BackendConfig("build/libfoo-2.def", emptyMap())))
        assertTrue("package = _3d\n" in generate(BackendConfig("3d.def", emptyMap())))
        assertTrue("package = org.x\n" in generate(BackendConfig("a.def", mapOf(DefBackend.PACKAGE to listOf("org.x")))))
    }

    @Test
    fun enumsSplitIntoStrictAndNonStrict() {
        val text = generate(BackendConfig("a.def", emptyMap()), model { it.copy(enums = listOf(enumOf("perm", 1, 2, 4), enumOf("color", 0, 1, 2), enumOf("", 1, 2, 4))) })
        assertTrue("strictEnums = color\n" in text, text)
        assertTrue("nonStrictEnums = perm\n" in text, text)
    }

    @Test
    fun unbindableFunctionsAreExcludedThroughTypedefChains() {
        val longDouble = TypeRef.Unsupported("long double")
        val model = model {
            it.copy(
                typedefs = listOf(Typedef("wide", longDouble, HERE), Typedef("wider", TypeRef.Named("wide", NamedKind.TYPEDEF), HERE)),
                functions = listOf(
                    FunctionDecl("ok", TypeRef.Floating(FloatingKind.DOUBLE), emptyList(), false, HERE),
                    FunctionDecl("chained", TypeRef.Void, listOf(Parameter("v", TypeRef.Pointer(TypeRef.Named("wider", NamedKind.TYPEDEF), false))), false, HERE),
                ),
            )
        }
        val config = BackendConfig("a.def", mapOf(DefBackend.EXCLUDE_FUNCTION to listOf("zeta")))
        assertTrue("excludedFunctions = chained zeta\n" in generate(config, model))
        val diagnostics = backend.validate(model, config)
        assertEquals(listOf(Severity.WARNING), diagnostics.map { it.severity })
    }

    @Test
    fun cppDeclarationsAreErrorsWithLocations() {
        val model = model { it.copy(cppDeclarations = listOf(CppDeclaration("Widget", CppKind.CLASS, HERE))) }
        val diagnostic = backend.validate(model, BackendConfig("a.def", emptyMap())).single()
        assertEquals(Severity.ERROR, diagnostic.severity)
        assertTrue(diagnostic.render().startsWith("/lib/a.h:1:1: error: C++ class 'Widget' is not supported"), diagnostic.render())
    }

    @Test
    fun badPackageAndPlatformFlagsAreErrors() {
        val config = BackendConfig(
            "a.def",
            mapOf(DefBackend.PACKAGE to listOf("1bad"), DefBackend.PLATFORM_LINKER_OPT to listOf("-lz", "linux:-ldl")),
        )
        val messages = backend.validate(model(), config).map { it.message }
        assertEquals(2, messages.size, messages.toString())
        assertTrue(messages.any { "invalid Kotlin package name" in it })
        assertTrue(messages.any { "expects PLATFORM:FLAG" in it && "-lz" in it })
    }

    @Test
    fun outputIsDeterministic() {
        val config = BackendConfig("a.def", mapOf(DefBackend.LINKER_OPT to listOf("-lz")))
        assertEquals(generate(config), generate(config))
    }
}
