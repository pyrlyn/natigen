package io.github.pyrlyn.natigen.backend.jvm

import io.github.pyrlyn.natigen.backend.Backend
import io.github.pyrlyn.natigen.backend.BackendConfig
import io.github.pyrlyn.natigen.backend.BackendOption
import io.github.pyrlyn.natigen.backend.GeneratedFile
import io.github.pyrlyn.natigen.model.ApiModel
import io.github.pyrlyn.natigen.model.Diagnostic
import io.github.pyrlyn.natigen.model.Severity

/**
 * Writes Java source with JVM bindings for the C API, using the Foreign Function & Memory API
 * (`java.lang.foreign`, final since JDK 22): `MethodHandle` downcalls, `MemoryLayout`s for
 * structs and unions, constants for enums and literal macros, and upcall stubs for function
 * pointers. No native glue code is generated, so the backend stays pure.
 */
class JvmBackend : Backend {
    override val id: String = ID

    override fun options(): List<BackendOption> = listOf(
        BackendOption(PACKAGE, "Java package of the bindings (default: the output file name)", "PKG", repeatable = false),
        BackendOption(CLASS_NAME, "Name of the generated Java class (default: the output file name in PascalCase)", "NAME", repeatable = false),
        BackendOption(LIBRARY, "Native library to load for symbols, e.g. z or libz.so", "NAME", repeatable = true),
        BackendOption(DOCUMENTATION, "Header documentation: javadoc or off", "FORMAT", repeatable = false),
        BackendOption(EXCLUDE_FUNCTION, "Function to leave out of the bindings", "NAME", repeatable = true),
    )

    override fun validate(model: ApiModel, config: BackendConfig): List<Diagnostic> = buildList {
        addAll(plan(model, config).diagnostics)
        if (config.single(DOCUMENTATION)?.let { it !in listOf("javadoc", "off") } == true) {
            add(Diagnostic(Severity.ERROR, "--$DOCUMENTATION expects javadoc or off"))
        }
        val packageName = packageName(config)
        if (packageName.isNotEmpty() && !JavaNames.isPackageName(packageName)) {
            add(Diagnostic(Severity.ERROR, "invalid Java package name: '$packageName'"))
        }
        val className = className(config)
        if (!JavaNames.isIdentifier(className)) add(Diagnostic(Severity.ERROR, "invalid Java class name: '$className'"))
        config.all(LIBRARY).filter { it.isBlank() }.forEach { add(Diagnostic(Severity.ERROR, "--$LIBRARY expects a library name")) }
    }

    override fun generate(model: ApiModel, config: BackendConfig): List<GeneratedFile> =
        listOf(GeneratedFile(config.output, JavaWriter(plan(model, config), config.single(DOCUMENTATION) == "javadoc").write()))

    private fun plan(model: ApiModel, config: BackendConfig): Bindings = BindingPlanner(
        model = model,
        packageName = packageName(config),
        className = className(config),
        libraries = config.all(LIBRARY).filter { it.isNotBlank() },
        excludedFunctions = config.all(EXCLUDE_FUNCTION).toSet(),
    ).plan()

    private fun packageName(config: BackendConfig): String = config.single(PACKAGE) ?: JavaNames.defaultPackage(stem(config))

    private fun className(config: BackendConfig): String = config.single(CLASS_NAME) ?: JavaNames.defaultClassName(stem(config))

    private fun stem(config: BackendConfig): String = config.outputFileName.substringBeforeLast('.').ifEmpty { DEFAULT_STEM }

    companion object {
        const val ID = "jvm"
        const val PACKAGE = "package"
        const val CLASS_NAME = "class-name"
        const val LIBRARY = "library"
        const val DOCUMENTATION = "documentation"
        const val EXCLUDE_FUNCTION = "exclude-function"
        private const val DEFAULT_STEM = "bindings"
    }
}
