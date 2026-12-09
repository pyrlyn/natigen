package io.github.pyrlyn.natigen.clang

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import platform.posix.fgets
import platform.posix.getenv
import platform.posix.pclose
import platform.posix.popen

private const val READ_BUFFER_SIZE = 4096
private const val EXIT_STATUS_SHIFT = 8
private const val EXIT_STATUS_MASK = 0xFF

/** The exit status of a command and what it printed on stdout. */
data class CommandResult(val status: Int, val output: String)

/**
 * Runs [command] through `sh -c` with stderr discarded. Callers build [command] from fixed
 * text and values they have validated: nothing from a config file reaches the shell unchecked.
 */
internal fun runCommand(command: String): CommandResult? = memScoped {
    val pipe = popen("$command 2>/dev/null", "r") ?: return null
    val buffer = allocArray<ByteVar>(READ_BUFFER_SIZE)
    val output = StringBuilder()
    while (fgets(buffer, READ_BUFFER_SIZE, pipe) != null) {
        output.append(buffer.toKString())
    }
    val status = (pclose(pipe) shr EXIT_STATUS_SHIFT) and EXIT_STATUS_MASK
    CommandResult(status, output.toString().trim())
}

/** Runs [command] and returns its trimmed stdout, or null when it fails or prints nothing. */
internal fun runForOutput(command: String): String? =
    runCommand(command)?.takeIf { it.status == 0 && it.output.isNotEmpty() }?.output

internal fun environment(name: String): String? = getenv(name)?.toKString()?.takeIf { it.isNotEmpty() }
