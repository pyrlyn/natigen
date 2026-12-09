package io.github.pyrlyn.natigen

/** Process exit codes; documented in `--help` and the README. */
enum class ExitCode(val code: Int, val meaning: String) {
    OK(0, "success"),
    OUT_OF_DATE(1, "--check found a missing or out-of-date output file"),
    USAGE(2, "invalid command line or natigen.toml"),
    UNSUPPORTED(3, "the headers use constructs the backend cannot express (e.g. C++ classes)"),
    PARSE_ERROR(4, "clang could not parse the headers"),
    LIBCLANG_NOT_FOUND(5, "libclang could not be found or loaded"),
    IO_ERROR(6, "an input could not be read or an output could not be written"),
    ENVIRONMENT(7, "the sysroot or a pkg-config package that was asked for is not available"),
}
