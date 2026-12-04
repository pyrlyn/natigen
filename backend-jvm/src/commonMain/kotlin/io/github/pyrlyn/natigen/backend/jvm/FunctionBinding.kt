package io.github.pyrlyn.natigen.backend.jvm

import io.github.pyrlyn.natigen.model.FunctionDecl

/** One C parameter of a binding. */
internal data class BoundParameter(val name: String, val type: JavaType)

/** A C function the backend can bind. */
internal data class FunctionBinding(
    val declaration: FunctionDecl,
    /** Java name of the method, or of the nested invoker class for variadic functions. */
    val javaName: String,
    val result: JavaType,
    val parameters: List<BoundParameter>,
    val variadic: Boolean,
) {
    /** Structs and unions returned by value need a caller-provided `SegmentAllocator` as the first argument. */
    val returnsInMemory: Boolean get() = result is JavaType.Record
}
