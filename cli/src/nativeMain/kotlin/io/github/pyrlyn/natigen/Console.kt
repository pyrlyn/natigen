package io.github.pyrlyn.natigen

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.fflush
import platform.posix.fputs
import platform.posix.stderr
import platform.posix.stdout

/** Where the CLI prints; tests capture it instead of the process streams. */
interface Console {
    fun out(text: String)

    fun err(text: String)

    object System : Console {
        @OptIn(ExperimentalForeignApi::class)
        override fun out(text: String) {
            fputs(text, stdout)
            fflush(stdout)
        }

        @OptIn(ExperimentalForeignApi::class)
        override fun err(text: String) {
            fputs(text, stderr)
            fflush(stderr)
        }
    }
}
