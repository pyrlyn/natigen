package io.github.pyrlyn.natigen.backend.jvm

/**
 * Renders [LayoutNode]s as `java.lang.foreign.MemoryLayout` expressions. FFM lays out struct
 * members like C does (each member aligned to its own alignment, tail padding to the struct
 * alignment), so explicit [LayoutElement.Padding] computed by [RecordLayouts] is left out and the
 * members keep their natural alignment; packed records give every member alignment 1. The result
 * is only emitted for records whose computed size and alignment match clang's.
 */
internal object LayoutRenderer {
    private const val PACKED_ALIGNMENT = 1L

    fun render(node: LayoutNode, packed: Boolean = false): String = when (node) {
        is LayoutNode.Value -> align(node.scalar.kind.layout, if (packed) PACKED_ALIGNMENT else null)
        is LayoutNode.Address -> align(JavaExpressions.ADDRESS_LAYOUT, if (packed) PACKED_ALIGNMENT else null)
        is LayoutNode.Sequence -> align("MemoryLayout.sequenceLayout(${node.length}L, ${render(node.element, packed)})", if (packed) PACKED_ALIGNMENT else null)
        is LayoutNode.Group -> group(node)
    }

    private fun group(group: LayoutNode.Group): String {
        val factory = if (group.union) "MemoryLayout.unionLayout" else "MemoryLayout.structLayout"
        val elements = if (group.opaque) {
            listOfNotNull(padding(group.byteSize))
        } else {
            group.elements.mapNotNull { element ->
                when (element) {
                    is LayoutElement.Padding -> null
                    is LayoutElement.Member -> member(element, packed = group.packed)
                }
            }
        }
        var expression = "$factory(${elements.joinToString(", ")})"
        if (group.byteAlignment > 1) expression += ".withByteAlignment(${group.byteAlignment})"
        return expression
    }

    private fun member(member: LayoutElement.Member, packed: Boolean): String {
        val layout = render(member.layout, packed)
        return if (member.field.name.isEmpty()) layout else "$layout.withName(${JavaNames.stringLiteral(member.field.name)})"
    }

    private fun align(expression: String, alignment: Long?): String =
        if (alignment == null) expression else "$expression.withByteAlignment($alignment)"

    private fun padding(bytes: Long): String? = if (bytes <= 0) null else "MemoryLayout.paddingLayout($bytes)"
}
