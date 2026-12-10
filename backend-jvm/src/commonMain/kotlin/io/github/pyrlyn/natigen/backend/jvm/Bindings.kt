package io.github.pyrlyn.natigen.backend.jvm

import io.github.pyrlyn.natigen.model.ApiModel
import io.github.pyrlyn.natigen.model.Documentation
import io.github.pyrlyn.natigen.model.Diagnostic
import io.github.pyrlyn.natigen.model.FunctionDecl
import io.github.pyrlyn.natigen.model.Record
import io.github.pyrlyn.natigen.model.Severity
import io.github.pyrlyn.natigen.model.SourceLocation
import io.github.pyrlyn.natigen.model.TypeRef

/** A record with a nested class in the generated source. */
internal data class RecordBinding(val record: Record, val className: String, val layout: RecordLayout)

/** An integer constant: an enum constant or a literal object-like macro. */
internal data class ConstantBinding(val name: String, val javaType: String, val literal: String, val comment: String?, val documentation: Documentation? = null)

/** Everything the writer needs, plus the diagnostics of what was left out. */
internal class Bindings(
    val packageName: String,
    val className: String,
    val libraries: List<String>,
    val constants: List<ConstantBinding>,
    val records: List<RecordBinding>,
    val callbacks: List<Callback>,
    val functions: List<FunctionBinding>,
    val diagnostics: List<Diagnostic>,
    val layouts: RecordLayouts,
    val recordNames: RecordNames,
)

/** Decides what the JVM backend binds and reports the rest, the same way for `validate` and `generate`. */
internal class BindingPlanner(
    private val model: ApiModel,
    private val packageName: String,
    private val className: String,
    private val libraries: List<String>,
    private val excludedFunctions: Set<String>,
) {
    private val types = TypeResolver(model, CAbi.of(model.target))
    private val layouts = RecordLayouts(types)
    private val diagnostics = mutableListOf<Diagnostic>()

    fun plan(): Bindings {
        for (declaration in model.cppDeclarations) {
            val message = "${declaration.kind.description} '${declaration.name}' is not supported: the jvm backend binds C only; " +
                "expose it through an extern \"C\" API or parse the header as C with --language c"
            diagnostics += Diagnostic(Severity.ERROR, message, declaration.location)
        }
        val namedRecords = model.records.filter { it.name.isNotEmpty() }
        val recordNames = RecordNames(namedRecords)
        val records = namedRecords.mapNotNull { record -> recordBinding(record, recordNames) }
        val callbacks = CallbackCollector(types)
        callbacks.nameTypedefs(model.typedefs)
        val functions = model.functions.filter { it.name !in excludedFunctions }.mapNotNull { functionBinding(it, callbacks) }
        for (record in model.records) collectFieldCallbacks(record, callbacks)
        val constants = constants()
        return Bindings(
            packageName = packageName,
            className = className,
            libraries = libraries,
            constants = constants,
            records = records,
            callbacks = callbacks.all,
            functions = functions,
            diagnostics = diagnostics.toList(),
            layouts = layouts,
            recordNames = recordNames,
        )
    }

    /** Function pointers stored in record fields get a callback interface too. */
    private fun collectFieldCallbacks(record: Record, callbacks: CallbackCollector) {
        for (field in record.fields) {
            callbacks.callbackFor(field.type)
            (field.type as? TypeRef.InlineRecord)?.let { collectFieldCallbacks(it.record, callbacks) }
        }
    }

    private fun recordBinding(record: Record, names: RecordNames): RecordBinding? {
        val className = names.className(record.name) ?: return null
        val layout = layouts.layoutOf(record)
        if (record.complete && layout.layout.opaque) {
            warn("layout of ${record.kind.keyword} '${record.name}' is not reproduced (${layout.problems.joinToString("; ")}); " +
                "emitting a byte sequence of ${record.size} bytes without field accessors", record.location)
        }
        return RecordBinding(record, className, layout)
    }

    private fun functionBinding(function: FunctionDecl, callbacks: CallbackCollector): FunctionBinding? {
        val result = types.resolve(function.result)
        val parameters = function.parameters.mapIndexed { index, parameter ->
            callbacks.callbackFor(parameter.type)
            BoundParameter(parameterName(parameter.name, index, function), types.resolve(parameter.type))
        }
        callbacks.callbackFor(function.result)
        val reason = unboundReason(function, result, parameters.map { it.type })
        if (reason != null) {
            warn("function '${function.name}' is not bound: $reason", function.location)
            return null
        }
        return FunctionBinding(function, JavaNames.identifier(function.name), result, parameters, function.variadic)
    }

    private fun unboundReason(function: FunctionDecl, result: JavaType, parameters: List<JavaType>): String? {
        problem(result, returned = true)?.let { return it }
        parameters.forEachIndexed { index, type ->
            problem(type, returned = false)?.let { return "parameter '${function.parameters[index].name.ifEmpty { "#${index + 1}" }}' $it" }
        }
        return null
    }

    /** Why [type] cannot cross the FFM boundary, phrased as a predicate. */
    private fun problem(type: JavaType, returned: Boolean): String? = when (type) {
        is JavaType.Unsupported -> "uses unsupported type ${type.reason}"
        is JavaType.Array -> "is an array, which C cannot ${if (returned) "return" else "pass"} by value"
        JavaType.Function -> "is a function, which C cannot pass by value"
        is JavaType.Record -> when {
            type.record == null || !type.record.complete -> "uses incomplete ${if (type.name.isEmpty()) "record" else "record '${type.name}'"} by value"
            layouts.layoutOf(type.record).layout.opaque -> "uses ${type.record.kind.keyword} '${type.name}' by value, whose layout is not reproduced"
            else -> null
        }
        JavaType.Void, is JavaType.Scalar, is JavaType.Pointer -> null
    }

    /** Java parameter names: unnamed C parameters become `argN`, and duplicates or `allocator` get the index. */
    private fun parameterName(name: String, index: Int, function: FunctionDecl): String {
        val base = if (name.isEmpty()) "$UNNAMED_PARAMETER$index" else JavaNames.identifier(name)
        val previous = function.parameters.take(index).mapIndexed { i, parameter ->
            if (parameter.name.isEmpty()) "$UNNAMED_PARAMETER$i" else JavaNames.identifier(parameter.name)
        }
        return if (base in previous || base == ALLOCATOR_PARAMETER) "$base$index" else base
    }

    private fun constants(): List<ConstantBinding> {
        val result = mutableListOf<ConstantBinding>()
        val used = mutableSetOf<String>()
        for (enum in model.enums) {
            val underlying = types.resolve(enum.integerType) as? JavaType.Scalar
            if (underlying == null) {
                warn("enum '${enum.name.ifEmpty { "<anonymous>" }}' is not bound: unsupported underlying type", enum.location)
                continue
            }
            for (constant in enum.constants) {
                val name = JavaNames.identifier(constant.name)
                if (!used.add(name)) continue
                result += ConstantBinding(name, underlying.kind.javaType, integerLiteral(constant.value, underlying), null, constant.documentation ?: enum.documentation)
            }
        }
        for (macro in model.macros) {
            val constant = MacroLiterals.translate(macro.name, macro.body) ?: continue
            val name = JavaNames.identifier(constant.name)
            if (!used.add(name)) continue
            result += ConstantBinding(name, constant.javaType, constant.literal, "#define ${macro.name} ${macro.body}", macro.documentation)
        }
        return result
    }

    /** Enum values of unsigned types are stored bit-for-bit; print them as the Java carrier sees them. */
    private fun integerLiteral(value: Long, scalar: JavaType.Scalar): String {
        val suffix = if (scalar.kind == ScalarKind.LONG) "L" else ""
        if (scalar.kind == ScalarKind.LONG && value < 0 && scalar.unsigned) {
            return "0x${value.toULong().toString(HEX_RADIX)}L"
        }
        if (scalar.kind == ScalarKind.INT && scalar.unsigned) {
            val bits = value.toULong() and UNSIGNED_INT_MASK.toULong()
            if (bits > Int.MAX_VALUE.toULong()) return "(int) 0x${bits.toString(HEX_RADIX)}L"
        }
        // Java rejects an int literal outside the carrier's range without a narrowing cast.
        if (scalar.kind == ScalarKind.BYTE && value !in Byte.MIN_VALUE..Byte.MAX_VALUE) return "(byte) $value"
        if (scalar.kind == ScalarKind.SHORT && value !in Short.MIN_VALUE..Short.MAX_VALUE) return "(short) $value"
        return "$value$suffix"
    }

    private fun warn(message: String, location: SourceLocation?) {
        diagnostics += Diagnostic(Severity.WARNING, message, location)
    }

    private companion object {
        const val UNNAMED_PARAMETER = "arg"
        const val ALLOCATOR_PARAMETER = "allocator"
        const val HEX_RADIX = 16
        const val UNSIGNED_INT_MASK = 0xFFFF_FFFFL
    }
}
