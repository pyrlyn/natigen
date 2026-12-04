package io.github.pyrlyn.natigen.backend.jvm

/** A C type as the JVM backend sees it: resolved through typedefs, with sizes from the target ABI. */
internal sealed interface JavaType {
    /** Size in bytes when stored in memory. */
    val byteSize: Long

    /** Alignment in bytes; also the alignment of an array of this type. */
    val alignment: Long

    data object Void : JavaType {
        override val byteSize: Long get() = 0
        override val alignment: Long get() = 1
    }

    /** A scalar passed and stored as a Java primitive. */
    data class Scalar(
        val kind: ScalarKind,
        override val byteSize: Long,
        override val alignment: Long = byteSize,
        /** Unsigned 32-bit and 64-bit values need unsigned getters (see [ScalarKind]). */
        val unsigned: Boolean = false,
    ) : JavaType

    /** Any C pointer, including function pointers: a `MemorySegment` address. */
    data class Pointer(override val byteSize: Long) : JavaType {
        override val alignment: Long get() = byteSize
    }

    /** An array; [length] is null for flexible and incomplete arrays, which take no space in a record. */
    data class Array(val element: JavaType, val length: Long?) : JavaType {
        override val byteSize: Long get() = element.byteSize * (length ?: 0)
        override val alignment: Long get() = element.alignment
    }

    /** A struct or union. Anonymous (inline) records have an empty [name] and carry their own [record]. */
    data class Record(val name: String, val record: io.github.pyrlyn.natigen.model.Record?) : JavaType {
        override val byteSize: Long get() = record?.size ?: 0
        override val alignment: Long get() = record?.alignment ?: 1
    }

    /** A function type that is not behind a pointer; C never passes it by value. */
    data object Function : JavaType {
        override val byteSize: Long get() = 0
        override val alignment: Long get() = 1
    }

    data class Unsupported(val reason: String) : JavaType {
        override val byteSize: Long get() = 0
        override val alignment: Long get() = 1
    }
}

/** Scalar carriers. [javaType] is the Java parameter/return type, [layout] the `ValueLayout` constant for memory access. */
internal enum class ScalarKind(val javaType: String, val layout: String) {
    BOOLEAN("boolean", "ValueLayout.JAVA_BOOLEAN"),
    BYTE("byte", "ValueLayout.JAVA_BYTE"),
    SHORT("short", "ValueLayout.JAVA_SHORT"),
    CHAR("char", "ValueLayout.JAVA_CHAR"),
    INT("int", "ValueLayout.JAVA_INT"),
    LONG("long", "ValueLayout.JAVA_LONG"),
    FLOAT("float", "ValueLayout.JAVA_FLOAT"),
    DOUBLE("double", "ValueLayout.JAVA_DOUBLE"),
}
