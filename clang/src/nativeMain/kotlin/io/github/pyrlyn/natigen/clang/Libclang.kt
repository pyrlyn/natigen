package io.github.pyrlyn.natigen.clang

import io.github.pyrlyn.natigen.clang.native.ng_getClangVersion
import io.github.pyrlyn.natigen.clang.native.ng_load
import kotlinx.cinterop.toKString

/** The process-wide libclang, opened with dlopen. Load once before parsing. */
object Libclang {
    var loadedPath: String? = null
        private set

    /** Opens the library at [path]; throws [LibclangNotFoundException] when it is not a usable libclang. */
    fun load(path: String) {
        tryLoad(path)?.let { throw LibclangNotFoundException("cannot load libclang: $it") }
    }

    /** Opens the library at [path]; returns null on success, else why it could not be used. */
    fun tryLoad(path: String): String? {
        if (loadedPath == path) return null
        check(loadedPath == null) { "libclang is already loaded from $loadedPath" }
        ng_load(path)?.let { return it.toKString() }
        loadedPath = path
        return null
    }

    fun version(): String = ng_getClangVersion().consume()
}
