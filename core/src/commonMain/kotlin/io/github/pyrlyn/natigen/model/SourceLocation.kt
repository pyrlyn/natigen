package io.github.pyrlyn.natigen.model

/** A position in a header; [line] and [column] are 1-based as in compiler messages. */
data class SourceLocation(val file: String, val line: Int, val column: Int) {
    override fun toString(): String = "$file:$line:$column"
}
