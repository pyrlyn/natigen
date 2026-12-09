# Parser choice

natigen must not contain its own C/C++ parser (`PLAN.md`, step 2). This note records which
existing parser it builds on and why. Sources were checked on 2026-12-04.

## Requirements

- Full C semantics after preprocessing: types, typedef chains, record layout (size, alignment,
  packing), enum values, and the target triple the headers are parsed for.
- Macros: object-like macros with their tokens; function-like macros recognised so they can be
  skipped.
- C++ awareness: classes, templates, namespaces and `extern "C"` blocks must be *recognised*
  so that unsupported constructs are reported with `file:line`.
- The same view of the headers that Kotlin/Native `cinterop` has, so a `.def` that natigen
  writes behaves the same in `cinterop`.
- Callable from a Kotlin/Native binary (no JVM).

## Options

| Option | What it is | Fit |
| --- | --- | --- |
| **libclang** | Clang's C API (`clang-c/Index.h`); Clang's docs call it "a stable high level C interface to clang" ([Tooling](https://clang.llvm.org/docs/Tooling.html), [API reference](https://clang.llvm.org/doxygen/group__CINDEX.html); LLVM 18 and 23 headers used here). | Full C and C++ semantics, preprocessor record, record layout (`clang_Type_getSizeOf`/`getAlignOf`), target info. A plain C API, so `cinterop` can bind it. **Chosen.** |
| CastXML | "C-family abstract syntax tree XML output tool"; it builds against the LLVM/Clang SDK ([README](https://github.com/CastXML/CastXML), release v0.8.0). | Same Clang front end, but runs as a separate process and natigen would have to parse its XML. Kept as a possible out-of-process fallback; not needed while libclang works in-process. |
| tree-sitter-c / tree-sitter-cpp | Grammars for the tree-sitter incremental parser ([tree-sitter-c](https://github.com/tree-sitter/tree-sitter-c) v0.24.2, [tree-sitter-cpp](https://github.com/tree-sitter/tree-sitter-cpp)). | Concrete syntax trees of the text as written: preprocessor directives are syntax nodes (`preproc_def`, `preproc_call`, ... in [`grammar.js`](https://github.com/tree-sitter/tree-sitter-c/blob/master/grammar.js)), not evaluated; no type resolution, no layout. Unfit for a binding generator; at most useful for quick scans. |

## Prior art (not dependencies)

- Rust `bindgen` "uses `libclang` to parse C and C++ header files"
  ([README](https://github.com/rust-lang/rust-bindgen), release v0.73.2). Its `clang-sys` crate
  can load libclang at runtime (`runtime` feature) and honours `LIBCLANG_PATH`
  ([README](https://github.com/KyleMayes/clang-sys), tag v1.9.1). natigen copies that idea.
- Java `jextract` "depends on the C libclang API" ([README](https://github.com/openjdk/jextract)).
- The Kotlin/Native interop indexer (`kotlin-native/Interop/Indexer` in
  [JetBrains/kotlin](https://github.com/JetBrains/kotlin/tree/master/kotlin-native/Interop/Indexer))
  depends on `:kotlin-native:libclangInterop` and calls `clang_parseTranslationUnit`, i.e.
  `cinterop` itself is libclang-based. Using libclang keeps natigen's view of a header close to
  what `cinterop` will see.

## How natigen uses libclang

- `clang/src/nativeInterop/cinterop/libclang.def` is written by hand. It includes
  `clang-c/Index.h` for the types only and exposes `ng_*` forwarders; the real `clang_*` symbols
  are resolved with `dlopen`/`dlsym` when natigen starts. Consequences:
  - the lookup order `--libclang`, `LIBCLANG_PATH`, `llvm-config --libdir`, Homebrew
    (`llvm`, then versioned `llvm@N` kegs), apt, and Xcode is possible at runtime;
  - Linux targets cross-compile on macOS (and vice versa) without a libclang to link against;
  - only `clang-c` headers are needed at build time.
- Kotlin/Native callbacks cannot take structs by value, so `clang_visitChildren` and
  `clang_getInclusions` are driven from small C helpers in the same `.def` that collect results
  into arrays.
- All headers are parsed as one translation unit (an in-memory umbrella file), which removes
  duplicates from include guards and `#pragma once` the same way the compiler does.
- libclang opened through `dlopen` does not always locate its resource directory (builtin headers
  such as `stdarg.h`); natigen passes `-resource-dir <libdir>/clang/<version>` itself.
