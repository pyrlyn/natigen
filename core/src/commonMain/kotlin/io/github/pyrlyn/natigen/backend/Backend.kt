package io.github.pyrlyn.natigen.backend

import io.github.pyrlyn.natigen.model.ApiModel
import io.github.pyrlyn.natigen.model.Diagnostic

/**
 * Turns an [ApiModel] into files of one output format. Backends are pure: no file I/O and no
 * libclang calls, so they can be golden-tested on the model alone. The CLI writes the files.
 */
interface Backend {
    val id: String

    /** Backend-specific options; the CLI exposes each as `--<name>`. */
    fun options(): List<BackendOption>

    /** Problems that stop generation (errors) or deserve attention (warnings). */
    fun validate(model: ApiModel, config: BackendConfig): List<Diagnostic>

    fun generate(model: ApiModel, config: BackendConfig): List<GeneratedFile>
}

/**
 * A backend option. [repeatable] options may be given many times and keep every value in
 * order; others keep the last one.
 */
data class BackendOption(
    val name: String,
    val help: String,
    val metavar: String,
    val repeatable: Boolean,
)

/**
 * [output] is the path the user asked for with `-o`; [values] maps option names to their values.
 * [hostFlags] are flags that only hold on this machine (from pkg-config); a backend that writes
 * per-platform settings puts them under [HostFlags.platform].
 */
data class BackendConfig(
    val output: String,
    val values: Map<String, List<String>>,
    val hostFlags: HostFlags = HostFlags.NONE,
) {
    fun all(name: String): List<String> = values[name].orEmpty()

    fun single(name: String): String? = values[name]?.lastOrNull()

    /** The last segment of [output]; `\\` separates segments too, so Windows paths work. */
    val outputFileName: String get() = output.substringAfterLast('/').substringAfterLast('\\')
}

data class GeneratedFile(val path: String, val content: String)

/** Compiler and linker flags that describe the host, keyed by its cinterop platform (`osx`, `linux`, `mingw`). */
data class HostFlags(val platform: String, val compilerOptions: List<String>, val linkerOptions: List<String>) {
    companion object {
        val NONE = HostFlags("", emptyList(), emptyList())
    }
}
