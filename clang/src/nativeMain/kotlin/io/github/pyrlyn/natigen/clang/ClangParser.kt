package io.github.pyrlyn.natigen.clang

import io.github.pyrlyn.natigen.clang.native.CXDiagnostic_Error
import io.github.pyrlyn.natigen.clang.native.CXDiagnostic_Fatal
import io.github.pyrlyn.natigen.clang.native.CXError_Success
import io.github.pyrlyn.natigen.clang.native.CXTranslationUnit
import io.github.pyrlyn.natigen.clang.native.CXTranslationUnitVar
import io.github.pyrlyn.natigen.clang.native.NgInclusion
import io.github.pyrlyn.natigen.clang.native.ng_TargetInfo_dispose
import io.github.pyrlyn.natigen.clang.native.ng_TargetInfo_getTriple
import io.github.pyrlyn.natigen.clang.native.ng_createIndex
import io.github.pyrlyn.natigen.clang.native.ng_disposeDiagnostic
import io.github.pyrlyn.natigen.clang.native.ng_disposeIndex
import io.github.pyrlyn.natigen.clang.native.ng_disposeTranslationUnit
import io.github.pyrlyn.natigen.clang.native.ng_free
import io.github.pyrlyn.natigen.clang.native.ng_getCursorLocation
import io.github.pyrlyn.natigen.clang.native.ng_getDiagnostic
import io.github.pyrlyn.natigen.clang.native.ng_getDiagnosticLocation
import io.github.pyrlyn.natigen.clang.native.ng_getDiagnosticSeverity
import io.github.pyrlyn.natigen.clang.native.ng_getDiagnosticSpelling
import io.github.pyrlyn.natigen.clang.native.ng_getFileName
import io.github.pyrlyn.natigen.clang.native.ng_getNumDiagnostics
import io.github.pyrlyn.natigen.clang.native.ng_getTranslationUnitCursor
import io.github.pyrlyn.natigen.clang.native.ng_getTranslationUnitTargetInfo
import io.github.pyrlyn.natigen.clang.native.ng_inclusions
import io.github.pyrlyn.natigen.clang.native.ng_parse
import io.github.pyrlyn.natigen.discovery.CompilerFlags
import io.github.pyrlyn.natigen.discovery.IncludeLayout
import io.github.pyrlyn.natigen.model.ApiModel
import io.github.pyrlyn.natigen.model.Diagnostic
import io.github.pyrlyn.natigen.model.Header
import io.github.pyrlyn.natigen.model.HeaderRole
import io.github.pyrlyn.natigen.model.Language
import io.github.pyrlyn.natigen.model.Severity
import io.github.pyrlyn.natigen.model.SourceLocation
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toCStringArray
import kotlinx.cinterop.value
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * What to parse. [headers] and [inputDirectories] are absolute; [compilerOptions] are the user's
 * clang flags and end up in the model (and so in the `.def`); [target] is a clang triple.
 */
data class ParseRequest(
    val headers: List<String>,
    val inputDirectories: List<String>,
    val language: Language,
    val compilerOptions: List<String>,
    val target: String?,
)

/** [model] is null when clang reported errors; they are in [diagnostics]. */
data class ParseResult(val model: ApiModel?, val diagnostics: List<Diagnostic>)

/** Parses all headers as one translation unit (an in-memory umbrella file that includes them). */
class ClangParser(
    private val resourceDirectory: String?,
    private val defaultSysroot: (target: String?) -> String? = ::hostSysroot,
) {
    private val canonical = mutableMapOf<String, String>()

    fun parse(request: ParseRequest): ParseResult {
        val flags = CompilerFlags(request.compilerOptions)
        val sysroot = flags.sysroot ?: defaultSysroot(request.target ?: flags.target)
        val systemDirectories = (flags.systemIncludeDirectories + systemIncludeDirectories(sysroot ?: "")).map(::canonicalPath)
        val layout = IncludeLayout(
            userIncludeDirectories = flags.includeDirectories.map(::canonicalPath),
            systemDirectories = systemDirectories,
            inputs = request.headers,
            inputDirectories = request.inputDirectories,
        )
        val modelOptions = CompilerFlags.merge(request.compilerOptions, layout.addedIncludeDirectories.map { "-I$it" })
        val arguments = buildList {
            add("-x")
            add(request.language.id)
            request.target?.let { addAll(listOf("-target", it)) }
            if (flags.sysroot == null && sysroot != null) addAll(listOf("-isysroot", sysroot))
            if (resourceDirectory != null && request.compilerOptions.none { it.startsWith(RESOURCE_DIR) }) {
                addAll(listOf(RESOURCE_DIR, resourceDirectory))
            }
            addAll(modelOptions)
        }
        val umbrella = request.headers.joinToString("\n", postfix = "\n") { "#include \"$it\"" }
        val index = ng_createIndex(0, 0) ?: return failure("libclang could not create an index")
        try {
            return memScoped {
                val unitVar = alloc<CXTranslationUnitVar>()
                val code = ng_parse(index, UMBRELLA_PATH, umbrella, arguments.toCStringArray(this), arguments.size, unitVar.ptr)
                val unit = unitVar.value
                if (code != CXError_Success || unit == null) return@memScoped failure("libclang failed to parse the headers (error $code)")
                try {
                    val diagnostics = diagnostics(unit)
                    if (diagnostics.isNotEmpty()) ParseResult(null, diagnostics) else ParseResult(model(unit, request, layout, modelOptions), emptyList())
                } finally {
                    ng_disposeTranslationUnit(unit)
                }
            }
        } finally {
            ng_disposeIndex(index)
        }
    }

    private fun failure(message: String) = ParseResult(null, listOf(Diagnostic(Severity.ERROR, message)))

    /** Errors only: warnings in third-party headers are noise for a binding generator. */
    private fun diagnostics(unit: CXTranslationUnit): List<Diagnostic> = (0u until ng_getNumDiagnostics(unit)).mapNotNull { i ->
        val diagnostic = ng_getDiagnostic(unit, i)
        try {
            val severity = ng_getDiagnosticSeverity(diagnostic)
            if (severity != CXDiagnostic_Error && severity != CXDiagnostic_Fatal) return@mapNotNull null
            val location = fileLocation(ng_getDiagnosticLocation(diagnostic))?.let { (file, line, column) ->
                SourceLocation(canonicalPath(file), line, column)
            }
            Diagnostic(Severity.ERROR, ng_getDiagnosticSpelling(diagnostic).consume(), location)
        } finally {
            ng_disposeDiagnostic(diagnostic)
        }
    }

    private fun model(unit: CXTranslationUnit, request: ParseRequest, layout: IncludeLayout, options: List<String>): ApiModel {
        val included = includedFiles(unit).filter { it != UMBRELLA_PATH }.map(::canonicalPath).toSet()
        val headers = (request.headers + (included - request.headers.toSet()).sorted())
            .map { Header(it, layout.includeName(it), layout.role(it)) }
        val roles = headers.associate { it.path to it.role }
        val collected = DeclarationCollector(unit, request.language) { cursor ->
            fileLocation(ng_getCursorLocation(cursor))?.let { (file, line, column) ->
                val path = canonicalPath(file)
                SourceLocation(path, line, column).takeIf { roles[path] == HeaderRole.INPUT || roles[path] == HeaderRole.PROJECT }
            }
        }.collect(ng_getTranslationUnitCursor(unit))
        return ApiModel(
            target = targetTriple(unit),
            language = request.language,
            headers = headers,
            compilerOptions = options,
            functions = collected.functions,
            records = collected.records,
            enums = collected.enums,
            typedefs = collected.typedefs,
            macros = collected.macros,
            cppDeclarations = collected.cppDeclarations,
        )
    }

    private fun includedFiles(unit: CXTranslationUnit): List<String> = memScoped {
        val out = alloc<CPointerVar<NgInclusion>>()
        val count = ng_inclusions(unit, out.ptr).toInt()
        val items = out.value ?: return emptyList()
        try {
            List(count) { ng_getFileName(items[it].file).consume() }
        } finally {
            ng_free(items)
        }
    }

    private fun targetTriple(unit: CXTranslationUnit): String {
        val info = ng_getTranslationUnitTargetInfo(unit) ?: return ""
        try {
            return ng_TargetInfo_getTriple(info).consume()
        } finally {
            ng_TargetInfo_dispose(info)
        }
    }

    /**
     * The compiler's default include directories, in search order. Debian-style multiarch
     * directories (`/usr/include/x86_64-linux-gnu`) come before `/usr/include`, so that
     * `/usr/include/x86_64-linux-gnu/curl/curl.h` is named `curl/curl.h`.
     */
    private fun systemIncludeDirectories(sysroot: String): List<String> {
        val usrInclude = "$sysroot/usr/include"
        val multiarch = runCatching { SystemFileSystem.list(Path(usrInclude)) }.getOrDefault(emptyList())
            .map { it.name }.filter { MULTIARCH.matches(it) }.sorted().map { "$usrInclude/$it" }
        return listOf("$sysroot/usr/local/include") + multiarch + usrInclude
    }

    /** Resolves symlinks and `..` so that paths from clang compare equal to the inputs. */
    private fun canonicalPath(path: String): String = canonical.getOrPut(path) {
        runCatching { SystemFileSystem.resolve(Path(path)).toString() }.getOrDefault(path)
    }

    private companion object {
        const val UMBRELLA_PATH = "/natigen/umbrella.h"
        const val RESOURCE_DIR = "-resource-dir"
        val MULTIARCH = Regex("""[a-z0-9_]+-linux-gnu[a-z0-9_]*""")
    }
}

/** On macOS the SDK holds libc; libclang does not find it on its own. Elsewhere `/` is the sysroot. */
private fun hostSysroot(target: String?): String? {
    if (!hostIsMacOs() || (target != null && "apple" !in target)) return null
    return runForOutput("xcrun --show-sdk-path")
}
