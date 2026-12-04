# natigen plan

natigen scans C/C++ headers with libclang and generates `.def` files for Kotlin/Native `cinterop`.

## 1. Project setup
- Language: Kotlin/Native (macosArm64, linuxX64, linuxArm64; mingwX64 later), single CLI binary, no JVM at runtime.
- Build: Gradle (Kotlin DSL) with a shared version catalog; tools pinned in `mise.toml`.
- Layout: `:core` (model + generator), `:clang` (libclang bindings), `:cli`.
- Group `io.github.pyrlyn`, license Apache-2.0.

## 2. libclang integration
- Bind libclang's C API (`clang-c/Index.h`) through `cinterop` with a hand-written `libclang.def` (bootstrap).
- Locate libclang via `--libclang`, `LIBCLANG_PATH`, `llvm-config --libdir`, then common Homebrew/apt paths.
- Wrap `CXIndex`, `CXTranslationUnit` and cursors in a small safe Kotlin API with explicit disposal (`use {}`).

## 3. Header discovery
- Inputs: header files, directories (recursive with include/exclude globs), or a `pkg-config` package name.
- Parse each entry header with `clang_parseTranslationUnit` using user `-I`/`-D`/`-std` flags and the target triple.
- Walk `#include` directives with `clang_getInclusions` to build the dependency graph; split own headers from system headers.
- Collect public symbols (functions, structs, enums, typedefs, macros) to derive `headerFilter` and `excludedFunctions`.

## 4. `.def` generation logic
- Fields: `headers`, `headerFilter`, `package`, `compilerOpts`, `linkerOpts`, `staticLibraries`, `libraryPaths`, `excludedFunctions`, `strictEnums`/`nonStrictEnums`, `noStringConversion`.
- Per-target sections (`compilerOpts.osx`, `linkerOpts.linux`, ...) when flags differ by platform.
- Flags from CLI options, `pkg-config --cflags/--libs` and an optional `natigen.toml` config.
- Deterministic output (sorted keys, stable ordering) so diffs stay readable.
- Optional custom-declarations block after `---`, copied verbatim from a user file.

## 5. CLI interface
- `natigen generate <headers...> --package <pkg> -o <file.def> [--target <triple>] [-I ..] [-D ..] [--pkg-config <name>] [--link <lib>]`
- `natigen scan <headers...>`: print discovered headers and symbols without writing a file.
- `natigen check <file.def>`: verify that the `.def` is current against the headers (non-zero exit on drift, for CI).
- Exit codes and error messages documented in the README.

## 6. Testing approach
- Unit tests for the `.def` writer and the config/flag merging (golden files).
- Fixture C/C++ headers (plain C, nested includes, macros, enums, C++ `extern "C"`), with golden `.def` outputs.
- End-to-end test: generate a `.def`, run `cinterop` on it, and compile a tiny Kotlin/Native program that calls the library.
- Real-library smoke tests in CI: zlib, sqlite3, libcurl.
- CI on macOS arm64 and Linux x64/arm64; libclang pinned per runner.

## 7. Release
- Prebuilt binaries attached to GitHub releases; later a Gradle plugin that runs natigen before `cinterop`.
