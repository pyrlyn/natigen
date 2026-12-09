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
- One `natigen.toml` describes one binding; settings resolve per key as command line, then
  config, then default, and a command-line list replaces the config's list (T3.2,
  `docs/config.md`).
- pkg-config runs only for packages that are named; its flags are host flags
  (`compilerOpts.<host>`), never the portable `compilerOpts` (T3.3).
- The sysroot is used for parsing and never written to the `.def`: cinterop brings its own (T3.3).
- `headerFilter` never takes headers from a system include root, any `usr/include` or a shared
  package-manager prefix just because they sit next to an input (T3.3).
- A platform counts as passing only when its test binary ran there; cross-compiling proves it
  builds (T3, `docs/architecture.md`).

## Findings

The T3 audit of the parser, model and backends is in `docs/audit.md`.
