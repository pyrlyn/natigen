package io.github.pyrlyn.natigen.backend.jvm

import io.github.pyrlyn.natigen.model.TypeRef

/** A C function type used through a pointer, bound as a nested functional interface with upcall/downcall helpers. */
internal data class Callback(
    /** Nested interface name, from the typedef when there is one. */
    val name: String,
    val result: JavaType,
    val parameters: List<JavaType>,
)

/** Finds the function-pointer types of the model and names them. */
internal class CallbackCollector(private val types: TypeResolver) {
    private val callbacks = linkedMapOf<String, Callback>()

    /** Interface names taken from typedefs, by signature key; filled by [nameTypedefs]. */
    private val typedefNames = mutableMapOf<String, String>()
    private var anonymousCount = 0

    val all: List<Callback> get() = callbacks.values.toList()

    /**
     * The callback for a pointer to a function, or null when [type] is not a function pointer.
     */
    fun callbackFor(type: TypeRef): Callback? {
        val signature = functionBehindPointer(type) ?: return null
        val result = types.resolve(signature.result)
        val parameters = signature.parameters.map(types::resolve)
        val key = signatureKey(result, parameters)
        callbacks[key]?.let { return it }
        // Variadic function pointers and signatures FFM cannot express get no interface.
        if (signature.variadic || (listOf(result) + parameters).any { !crossesBoundary(it) }) return null
        val name = typedefNames[key] ?: nextAnonymousName()
        return Callback(uniqueName(name), result, parameters).also { callbacks[key] = it }
    }

    /** Lets typedefs of function pointers and of function types name their callback interface. */
    fun nameTypedefs(typedefs: List<io.github.pyrlyn.natigen.model.Typedef>) {
        for (typedef in typedefs) {
            val signature = types.functionPointerSignature(typedef.target)
                ?: (types.canonicalType(typedef.target) as? TypeRef.Function)
                ?: continue
            val key = signatureKey(types.resolve(signature.result), signature.parameters.map(types::resolve))
            if (key !in typedefNames) typedefNames[key] = JavaNames.identifier(typedef.name)
        }
    }

    private fun crossesBoundary(type: JavaType): Boolean = when (type) {
        JavaType.Void, is JavaType.Scalar, is JavaType.Pointer -> true
        is JavaType.Record -> {
            val record = type.record
            record != null && record.complete && !(record.name.isEmpty() && record.fields.any { it.bitWidth != null })
        }
        is JavaType.Array, JavaType.Function, is JavaType.Unsupported -> false
    }

    private fun functionBehindPointer(type: TypeRef): TypeRef.Function? = types.functionPointerSignature(type)

    private fun nextAnonymousName(): String {
        anonymousCount++
        return "$ANONYMOUS_PREFIX$anonymousCount"
    }

    private fun uniqueName(name: String): String {
        var candidate = name
        var suffix = 2
        while (callbacks.values.any { it.name == candidate }) {
            candidate = "$name$suffix"
            suffix++
        }
        return candidate
    }

    private fun signatureKey(result: JavaType, parameters: List<JavaType>): String =
        parameters.joinToString(",", prefix = "(", postfix = ")") { it.toString() } + "->" + result

    private companion object {
        const val ANONYMOUS_PREFIX = "callback_"
    }
}
