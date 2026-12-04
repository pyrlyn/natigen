# natigen plan

natigen is a Kotlin/Native command-line tool. It takes C/C++ header files as input, parses them with libclang, and writes `.def` files for Kotlin/Native `cinterop`.

## Architecture: shared core, pluggable backends

The generator is split into a fixed core and swappable output backends.

- Core (same for every backend): libclang parsing, header discovery, and type mapping into a language-neutral model (`ApiModel`: functions, structs, unions, enums, typedefs, macros, and later classes and templates, each with source location and target triple).
- Backend: turns the `ApiModel` into output files in one target format. The core never knows which format is produced.

Backend contract (in `:core`):

```kotlin
interface Backend {
    val id: String                      // "def", "kotlin", "c-wrapper", ...
    fun options(): List<BackendOption>  // backend-specific CLI/config options
    fun validate(model: ApiModel, config: BackendConfig): List<Diagnostic>
    fun generate(model: ApiModel, config: BackendConfig): List<GeneratedFile> // path + content
}
```

- Input: the parsed, type-mapped `ApiModel` plus that backend's config. Output: generated files in the target format, plus diagnostics for anything it cannot express.
- Backends are pure: no file I/O and no libclang calls; the CLI writes files, which keeps backends easy to golden-test.
- Backends register in a `BackendRegistry` and are chosen with `--backend <id>` (default `def`).
- Initial backend: `.def` files for `cinterop`. Planned: direct Kotlin/Native binding generation (`kotlin`), the C wrapper layer from Phase 2 (`c-wrapper`), and other formats.
- Modules: `:core`, `:clang`, `:backend-def` (later `:backend-kotlin`, `:backend-c-wrapper`), `:cli`.

## 1. Kotlin/Native project and CLI entry point
- Kotlin Multiplatform Gradle build with native targets only: macosArm64, linuxX64, linuxArm64 (mingwX64 later).
- One executable (`binaries.executable { entryPoint = "io.github.pyrlyn.natigen.main" }`); no JVM at runtime.
- Tools pinned in `mise.toml`; modules `:core` (model + writer), `:clang` (libclang bindings), `:cli`.

## 2. libclang integration
- Requirement: do not write a C/C++ parser from scratch. Evaluate existing mature parsers first and build on the best fit; record the decision in `docs/parser-choice.md`.
- Primary option: libclang (stable C API, full C and C++ semantics, macros, target triples). Kotlin/Native's own `cinterop` uses it too, so results match what `cinterop` sees.
- Also evaluated:
  - CastXML: dumps clang's AST as XML; useful as an out-of-process fallback.
  - tree-sitter-c / tree-sitter-cpp: fast and robust but syntax-only (no types, no preprocessor), so only for quick scans.
  - Prior art to borrow from (not dependencies): Rust `bindgen` and Java `jextract` (both libclang-based), and the Kotlin/Native interop indexer.
- Kotlin/Native bindings to the libclang C API (`clang-c/Index.h`) via `cinterop` with a hand-written `libclang.def`. JNI is not used: it only applies to the JVM.
- libclang lookup order: `--libclang`, `LIBCLANG_PATH`, `llvm-config --libdir`, then Homebrew/apt defaults.
- A thin safe wrapper over `CXIndex`, `CXTranslationUnit` and cursors with explicit disposal.

## 3. Header discovery and parsing
- Accept header files and directories (recursive, with include/exclude globs).
- Parse each header with `clang_parseTranslationUnit` using the given `-I`/`-D`/`-std` flags and target triple.
- Follow `#include`s (`clang_getInclusions`) and separate project headers from system headers.
- Collect public declarations (functions, structs, enums, typedefs, macros) to derive `headerFilter` and exclusions.

## 4. `.def` generation (initial backend)
- Implemented as the `def` backend against the contract above.
- Write `headers`, `headerFilter`, `package`, `compilerOpts`, `linkerOpts`, plus optional `staticLibraries`, `libraryPaths`, `excludedFunctions`.
- Per-platform keys (`compilerOpts.osx`, `linkerOpts.linux`) when flags differ.
- Deterministic output: stable key order and sorted lists.

## 5. CLI arguments
- `natigen <headers-path...> -o <out.def> [--package <pkg>] [--compiler-opt <flag>]... [--linker-opt <flag>]... [--target <triple>]`
- `--check`: compare against an existing `.def` and exit non-zero on drift (for CI).
- `--help`, clear error messages and documented exit codes.

## 6. Testing with real C/C++ headers
- Comprehensive unit tests, one fixture header plus golden `.def` per case:
  - simple functions (void, scalar args, variadic);
  - structs and unions, including anonymous and packed;
  - enums (plain, typed, flag-style) and their strict/non-strict mapping;
  - macros (constants, expressions, function-like macros that must be skipped);
  - pointers, const pointers, pointer-to-pointer, opaque handles;
  - fixed-size and flexible arrays;
  - function pointers and callback typedefs;
  - nested types (structs inside structs, typedef chains);
  - C++ classes behind `extern "C"` wrappers, plus clear errors for unsupported C++ (classes and templates are reported, not bound, since `cinterop` is C/Objective-C only);
  - templates: detected and reported as unsupported;
  - include guards and `#pragma once` (no duplicate headers);
  - multiple headers with cross-includes, `headerFilter` correctness, and system-header exclusion.
- Golden tests: fixture headers (plain C, nested includes, macros, enums, C++ `extern "C"`) and expected `.def` files.
- Real libraries: zlib, sqlite3, libcurl. Generate the `.def`, run `cinterop`, and compile and run a small Kotlin/Native program against it.
- CI on macOS arm64 and Linux x64/arm64 with a pinned libclang.

## Phase 2: C bindings for C++ classes and templates

Not part of the initial release. Phase 1 (steps 1-6) covers C headers and `extern "C"` APIs only; Phase 2 starts after that ships.

`cinterop` understands only C (and Objective-C), so natigen generates a pure-C wrapper layer for C++ APIs: a C header plus a C++ shim source (`extern "C"` functions) compiled into a static library, and a `.def` that points at both.

- Classes: each class maps to a C struct whose first field is a vtable pointer (`struct Foo { const struct Foo_vtable *vtbl; ... }`) when the class has virtual methods, or to an opaque handle when layout must stay hidden. The shim owns the real C++ object.
- Methods: become free functions with an explicit `this` pointer as the first argument, e.g. `int Foo_size(const struct Foo *self)`. Overloads get stable mangled-suffix names (`Foo_add_int`, `Foo_add_double`).
- Virtual methods: called through the vtable pointer so overrides in derived classes still dispatch correctly.
- Constructors and destructors: become alloc/free functions, `struct Foo *Foo_new(...)` and `void Foo_free(struct Foo *self)`; each constructor overload gets its own `Foo_new_*`.
- Templates: never bound generically. The user lists explicit instantiations with concrete type arguments (for example `std::vector<int>`, `Box<float>`) in `natigen.toml` or via `--instantiate`; natigen emits the explicit instantiation in the shim and a separately named C wrapper per instantiation (`vector_int_push_back`).
- Exceptions: caught at the shim boundary and turned into error codes plus a `natigen_last_error()` message; nothing unwinds into Kotlin.
- Tests: golden tests for classes, inheritance, virtual dispatch, overloads, constructors/destructors and listed template instantiations, plus an end-to-end Kotlin/Native call through the generated shim.
