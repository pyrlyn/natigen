package io.github.pyrlyn.natigen

import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.OptionWithValues
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.options.versionOption
import com.github.ajalt.clikt.parameters.types.choice
import io.github.pyrlyn.natigen.backend.BackendRegistry
import io.github.pyrlyn.natigen.model.Language

/** Everything the command line asked for, after parsing. */
data class Invocation(
    val inputs: List<String>,
    val output: String,
    val backend: String,
    val compilerOptions: List<String>,
    val target: String?,
    val libclang: String?,
    val language: Language?,
    val include: List<String>,
    val exclude: List<String>,
    val check: Boolean,
    val backendOptions: Map<String, List<String>>,
)

/**
 * The Clikt command. It only parses; [Invocation] carries the result to [Generator]. Options of
 * every registered backend are added at runtime, so a new backend needs no CLI change.
 */
class NatigenCommand(private val registry: BackendRegistry, private val console: Console) : CoreCliktCommand(name = "natigen") {
    var invocation: Invocation? = null
        private set

    private val inputs by argument("HEADERS", help = "Header files or directories to scan").multiple(required = true)
    private val output by option("-o", "--output", help = "File to write (with --check: file to compare)", metavar = "FILE").required()
    private val backend by option("--backend", help = "Output backend", metavar = "ID")
        .choice(*registry.ids.toTypedArray()).default(BackendRegistry.DEFAULT_BACKEND)
    private val compilerOptions by option("--compiler-opt", help = "clang flag, also written to compilerOpts; repeatable", metavar = "FLAG").multiple()
    private val includeDirectories by option("-I", "--include-dir", help = "Include directory (same as --compiler-opt=-IDIR)", metavar = "DIR").multiple()
    private val defines by option("-D", "--define", help = "Macro definition (same as --compiler-opt=-DNAME[=VALUE])", metavar = "MACRO").multiple()
    private val target by option("--target", help = "clang target triple to parse for (default: the host)", metavar = "TRIPLE")
    private val libclang by option("--libclang", help = "Path to libclang or its directory", metavar = "PATH")
    private val language by option("--language", help = "Parse as C or C++ (default: C++ only for .hpp/.hh/.hxx inputs)")
        .choice(Language.entries.associateBy { it.id })
    private val include by option("--include", help = "Glob of headers to take from input directories (default: *.h *.hh *.hpp *.hxx)", metavar = "GLOB").multiple()
    private val exclude by option("--exclude", help = "Glob of headers to skip in input directories", metavar = "GLOB").multiple()
    private val check by option("--check", help = "Do not write; exit 1 when the output file is missing or differs").flag()

    private val backendOptions: Map<String, OptionWithValues<List<String>, String, String>> =
        registry.all.flatMap { it.options() }.distinctBy { it.name }.associate { spec ->
            val help = if (spec.repeatable) "${spec.help}; repeatable" else spec.help
            spec.name to option("--${spec.name}", help = help, metavar = spec.metavar).multiple().also(::registerOption)
        }

    init {
        // The release tag is the version users compare. Gradle bakes it in; the text stays stable for the installer.
        versionOption(NATIGEN_VERSION, message = { "natigen $it" })
        context { echoMessage = { _, message, trailingNewline, err -> print(message, trailingNewline, err) } }
    }

    override fun help(context: Context): String = "Generate Kotlin/Native cinterop .def files from C headers using libclang."

    override fun helpEpilog(context: Context): String =
        // \u0085 is Clikt's hard line break; plain newlines would be reflowed into one paragraph.
        "Exit codes:\u0085" + ExitCode.entries.joinToString("\u0085") { "  ${it.code}  ${it.meaning}" } +
            "\n\nlibclang lookup: --libclang, LIBCLANG_PATH, llvm-config --libdir, then Homebrew (llvm, then llvm@N), apt, and Xcode."

    override fun run() {
        invocation = Invocation(
            inputs = inputs,
            output = output,
            backend = backend,
            compilerOptions = includeDirectories.map { "-I$it" } + defines.map { "-D$it" } + compilerOptions,
            target = target,
            libclang = libclang,
            language = language,
            include = include,
            exclude = exclude,
            check = check,
            backendOptions = backendOptions.mapValues { it.value.value }.filterValues { it.isNotEmpty() },
        )
    }

    private fun print(message: Any?, trailingNewline: Boolean, err: Boolean) {
        val text = message.toString() + if (trailingNewline) "\n" else ""
        if (err) console.err(text) else console.out(text)
    }

    /** Parses [argv]; help, version and usage errors are printed here and end the run. */
    fun parseCommandLine(argv: List<String>): CommandLine = try {
        parse(argv)
        CommandLine.Run(checkNotNull(invocation))
    } catch (e: CliktError) {
        echoFormattedHelp(e)
        CommandLine.Stop(if (e.statusCode == 0) ExitCode.OK else ExitCode.USAGE)
    }

    companion object {
        const val VERSION = NATIGEN_VERSION
    }
}

/** What parsing the command line led to: run with an [Invocation], or stop with an exit code. */
sealed interface CommandLine {
    data class Run(val invocation: Invocation) : CommandLine

    data class Stop(val exitCode: ExitCode) : CommandLine
}
