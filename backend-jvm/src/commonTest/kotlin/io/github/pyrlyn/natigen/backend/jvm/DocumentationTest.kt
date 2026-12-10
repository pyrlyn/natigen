package io.github.pyrlyn.natigen.backend.jvm

import io.github.pyrlyn.natigen.backend.BackendConfig
import io.github.pyrlyn.natigen.model.Documentation
import kotlin.test.*

class DocumentationTest {
    @Test
    fun escapesHeaderTextAndUsesActualJavaParameterNames() {
        val raw = "/// Literal <b> & */ \\u002a {@code value}.\n/// @param class Input.\n/// @return Output.\n/// @deprecated Use next."
        val doc = Documentation.fromClang(raw, "")
        val f = function("documented", int, "class" to int).copy(documentation = doc)
        val api = model { it.copy(functions = listOf(f)) }
        val config = BackendConfig("Api.java", emptyMap())
        val backend = JvmBackend()
        val plain = backend.generate(api, config).single().content
        val source = backend.generate(api, config.copy(values = mapOf("documentation" to listOf("javadoc")))).single().content
        assertFalse(plain.contains("Literal"))
        assertContains(source, "Literal &lt;b&gt; &amp; *&#47; &#92;u002a {&#64;code value}.")
        assertContains(source, "@param class_ Input.")
        assertContains(source, "@return Output.")
        assertContains(source, "Deprecated in the C header: Use next.")
        assertContains(source, "public static int documented(int class_)")
    }
    @Test
    fun documentsActualRecordAccessorsAndEnumConstant() {
        fun doc(text: String) = Documentation.fromClang("/// $text", text)
        val record = struct("item", 4, 4, field("count", int).copy(documentation = doc("Number of items.")))
            .copy(documentation = doc("A record."))
        val mode = enum("mode", int, "MODE_READY" to 1).let { it.copy(constants = listOf(it.constants.single().copy(documentation = doc("Ready.")))) }
        val api = model { it.copy(records = listOf(record), enums = listOf(mode)) }
        val backend = JvmBackend()
        val config = BackendConfig("Api.java", mapOf("documentation" to listOf("javadoc")))
        val source = backend.generate(api, config).single().content
        assertContains(source, "A record.")
        assertEquals(2, Regex("Number of items\\.").findAll(source).count())
        assertContains(source, "Ready.")
        assertContains(source, "public static final int MODE_READY = 1;")
    }
}
