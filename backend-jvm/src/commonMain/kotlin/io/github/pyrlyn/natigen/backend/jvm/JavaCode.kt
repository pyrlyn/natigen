package io.github.pyrlyn.natigen.backend.jvm

/** Small builder for Java source with 4-space indentation. */
internal class JavaCode {
    private val text = StringBuilder()
    private var depth = 0

    fun line(content: String = ""): JavaCode {
        if (content.isNotEmpty()) repeat(depth) { text.append(INDENT) }
        text.append(content).append('\n')
        return this
    }

    fun lines(contents: List<String>): JavaCode = apply { contents.forEach(::line) }

    /** Writes [header], an indented block, and [footer] (`}` by default). */
    fun block(header: String, footer: String = "}", body: JavaCode.() -> Unit): JavaCode {
        line("$header {")
        depth++
        body()
        depth--
        line(footer)
        return this
    }

    fun blank(): JavaCode = line()

    override fun toString(): String = text.toString()

    private companion object {
        const val INDENT = "    "
    }
}

/** Java type and layout expressions for [JavaType]s. */
internal object JavaExpressions {
    const val ADDRESS_LAYOUT = "ValueLayout.ADDRESS"

    /** The Java carrier type in method signatures. */
    fun carrier(type: JavaType): String = when (type) {
        JavaType.Void -> "void"
        is JavaType.Scalar -> type.kind.javaType
        is JavaType.Pointer -> "MemorySegment"
        is JavaType.Record -> "MemorySegment"
        is JavaType.Array, JavaType.Function, is JavaType.Unsupported -> error("no carrier for $type")
    }

    fun layout(type: JavaType, layouts: RecordLayouts, names: RecordNames): String = when (type) {
        is JavaType.Scalar -> type.kind.layout
        is JavaType.Pointer -> ADDRESS_LAYOUT
        is JavaType.Record -> {
            val name = type.name.ifEmpty { type.record?.name.orEmpty() }
            if (names.className(name) != null) {
                names.layoutReference(type)
            } else {
                // Anonymous record defined in place: spell out its layout.
                LayoutRenderer.render(layouts.layoutOf(checkNotNull(type.record)).layout)
            }
        }
        is JavaType.Array -> {
            val element = layout(type.element, layouts, names)
            "MemoryLayout.sequenceLayout(${type.length ?: 0}L, $element)"
        }
        JavaType.Void, JavaType.Function, is JavaType.Unsupported -> error("no layout for $type")
    }

    fun descriptor(result: JavaType, parameters: List<JavaType>, layouts: RecordLayouts, names: RecordNames): String {
        val arguments = parameters.map { layout(it, layouts, names) }
        return if (result == JavaType.Void) {
            "FunctionDescriptor.ofVoid(${arguments.joinToString(", ")})"
        } else {
            "FunctionDescriptor.of(${(listOf(layout(result, layouts, names)) + arguments).joinToString(", ")})"
        }
    }
}

/** Names of the nested classes generated for records. */
internal class RecordNames(records: List<io.github.pyrlyn.natigen.model.Record>) {
    private val names = mutableMapOf<String, String>()

    init {
        val used = mutableSetOf<String>()
        for (record in records.filter { it.name.isNotEmpty() }) {
            var candidate = JavaNames.identifier(record.name)
            while (!used.add(candidate)) candidate += "_"
            names[record.name] = candidate
        }
    }

    fun className(record: String): String? = names[record]

    /** Uses the nested class name chosen by the writer when it had to be renamed. */
    fun rename(record: String, className: String) {
        names[record] = className
    }

    /** `<Nested>.layout` for a record type. */
    fun layoutReference(type: JavaType.Record): String {
        val name = type.name.ifEmpty { type.record?.name.orEmpty() }
        return names[name]?.let { "$it.layout" } ?: error("no nested class for record '$name'")
    }
}
