package io.github.pyrlyn.natigen

import io.github.pyrlyn.natigen.backend.BackendRegistry
import io.github.pyrlyn.natigen.config.ConfigException
import io.github.pyrlyn.natigen.config.ConfigKeys
import io.github.pyrlyn.natigen.config.ConfigPaths
import io.github.pyrlyn.natigen.config.ConfigReader
import io.github.pyrlyn.natigen.config.ProjectConfig
import io.github.pyrlyn.natigen.model.Language

/** The command line and natigen.toml together do not describe a run; exits with [ExitCode.USAGE]. */
class UsageException(message: String) : Exception(message)

/**
 * Merges the command line with natigen.toml into an [Invocation]. Precedence is per key:
 * a value given on the command line wins; a list given on the command line replaces the
 * config's list instead of adding to it, so the result never depends on the order of merging.
 * Keys neither sets take natigen's defaults.
 */
class Settings(
    private val registry: BackendRegistry,
    private val readFile: (String) -> String? = ::readTextOrNull,
) {
    fun resolve(values: CommandLineValues): Invocation {
        val config = loadConfig(values)
        val path = { value: String -> config?.let { ConfigPaths.resolve(it.directory, value) } ?: value }
        fun list(cli: List<String>, key: String, isPath: Boolean = false): List<String> =
            cli.ifEmpty { config?.list(key).orEmpty().map { if (isPath) path(it) else it } }

        val inputs = list(values.inputs, ConfigKeys.INPUTS, isPath = true)
        val output = values.output ?: config?.string(ConfigKeys.OUTPUT)?.let(path)
        if (!values.doctor) {
            if (inputs.isEmpty()) throw UsageException("no input headers: pass HEADERS or set '${ConfigKeys.INPUTS}' in ${ConfigKeys.FILE_NAME}")
            if (output == null) throw UsageException("no output file: pass -o FILE or set '${ConfigKeys.OUTPUT}' in ${ConfigKeys.FILE_NAME}")
        }
        val backend = values.backend ?: config?.string(ConfigKeys.BACKEND) ?: BackendRegistry.DEFAULT_BACKEND
        val includeDirectories = list(values.includeDirectories, ConfigKeys.INCLUDE_DIR, isPath = true)
        val defines = list(values.defines, ConfigKeys.DEFINE)
        return Invocation(
            inputs = inputs,
            output = output.orEmpty(),
            backend = backend,
            compilerOptions = includeDirectories.map { "-I$it" } + defines.map { "-D$it" } + list(values.compilerOptions, ConfigKeys.COMPILER_OPT),
            target = values.target ?: config?.string(ConfigKeys.TARGET),
            libclang = values.libclang ?: config?.string(ConfigKeys.LIBCLANG)?.let(path),
            language = values.language ?: config?.string(ConfigKeys.LANGUAGE)?.let { id -> Language.entries.first { it.id == id } },
            include = list(values.include, ConfigKeys.INCLUDE),
            exclude = list(values.exclude, ConfigKeys.EXCLUDE),
            check = values.check,
            backendOptions = config?.backends?.get(backend).orEmpty() + values.backendOptions,
            sysroot = values.sysroot ?: config?.string(ConfigKeys.SYSROOT)?.let(path),
            pkgConfig = list(values.pkgConfig, ConfigKeys.PKG_CONFIG),
            configFile = config?.path,
            doctor = values.doctor,
        )
    }

    private fun loadConfig(values: CommandLineValues): ProjectConfig? {
        if (values.noConfig) {
            if (values.config != null) throw UsageException("--config and --no-config cannot be used together")
            return null
        }
        val path = values.config ?: ConfigKeys.FILE_NAME
        val text = readFile(path) ?: if (values.config != null) {
            throw ConfigException(listOf("--config: no such file: $path"))
        } else {
            return null
        }
        return ConfigReader(registry).read(path, text)
    }
}
