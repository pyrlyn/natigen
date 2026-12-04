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
        if (loadedPath == path) return
        check(loadedPath == null) { "libclang is already loaded from $loadedPath" }
        ng_load(path)?.let { throw LibclangNotFoundException("cannot load libclang: ${it.toKString()}") }
        loadedPath = path
    }

    fun version(): String = ng_getClangVersion().consume()
}
