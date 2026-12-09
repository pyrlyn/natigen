# natigen

GitHub: https://github.com/pyrlyn/natigen

Kotlin/Native CLI that parses C/C++ headers with libclang and writes `.def` files for
Kotlin/Native `cinterop`. The specification is `PLAN.md`.

## Decisions

- libclang is loaded at runtime with `dlopen`, not linked: see `docs/parser-choice.md`.
- One `natigen.toml` describes one binding; settings resolve per key as command line, then
  config, then default, and a command-line list replaces the config's list (T2.2,
  `docs/config.md`).
- pkg-config runs only for packages that are named; its flags are host flags
  (`compilerOpts.<host>`), never the portable `compilerOpts` (T2.3).
- The sysroot is used for parsing and never written to the `.def`: cinterop brings its own (T2.3).
- `headerFilter` never takes headers from a system include root, any `usr/include` or a shared
  package-manager prefix just because they sit next to an input (T2.3).
- A platform counts as passing only when its test binary ran there; cross-compiling proves it
  builds (T2, `docs/architecture.md`).

## Findings

The T2 audit of the parser, model and backends is in `docs/audit.md`.
