package io.github.pyrlyn.natigen.backend.jvm

import io.github.pyrlyn.natigen.model.RecordKind
import io.github.pyrlyn.natigen.model.Documentation

/** Renders [Bindings] as one Java source file using the Foreign Function & Memory API (JDK 23+, for `SymbolLookup.findOrThrow`). */
internal class JavaWriter(private val bindings: Bindings, private val includeDocumentation: Boolean = false) {
    private val code = JavaCode()
    private val names = bindings.recordNames
    private val layouts = bindings.layouts

    /**
     * Nested class and interface names. C keeps struct tags, typedefs and functions in different
     * namespaces, Java does not, so a nested name that is taken gets a suffix (`point_callback`).
     */
    private val nestedNames: Map<String, String> = buildMap {
        val used = mutableSetOf(bindings.className)
        // Holder classes of the downcall handles.
        bindings.functions.filter { !it.variadic }.forEach { used += holderName(it.javaName) }
        // A field and a nested type cannot share a name in Java.
        bindings.constants.forEach { used += it.name }
        fun claim(key: String, preferred: String, suffix: String) {
            var candidate = preferred
            if (candidate in used) candidate = "$preferred$suffix"
            while (!used.add(candidate)) candidate += "_"
            put(key, candidate)
        }
        bindings.records.forEach { claim("record:${it.record.name}", it.className, "_record") }
        bindings.records.forEach { names.rename(it.record.name, getValue("record:${it.record.name}")) }
        bindings.callbacks.forEach { claim("callback:${it.name}", it.name, "_callback") }
        bindings.functions.filter { it.variadic }.forEach { claim("variadic:${it.declaration.name}", it.javaName, "_variadic") }
    }

    fun write(): String {
        header()
        code.block("public final class ${bindings.className}", body = {
            line("private ${bindings.className}() {}")
            blank()
            linkerAndLookup()
            constants()
            bindings.records.forEach { record(it, nestedNames.getValue("record:${it.record.name}")) }
            bindings.callbacks.forEach { callback(it, nestedNames.getValue("callback:${it.name}")) }
            bindings.functions.forEach {
                if (it.variadic) variadicInvoker(it, nestedNames.getValue("variadic:${it.declaration.name}")) else function(it)
            }
        })
        return code.toString()
    }

    private fun header() {
        code.line(HEADER_COMMENT)
        if (bindings.packageName.isNotEmpty()) {
            code.blank()
            code.line("package ${bindings.packageName};")
        }
        code.blank()
        IMPORTS.forEach { code.line("import $it;") }
        code.blank()
    }

    private fun linkerAndLookup() {
        code.line("private static final Linker LINKER = Linker.nativeLinker();")
        if (bindings.libraries.isEmpty()) {
            code.line("private static final SymbolLookup SYMBOL_LOOKUP = SymbolLookup.loaderLookup().or(LINKER.defaultLookup());")
        } else {
            code.line("private static final SymbolLookup SYMBOL_LOOKUP = symbolLookup();")
            code.blank()
            code.block("private static SymbolLookup symbolLookup()") {
                val lookups = bindings.libraries.map { library ->
                    val argument = if (isFileName(library)) JavaNames.stringLiteral(library) else "System.mapLibraryName(${JavaNames.stringLiteral(library)})"
                    "SymbolLookup.libraryLookup($argument, Arena.global())"
                } + "SymbolLookup.loaderLookup()" + "LINKER.defaultLookup()"
                // Left-associative chain: a.or(b).or(c).
                val chain = lookups.drop(1).fold(lookups.first()) { accumulated, next -> "$accumulated.or($next)" }
                line("return $chain;")
            }
        }
        code.blank()
        code.block("private static MethodHandle downcall(String name, FunctionDescriptor descriptor)") {
            line("return LINKER.downcallHandle(SYMBOL_LOOKUP.findOrThrow(name), descriptor);")
        }
    }

    /** A library given as a file name or path (`libz.so`, `/opt/lib/libz.dylib`) is passed to the OS as is. */
    private fun isFileName(library: String): Boolean = library.any { it == '.' || it == '/' || it == '\\' }

    private fun constants() {
        if (bindings.constants.isEmpty()) return
        code.blank()
        for (constant in bindings.constants) {
            if (!documentation(constant.documentation)) constant.comment?.let { code.line("/** ${commentText(it)} */") }
            code.line("public static final ${constant.javaType} ${constant.name} = ${constant.literal};")
        }
    }

    // ---- records ----

    private fun record(binding: RecordBinding, className: String) {
        val record = binding.record
        code.blank()
        val kind = if (record.kind == RecordKind.UNION) "Union" else "Struct"
        val doc = when {
            !record.complete -> "Opaque $kind `${record.name}`: declared but never defined; use pointers to it."
            binding.layout.layout.opaque -> "$kind `${record.name}`: ${binding.layout.problems.joinToString("; ")}; exposed as ${record.size} raw bytes."
            else -> "$kind `${record.name}` (${record.size} bytes, alignment ${record.alignment})."
        }
        if (!documentation(record.documentation)) code.line("/** $doc */")
        code.block("public static final class $className") {
            line("private $className() {}")
            blank()
            if (!record.complete) {
                line("/** Size unknown: the record is opaque. */")
                return@block
            }
            line("public static final MemoryLayout layout = ${LayoutRenderer.render(binding.layout.layout)};")
            blank()
            block("public static MemorySegment allocate(SegmentAllocator allocator)") {
                line("return allocator.allocate(layout);")
            }
            blank()
            block("public static MemorySegment asSlice(MemorySegment array, long index)") {
                line("return array.asSlice(layout.byteSize() * index, layout.byteSize());")
            }
            accessors(binding)
        }
    }

    private fun accessors(binding: RecordBinding) {
        val used = mutableSetOf("layout", "allocate", "asSlice")
        for (accessor in binding.layout.accessors) {
            val base = accessorName(accessor.path)
            var name = base
            while (!used.add(name)) name += "_"
            val carrier = JavaExpressions.carrier(accessor.type)
            val layout = memoryLayout(accessor.type, accessor.unaligned)
            val dimensions = accessor.dimensions
            val indexParameters = dimensions?.indices?.joinToString("") { ", long index$it" }.orEmpty()
            val offset = offsetExpression(accessor.offset, dimensions, accessor.type.byteSize)
            code.blank()
            documentation(accessor.documentation)
            code.block("public static $carrier $name(MemorySegment struct$indexParameters)") {
                line("return struct.get($layout, $offset);")
            }
            code.blank()
            documentation(accessor.documentation)
            code.block("public static void $name(MemorySegment struct$indexParameters, $carrier value)") {
                line("struct.set($layout, $offset, value);")
            }
        }
    }

    private fun accessorName(path: List<String>): String = JavaNames.identifier(path.joinToString("$") { JavaNames.identifier(it) })

    /** `OFFSET + ((index0 * n1) + index1) * elementSize` for arrays. */
    private fun offsetExpression(offset: Long, dimensions: List<Long>?, elementSize: Long): String {
        if (dimensions == null) return "${offset}L"
        var index = "index0"
        for (dimension in 1 until dimensions.size) {
            index = "($index * ${dimensions[dimension]}L + index$dimension)"
        }
        val scaled = if (elementSize == 1L) index else "$index * ${elementSize}L"
        return if (offset == 0L) scaled else "${offset}L + $scaled"
    }

    private fun memoryLayout(type: JavaType, unaligned: Boolean): String {
        val layout = when (type) {
            is JavaType.Scalar -> type.kind.layout
            is JavaType.Pointer -> JavaExpressions.ADDRESS_LAYOUT
            else -> error("no memory access layout for $type")
        }
        return if (unaligned && type.alignment > 1) "$layout.withByteAlignment(1)" else layout
    }

    // ---- callbacks ----

    private fun callback(callback: Callback, interfaceName: String) {
        code.blank()
        val returnsInMemory = callback.result is JavaType.Record
        code.line("/** A C function pointer `${signatureComment(callback)}`. */")
        code.block("public interface $interfaceName") {
            val parameters = callback.parameters.mapIndexed { index, type -> "${JavaExpressions.carrier(type)} arg$index" }
            val allocator = if (returnsInMemory) listOf("SegmentAllocator allocator") else emptyList()
            line("${if (returnsInMemory) "MemorySegment" else JavaExpressions.carrier(callback.result)} invoke(${(allocator + parameters).joinToString(", ")});")
            blank()
            val descriptor = descriptor(callback.result, callback.parameters)
            line("FunctionDescriptor DESCRIPTOR = $descriptor;")
            blank()
            upcall(callback, interfaceName, returnsInMemory)
            blank()
            downcallInvoke(callback, returnsInMemory)
        }
    }

    /**
     * Header text inside a Java comment: a star followed by a slash would end the comment, and
     * javac decodes backslash-u escapes even in comments, so a malformed one would not compile.
     */
    private fun commentText(text: String): String = text.replace("*/", "*&#47;").replace("\\u", "\\\\u")

    /** Header text is plain text, never JavaDoc HTML, inline tags, or javac Unicode escapes. */
    private fun docEscape(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("@", "&#64;").replace("\\", "&#92;").replace("*/", "*&#47;")

    private fun documentation(doc: Documentation?, tags: List<Pair<String, String>> = emptyList()): Boolean {
        if (!includeDocumentation || doc == null) return false
        code.line("/**")
        (doc.description.ifBlank { doc.brief }).lines().forEach { code.line(" * ${docEscape(it)}") }
        tags.forEach { (tag, text) -> code.line(" * $tag ${docEscape(text).replace('\n', ' ')}") }
        // Preserve the header's deprecation note without introducing Java API annotations or semantics.
        doc.deprecated?.let { code.line(" * Deprecated in the C header: ${docEscape(it).replace('\n', ' ')}") }
        code.line(" */")
        return true
    }

    private fun functionDocumentation(binding: FunctionBinding) {
        val doc = binding.declaration.documentation ?: return
        val tags = buildList {
            for ((i, parameter) in binding.declaration.parameters.withIndex()) {
                val text = doc.parameters[parameter.name] ?: parameter.documentation?.description ?: continue
                add("@param ${binding.parameters[i].name}" to text)
            }
            if (binding.result != JavaType.Void) doc.returns?.let { add("@return" to it) }
        }
        documentation(doc, tags)
    }

    private fun signatureComment(callback: Callback): String =
        callback.parameters.joinToString(", ", prefix = "(", postfix = ")") { typeComment(it) } + " -> " + typeComment(callback.result)

    private fun typeComment(type: JavaType): String = when (type) {
        JavaType.Void -> "void"
        is JavaType.Scalar -> type.kind.javaType
        is JavaType.Pointer -> "pointer"
        is JavaType.Record -> type.name.ifEmpty { "record" }
        else -> type.toString()
    }

    private fun upcall(callback: Callback, interfaceName: String, returnsInMemory: Boolean) {
        val resultClass = if (returnsInMemory) "MemorySegment" else javaClass(callback.result)
        val parameterClasses = (if (returnsInMemory) listOf("SegmentAllocator.class") else emptyList()) +
            callback.parameters.map { "${javaClass(it)}.class" }
        code.line("/** Creates a function pointer that calls [callback]; it lives as long as [arena]. */")
        code.block("static MemorySegment allocate($interfaceName callback, Arena arena)") {
            code.block("try") {
            line("MethodHandle target = MethodHandles.lookup().findVirtual($interfaceName.class, \"invoke\",")
            val methodType = (listOf("$resultClass.class") + parameterClasses).joinToString(", ")
            line("MethodType.methodType($methodType)).bindTo(callback);")
            line("return LINKER.upcallStub(target, DESCRIPTOR, arena);")
            }
            code.block("catch (ReflectiveOperationException e)") {
                line("throw new AssertionError(e);")
            }
        }
    }

    private fun downcallInvoke(callback: Callback, returnsInMemory: Boolean) {
        val parameters = callback.parameters.mapIndexed { index, type -> "${JavaExpressions.carrier(type)} arg$index" }
        val allocator = if (returnsInMemory) listOf("SegmentAllocator allocator") else emptyList()
        val result = if (returnsInMemory) "MemorySegment" else JavaExpressions.carrier(callback.result)
        val arguments = (if (returnsInMemory) listOf("allocator") else emptyList()) + callback.parameters.indices.map { "arg$it" }
        code.line("/** Calls the C function pointer [function]. */")
        code.block("static $result invoke(MemorySegment function${(allocator + parameters).joinToString("") { ", $it" }})") {
            downcallBody("LINKER.downcallHandle(function, DESCRIPTOR)", arguments.joinToString(", "), result)
        }
    }

    private fun javaClass(type: JavaType): String = when (val carrier = JavaExpressions.carrier(type)) {
        "void" -> "void"
        else -> carrier
    }

    // ---- functions ----

    private fun function(binding: FunctionBinding) {
        code.blank()
        val name = binding.javaName
        val descriptor = descriptor(binding.result, binding.parameters.map { it.type })
        code.block("private static final class ${holderName(name)}") {
            line("static final MethodHandle HANDLE = downcall(${JavaNames.stringLiteral(binding.declaration.name)}, $descriptor);")
        }
        code.blank()
        val signature = signatureParameters(binding)
        val result = if (binding.returnsInMemory) "MemorySegment" else JavaExpressions.carrier(binding.result)
        functionDocumentation(binding)
        code.block("public static $result $name($signature)") {
            invocation(binding, "${holderName(name)}.HANDLE")
        }
    }

    private fun holderName(name: String): String = "${name}_HANDLE"

    private fun signatureParameters(binding: FunctionBinding): String {
        val allocator = if (binding.returnsInMemory) listOf("SegmentAllocator allocator") else emptyList()
        return (allocator + binding.parameters.map { "${JavaExpressions.carrier(it.type)} ${it.name}" }).joinToString(", ")
    }

    private fun arguments(binding: FunctionBinding): String {
        val allocator = if (binding.returnsInMemory) listOf("allocator") else emptyList()
        return (allocator + binding.parameters.map { it.name }).joinToString(", ")
    }

    private fun invocation(binding: FunctionBinding, handle: String) {
        val result = if (binding.returnsInMemory) "MemorySegment" else JavaExpressions.carrier(binding.result)
        downcallBody(handle, arguments(binding), result)
    }

    /** `try { return (T) handle.invokeExact(args); } catch (Throwable t) { throw new AssertionError(...); }` */
    private fun downcallBody(handle: String, arguments: String, result: String) {
        code.block("try") {
            val call = "$handle.invokeExact($arguments)"
            line(if (result == "void") "$call;" else "return ($result) $call;")
        }
        code.block("catch (Throwable t)") {
            line("throw new AssertionError(\"$UNREACHABLE\", t);")
        }
    }

    private fun variadicInvoker(binding: FunctionBinding, className: String) {
        code.blank()
        val name = className
        val descriptor = descriptor(binding.result, binding.parameters.map { it.type })
        code.line("/** Variadic C function `${binding.declaration.name}`; create an invoker for each set of variadic argument layouts. */")
        code.block("public static final class $name") {
            line("private static final FunctionDescriptor BASE_DESCRIPTOR = $descriptor;")
            line("private static final MemorySegment ADDRESS = SYMBOL_LOOKUP.findOrThrow(${JavaNames.stringLiteral(binding.declaration.name)});")
            blank()
            line("private final MethodHandle handle;")
            line("private final MethodHandle spreader;")
            blank()
            block("private $name(MethodHandle handle, MethodHandle spreader)") {
                line("this.handle = handle;")
                line("this.spreader = spreader;")
            }
            blank()
            code.block("public static $name makeInvoker(MemoryLayout... variadicLayouts)") {
                line("FunctionDescriptor descriptor = BASE_DESCRIPTOR.appendArgumentLayouts(variadicLayouts);")
                line("Linker.Option firstVariadic = Linker.Option.firstVariadicArg(BASE_DESCRIPTOR.argumentLayouts().size());")
                line("MethodHandle handle = LINKER.downcallHandle(ADDRESS, descriptor, firstVariadic);")
                line("MethodHandle spreader = handle.asSpreader(Object[].class, variadicLayouts.length);")
                line("return new $name(handle, spreader);")
            }
            blank()
            block("public MethodHandle handle()") {
                line("return handle;")
            }
            blank()
            val signature = signatureParameters(binding)
            val result = if (binding.returnsInMemory) "MemorySegment" else JavaExpressions.carrier(binding.result)
            val fixedArguments = arguments(binding)
            functionDocumentation(binding)
            code.block("public $result apply($signature${if (signature.isEmpty()) "" else ", "}Object... variadicArguments)") {
                code.block("try") {
                    val call = "spreader.invokeExact(${if (fixedArguments.isEmpty()) "" else "$fixedArguments, "}variadicArguments)"
                    line(if (result == "void") "$call;" else "return ($result) $call;")
                }
                code.block("catch (IllegalArgumentException | ClassCastException e)") {
                    line("throw e;")
                }
                code.block("catch (Throwable t)") {
                    line("throw new AssertionError(\"$UNREACHABLE\", t);")
                }
            }
        }
    }

    private fun descriptor(result: JavaType, parameters: List<JavaType>): String =
        JavaExpressions.descriptor(result, parameters, layouts, names)

    private companion object {
        const val UNREACHABLE = "should not reach here"
        const val HEADER_COMMENT = "// Generated by natigen (jvm backend). Do not edit; regenerate instead."
        val IMPORTS = listOf(
            "java.lang.foreign.Arena",
            "java.lang.foreign.FunctionDescriptor",
            "java.lang.foreign.Linker",
            "java.lang.foreign.MemoryLayout",
            "java.lang.foreign.MemorySegment",
            "java.lang.foreign.SegmentAllocator",
            "java.lang.foreign.SymbolLookup",
            "java.lang.foreign.ValueLayout",
            "java.lang.invoke.MethodHandle",
            "java.lang.invoke.MethodHandles",
            "java.lang.invoke.MethodType",
        )
    }
}
