package io.github.pyrlyn.natigen.discovery

import io.github.pyrlyn.natigen.model.Language
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** The headers to parse, as absolute paths in a stable order. */
data class DiscoveredHeaders(
    val headers: List<String>,
    /** Directories given as inputs; every header under them belongs to the project. */
    val inputDirectories: List<String>,
)

class HeaderDiscoveryException(message: String) : Exception(message)

/**
 * Expands the command-line inputs: files are taken as they are, directories are walked
 * recursively and filtered with [include] and [exclude] globs (relative to that directory).
 */
class HeaderDiscovery(private val fileSystem: FileSystem = SystemFileSystem) {
    fun discover(inputs: List<String>, include: List<String>, exclude: List<String>): DiscoveredHeaders {
        val includeGlobs = include.ifEmpty { DEFAULT_INCLUDE }.map(::Glob)
        val excludeGlobs = exclude.map(::Glob)
        val headers = linkedSetOf<String>()
        val directories = mutableListOf<String>()
        for (input in inputs) {
            val path = Path(input)
            val metadata = fileSystem.metadataOrNull(path) ?: throw HeaderDiscoveryException("no such file or directory: $input")
            val absolute = fileSystem.resolve(path)
            if (metadata.isDirectory) {
                directories += absolute.toString()
                val found = walk(absolute).map { it.toString() }.filter { file ->
                    val relative = file.removePrefix(absolute.toString()).removePrefix("/")
                    includeGlobs.any { it.matches(relative) } && excludeGlobs.none { it.matches(relative) }
                }
                if (found.isEmpty()) throw HeaderDiscoveryException("no headers found in directory: $input")
                headers += found.sorted()
            } else {
                headers += absolute.toString()
            }
        }
        if (headers.isEmpty()) throw HeaderDiscoveryException("no input headers")
        return DiscoveredHeaders(headers.toList(), directories)
    }

    private fun walk(directory: Path): List<Path> = fileSystem.list(directory).flatMap { child ->
        if (fileSystem.metadataOrNull(child)?.isDirectory == true) walk(child) else listOf(child)
    }

    companion object {
        val DEFAULT_INCLUDE = listOf("*.h", "*.hh", "*.hpp", "*.hxx")
        private val CPP_EXTENSIONS = setOf("hh", "hpp", "hxx", "h++")

        /** C++ when any header has a C++-only extension; `.h` headers are parsed as C, like cinterop does. */
        fun detectLanguage(headers: List<String>): Language =
            if (headers.any { it.substringAfterLast('.', "") in CPP_EXTENSIONS }) Language.CPP else Language.C
    }
}
