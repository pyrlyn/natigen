package io.github.pyrlyn.natigen.model

enum class Severity(val label: String) {
    NOTE("note"),
    WARNING("warning"),
    ERROR("error"),
}

data class Diagnostic(val severity: Severity, val message: String, val location: SourceLocation? = null) {
    /** `file:line:col: error: message`, the format editors and CI annotators understand. */
    fun render(): String = if (location == null) "${severity.label}: $message" else "$location: ${severity.label}: $message"
}

fun List<Diagnostic>.hasErrors(): Boolean = any { it.severity == Severity.ERROR }
