package io.github.pyrlyn.natigen

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

internal fun readTextOrNull(path: String): String? {
    val file = Path(path)
    if (!SystemFileSystem.exists(file)) return null
    return SystemFileSystem.source(file).buffered().use { it.readString() }
}

internal fun writeText(path: String, text: String) {
    val file = Path(path)
    file.parent?.let { SystemFileSystem.createDirectories(it) }
    SystemFileSystem.sink(file).buffered().use { it.writeString(text) }
}
