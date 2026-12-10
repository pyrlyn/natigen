package io.github.pyrlyn.natigen.model

/** Documentation associated by libclang, not inferred from neighbouring source lines. */
data class Documentation(
    val raw: String,
    val brief: String,
    val description: String,
    val parameters: Map<String, String>,
    val returns: String?,
    val deprecated: String?,
) {
    companion object {
        private val command = Regex("""^[@\\](brief|param|return|returns|deprecated)\b\s*(.*)$""")
        private val parameter = Regex("""^(?:\[[^]]+\]\s*)?([A-Za-z_][A-Za-z0-9_]*)\s*(.*)$""")

        /** Recognize common Doxygen block tags; retain the complete raw text for other consumers. */
        fun fromClang(raw: String, brief: String): Documentation? {
            if (raw.isBlank() && brief.isBlank()) return null
            val lines = raw.replace("\r\n", "\n").replace('\r', '\n').trim()
                .removePrefix("/**<").removePrefix("/**").removePrefix("/*!<").removePrefix("/*!")
                .removeSuffix("*/").lines().map { line ->
                    val text = line.trimStart()
                    when {
                        text.startsWith("///") || text.startsWith("//!") -> text.drop(3).removePrefix("<").removePrefix(" ")
                        text.startsWith("*") -> text.drop(1).removePrefix(" ")
                        else -> text
                    }.trimEnd()
                }
            val prose = mutableListOf<String>()
            val params = linkedMapOf<String, MutableList<String>>()
            val returns = mutableListOf<String>()
            val deprecated = mutableListOf<String>()
            var destination = prose
            for (line in lines) {
                val tag = command.matchEntire(line)
                if (tag == null) {
                    destination += line
                    continue
                }
                val text = tag.groupValues[2]
                destination = when (tag.groupValues[1]) {
                    "param" -> {
                        val match = parameter.matchEntire(text)
                        if (match == null) { prose += line; prose }
                        else params.getOrPut(match.groupValues[1]) { mutableListOf() }.also { it += match.groupValues[2] }
                    }
                    "return", "returns" -> returns.also { it += text }
                    "deprecated" -> deprecated.also { it += text }
                    else -> prose.also { it += text }
                }
            }
            fun List<String>.content(): String = joinToString("\n").trim()
            return Documentation(raw, brief, prose.content(), params.mapValues { it.value.content() },
                returns.content().takeIf { returns.isNotEmpty() }, deprecated.content().takeIf { deprecated.isNotEmpty() })
        }
    }
}
