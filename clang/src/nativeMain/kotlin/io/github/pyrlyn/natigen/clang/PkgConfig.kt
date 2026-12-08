package io.github.pyrlyn.natigen.clang

class PkgConfigException(message: String) : Exception(message)

/** Flags pkg-config gave for [packages]: for clang and `compilerOpts`, and for `linkerOpts`. */
data class PkgConfigFlags(val packages: List<String>, val compilerOptions: List<String>, val linkerOptions: List<String>) {
    companion object {
        val NONE = PkgConfigFlags(emptyList(), emptyList(), emptyList())
    }
}

/**
 * Asks pkg-config for the compiler and linker flags of libraries, only when the user names
 * them (`--pkg-config NAME`, `pkg-config = [...]`). The flags describe the host, so natigen
 * writes them to the host platform's keys of the `.def`, never to the shared ones.
 */
class PkgConfig(private val run: (String) -> CommandResult? = ::runCommand) {
    fun query(packages: List<String>): PkgConfigFlags {
        if (packages.isEmpty()) return PkgConfigFlags.NONE
        // Package names come from the command line or a config file and reach a shell.
        packages.filterNot { PACKAGE_NAME.matches(it) }.forEach {
            throw PkgConfigException("pkg-config: invalid package name '$it' (letters, digits and . _ + - @, not starting with -)")
        }
        if (run("$PKG_CONFIG --version")?.status != 0) {
            throw PkgConfigException(
                "pkg-config not found, but --pkg-config asks for ${packages.joinToString()}. Fix: install it " +
                    "(macOS: `brew install pkgconf`, Debian/Ubuntu: `apt install pkg-config`) or pass the flags yourself.",
            )
        }
        for (name in packages) {
            if (run("$PKG_CONFIG --exists $name")?.status != 0) {
                throw PkgConfigException(
                    "pkg-config: package '$name' not found. Fix: install its development package, or add the directory " +
                        "holding $name.pc to PKG_CONFIG_PATH (Homebrew keg-only formulae: \$(brew --prefix <formula>)/lib/pkgconfig).",
                )
            }
        }
        val names = packages.joinToString(" ")
        return PkgConfigFlags(packages, flags("--cflags", names), flags("--libs", names))
    }

    private fun flags(kind: String, names: String): List<String> {
        val result = run("$PKG_CONFIG $kind $names")
        if (result?.status != 0) throw PkgConfigException("pkg-config $kind $names failed")
        return splitShellWords(result.output)
    }

    private companion object {
        const val PKG_CONFIG = "pkg-config"
        // No leading '-': pkg-config would read the name as an option.
        val PACKAGE_NAME = Regex("""[A-Za-z0-9_.+@][A-Za-z0-9_.+@-]*""")
    }
}

/** Splits pkg-config output the way a shell would: whitespace separates, quotes and backslashes escape. */
internal fun splitShellWords(text: String): List<String> {
    val words = mutableListOf<String>()
    val current = StringBuilder()
    var inWord = false
    var quote: Char? = null
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            quote != null && c == quote -> quote = null
            quote == '\'' -> current.append(c)
            c == '\\' && i + 1 < text.length -> {
                current.append(text[++i])
                inWord = true
            }
            quote == '"' -> current.append(c)
            c == '"' || c == '\'' -> {
                quote = c
                inWord = true
            }
            c.isWhitespace() -> if (inWord) {
                words += current.toString()
                current.clear()
                inWord = false
            }
            else -> {
                current.append(c)
                inWord = true
            }
        }
        i++
    }
    if (inWord) words += current.toString()
    return words
}
