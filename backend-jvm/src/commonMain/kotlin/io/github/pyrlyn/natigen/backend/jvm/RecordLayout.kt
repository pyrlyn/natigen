package io.github.pyrlyn.natigen.backend.jvm

import io.github.pyrlyn.natigen.model.Field
import io.github.pyrlyn.natigen.model.Record
import io.github.pyrlyn.natigen.model.RecordKind

/** One element of a computed FFM group layout, in memory order. */
internal sealed interface LayoutElement {
    /** Explicit padding bytes inserted for alignment or to reach the size clang computed. */
    data class Padding(val bytes: Long) : LayoutElement

    /** A named or anonymous member. [layout] is the member's own layout (a scalar, array or nested group). */
    data class Member(val field: Field, val type: JavaType, val layout: LayoutNode) : LayoutElement
}

/** A memory layout expressed independently of Java syntax; [RecordLayouts] turns it into a `MemoryLayout` expression. */
internal sealed interface LayoutNode {
    val byteSize: Long
    val byteAlignment: Long

    data class Value(val scalar: JavaType.Scalar) : LayoutNode {
        override val byteSize: Long get() = scalar.byteSize
        override val byteAlignment: Long get() = scalar.alignment
    }

    data class Address(val pointerBytes: Long) : LayoutNode {
        override val byteSize: Long get() = pointerBytes
        override val byteAlignment: Long get() = pointerBytes
    }

    data class Sequence(val length: Long, val element: LayoutNode) : LayoutNode {
        override val byteSize: Long get() = length * element.byteSize
        override val byteAlignment: Long get() = element.byteAlignment
    }

    /** A struct or union; [opaque] groups are just [byteSize] padding bytes (bit-fields, unknown layout). */
    data class Group(
        val union: Boolean,
        val elements: List<LayoutElement>,
        override val byteSize: Long,
        override val byteAlignment: Long,
        val opaque: Boolean = false,
        val packed: Boolean = false,
    ) : LayoutNode
}

/** A scalar or pointer field reachable from a record, with its byte offset, for getters and setters. */
internal data class Accessor(
    /** Java member names from the record down to the field, e.g. `size`, `width` for an anonymous nested struct named `size`. */
    val path: List<String>,
    val offset: Long,
    val type: JavaType,
    /** Set when the field is an array: one length per dimension, outermost first. */
    val dimensions: List<Long>? = null,
    /** The field sits at an offset that is not a multiple of its natural alignment (packed records). */
    val unaligned: Boolean = false,
    val documentation: io.github.pyrlyn.natigen.model.Documentation? = null,
)

/** Multi-dimensional arrays flattened to their innermost element and one length per dimension. */
internal fun JavaType.Array.dimensions(): Pair<JavaType, List<Long>> {
    val lengths = mutableListOf<Long>()
    var element: JavaType = this
    while (element is JavaType.Array) {
        lengths += element.length ?: 0
        element = element.element
    }
    return element to lengths
}

/** The layout of one record plus the reasons it could not be laid out exactly, if any. */
internal data class RecordLayout(
    val record: Record,
    val layout: LayoutNode.Group,
    val accessors: List<Accessor>,
    val problems: List<String>,
)

/**
 * Computes FFM layouts from the fields of a record. The model has no field offsets, so offsets
 * follow the usual C rules (alignment of each field, packed records align to 1, unions overlap)
 * and the result is checked against the size and alignment clang computed for the record. A
 * mismatch, bit-fields or members without a known layout make the record opaque: a byte sequence
 * of the right size whose fields have no accessors.
 */
internal class RecordLayouts(private val types: TypeResolver) {
    private val cache = mutableMapOf<String, RecordLayout>()
    private val inProgress = mutableSetOf<String>()

    fun layoutOf(record: Record): RecordLayout {
        if (record.name.isNotEmpty()) cache[record.name]?.let { return it }
        if (record.name.isNotEmpty() && !inProgress.add(record.name)) {
            return opaque(record, "recursive record '${record.name}'")
        }
        val result = compute(record)
        if (record.name.isNotEmpty()) {
            inProgress -= record.name
            cache[record.name] = result
        }
        return result
    }

    private fun opaque(record: Record, problem: String): RecordLayout {
        val size = record.size ?: 0
        val alignment = record.alignment ?: 1
        return RecordLayout(record, LayoutNode.Group(record.kind == RecordKind.UNION, emptyList(), size, alignment, opaque = true, packed = record.packed), emptyList(), listOf(problem))
    }

    private fun compute(record: Record): RecordLayout {
        if (!record.complete) return opaque(record, "opaque record")
        if (record.fields.any { it.bitWidth != null }) return opaque(record, "bit-fields")
        val union = record.kind == RecordKind.UNION
        val elements = mutableListOf<LayoutElement>()
        val accessors = mutableListOf<Accessor>()
        val problems = mutableListOf<String>()
        var offset = 0L
        var maxEnd = 0L
        var alignment = 1L
        for (field in record.fields) {
            val type = types.resolve(field.type)
            if (type is JavaType.Array && type.length == null) continue // flexible array member: no storage
            val node = nodeOf(type, problems)
            if (node == null) {
                problems += "member '${field.name}' has no known layout"
                continue
            }
            val memberAlignment = if (record.packed) 1L else node.byteAlignment
            alignment = maxOf(alignment, memberAlignment)
            val memberOffset = if (union) 0L else alignUp(offset, memberAlignment)
            elements += LayoutElement.Member(field, type, node)
            collectAccessors(field, type, node, memberOffset, emptyList(), memberOffset % node.byteAlignment != 0L, accessors)
            if (!union) {
                val padding = memberOffset - offset
                if (padding > 0) elements.add(elements.size - 1, LayoutElement.Padding(padding))
                offset = memberOffset + node.byteSize
            }
            maxEnd = maxOf(maxEnd, memberOffset + node.byteSize)
        }
        val computedAlignment = if (record.packed) 1L else alignment
        val recordAlignment = record.alignment ?: computedAlignment
        val computedSize = alignUp(maxEnd, recordAlignment)
        val size = record.size ?: computedSize
        if (record.size != null && computedSize != record.size) {
            return opaque(record, "computed size $computedSize differs from the size ${record.size} clang computed")
        }
        if (record.alignment != null && computedAlignment != record.alignment && !record.packed) {
            return opaque(record, "computed alignment $computedAlignment differs from the alignment ${record.alignment} clang computed")
        }
        val tail = size - maxEnd
        if (tail > 0 && !union) elements += LayoutElement.Padding(tail)
        return RecordLayout(record, LayoutNode.Group(union, elements, size, recordAlignment, packed = record.packed), accessors, problems.distinct())
    }

    /** The layout node of a field type, or null when it cannot be laid out. */
    private fun nodeOf(type: JavaType, problems: MutableList<String>): LayoutNode? = when (type) {
        is JavaType.Scalar -> LayoutNode.Value(type)
        is JavaType.Pointer -> LayoutNode.Address(type.byteSize)
        is JavaType.Array -> {
            val element = nodeOf(type.element, problems)
            if (element == null || type.length == null) null else LayoutNode.Sequence(type.length, element)
        }
        is JavaType.Record -> {
            val record = type.record
            if (record == null || !record.complete) {
                problems += "incomplete record '${type.name}'"
                null
            } else {
                val nested = layoutOf(record)
                problems += nested.problems.filter { it != "opaque record" }
                nested.layout
            }
        }
        JavaType.Void, JavaType.Function -> null
        is JavaType.Unsupported -> {
            problems += "unsupported type ${type.reason}"
            null
        }
    }

    private fun collectAccessors(
        field: Field,
        type: JavaType,
        node: LayoutNode,
        offset: Long,
        path: List<String>,
        unaligned: Boolean,
        out: MutableList<Accessor>,
    ) {
        val fieldPath = if (field.name.isEmpty()) path else path + field.name
        when (type) {
            is JavaType.Scalar, is JavaType.Pointer -> if (fieldPath.isNotEmpty()) {
                out += Accessor(fieldPath, offset, type, unaligned = unaligned || offset % type.alignment != 0L, documentation = field.documentation)
            }
            is JavaType.Array -> {
                val (element, dimensions) = type.dimensions()
                if (fieldPath.isNotEmpty() && (element is JavaType.Scalar || element is JavaType.Pointer)) {
                    out += Accessor(fieldPath, offset, element, dimensions = dimensions, unaligned = unaligned || offset % element.alignment != 0L, documentation = field.documentation)
                }
            }
            is JavaType.Record -> {
                val group = node as? LayoutNode.Group ?: return
                if (group.opaque) return
                var inner = 0L
                for (element in group.elements) {
                    when (element) {
                        is LayoutElement.Padding -> inner += element.bytes
                        is LayoutElement.Member -> {
                            val elementOffset = if (group.union) 0L else inner
                            val childNode = element.layout
                            collectAccessors(element.field, element.type, childNode, offset + elementOffset, fieldPath, unaligned || group.packed, out)
                            if (!group.union) inner += childNode.byteSize
                        }
                    }
                }
            }
            JavaType.Void, JavaType.Function, is JavaType.Unsupported -> Unit
        }
    }

    companion object {
        fun alignUp(offset: Long, alignment: Long): Long {
            if (alignment <= 1) return offset
            val remainder = offset % alignment
            return if (remainder == 0L) offset else offset + alignment - remainder
        }
    }
}
