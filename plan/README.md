# natigen

GitHub: https://github.com/pyrlyn/natigen

Kotlin/Native CLI that parses C/C++ headers with libclang and writes `.def` files for
Kotlin/Native `cinterop`. The specification is `PLAN.md`.

## Decisions

- libclang is loaded at runtime with `dlopen`, not linked: see `docs/parser-choice.md`.
- Release archives do not bundle libclang. A bundled LLVM shared library is large, version-locked,
  and would hide a dependency the binary already looks up
  (`--libclang`, `LIBCLANG_PATH`, `llvm-config`, Homebrew `llvm` / `llvm@N`, apt, Xcode).
  Installers, the Homebrew formula (`depends_on "llvm"`), and the docs name that package.
  The tag workflow publishes only after each archive has run on its target OS.
