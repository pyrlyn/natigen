# Toolchain

| Program | How to install | Why here | Source |
| --- | --- | --- | --- |
| Java (Temurin 25) | mise | Runs Gradle and the Kotlin compiler | https://github.com/adoptium/temurin-build |
| Gradle | mise | Build | https://github.com/gradle/gradle |
| Kotlin/Native | Gradle (downloaded by the Kotlin plugin) | Compiler and `cinterop` | https://github.com/JetBrains/kotlin |
| CUE | mise | Source of the CI workflows | https://github.com/cue-lang/cue |
| LLVM / libclang | Homebrew (`llvm` or `llvm@N`) or apt (`libclang-18-dev`); not in the mise registry | `clang-c` headers at build time, libclang at run time. Release archives do not bundle it | https://github.com/llvm/llvm-project |

## Gradle (Maven Central)

| Package | Where | Source | Why here |
| --- | --- | --- | --- |
| org.jetbrains.kotlin.multiplatform | local | https://github.com/JetBrains/kotlin | Kotlin/Native build |
| com.github.ajalt.clikt:clikt-core | local | https://github.com/ajalt/clikt | Command-line parsing (core module, no terminal dependency) |
| org.jetbrains.kotlinx:kotlinx-io-core | local | https://github.com/Kotlin/kotlinx-io | File system access on Kotlin/Native |
| com.akuleshov7:ktoml-core | local | https://github.com/orchestr7/ktoml | Reads `natigen.toml` (tree parser, with line numbers for diagnostics) |
