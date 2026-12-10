package io.github.pyrlyn.natigen.backend.def

import io.github.pyrlyn.natigen.model.ApiModel
import io.github.pyrlyn.natigen.model.Documentation

/** Plain-text header excerpts inside Markdown code blocks, never interpreted as HTML. */
internal object ApiDocumentation {
    fun write(model: ApiModel, excluded: Set<String>): String {
        val entries = buildList {
            fun addDoc(name: String, documentation: Documentation?) {
                documentation?.let { add(name to it.raw.ifBlank { it.brief }) }
            }
            for (function in model.functions.filter { it.name !in excluded }) {
                addDoc("Function ${function.name}", function.documentation)
                for (parameter in function.parameters) addDoc("Parameter ${function.name}.${parameter.name}", parameter.documentation)
            }
            for (record in model.records) {
                val name = "${record.kind.keyword} ${record.name}"
                addDoc(name, record.documentation)
                for (field in record.fields) addDoc("Field $name.${field.name}", field.documentation)
            }
            for (enum in model.enums) {
                addDoc("Enum ${enum.name}", enum.documentation)
                for (constant in enum.constants) addDoc("Enum constant ${constant.name}", constant.documentation)
            }
            for (typedef in model.typedefs) addDoc("Typedef ${typedef.name}", typedef.documentation)
            for (macro in model.macros) addDoc("Macro ${macro.name}", macro.documentation)
        }
        return buildString {
            appendLine("# Header API documentation")
            for ((name, raw) in entries) {
                appendLine()
                appendLine("    $name")
                raw.lines().forEach { appendLine("    $it") }
            }
        }
    }
}
