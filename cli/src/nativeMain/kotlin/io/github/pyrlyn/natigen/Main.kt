package io.github.pyrlyn.natigen

import io.github.pyrlyn.natigen.worker.Worker
import kotlin.system.exitProcess

/**
 * natigen-kotlin has no command line: natigen-cli starts it as `natigen-kotlin --worker`,
 * writes one JSON request to stdin and reads one JSON response from stdout
 * (natigen-cli docs/contract.md). Logs go to stderr.
 */
fun main(args: Array<String>) {
    val input = generateSequence(::readlnOrNull).joinToString("\n")
    val result = Worker().run(args.toList(), input)
    Console.System.out(result.response)
    exitProcess(result.exitCode)
}
