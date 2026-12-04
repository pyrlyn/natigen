package io.github.pyrlyn.natigen

import kotlin.system.exitProcess

fun main(args: Array<String>) {
    exitProcess(runNatigen(args.toList(), Console.System).code)
}
