---
status: in progress
priority: P0
complexity: 5
readiness: 100%
agent: Claude Code / claude-opus-5-5
---

# T1. Phase 1: Kotlin/Native CLI that writes cinterop `.def` files

Implement steps 1 to 6 of `PLAN.md`: a native `natigen` binary that parses C headers (and C++
headers exposing `extern "C"` APIs) with libclang, builds a language-neutral `ApiModel`, and
writes `.def` files through the pluggable `def` backend. C++ classes and templates are
reported as unsupported, never bound. Phase 2 is out of scope.

Done when the binary builds for macosArm64, linuxX64 and linuxArm64; golden, unit and
end-to-end tests (zlib, sqlite3, libcurl through `cinterop`) pass in CI on macOS arm64 and
Linux; `README.md` and `docs/parser-choice.md` exist.

## Execution plan

1. Gradle KMP build (`build-logic` convention plugin, version catalog), `mise.toml`, modules
   `:core`, `:clang`, `:backend-def`, `:cli`, `:e2e`.
2. `:clang`: hand-written `libclang.def`; libclang is loaded at runtime with `dlopen` so the
   lookup order (`--libclang`, `LIBCLANG_PATH`, `llvm-config --libdir`, Homebrew/apt) works
   and linux targets cross-compile without a libclang to link. Safe wrappers with explicit
   disposal.
3. `:core`: `ApiModel`, type mapping, `Backend`/`BackendRegistry`, diagnostics; `:clang`
   builds the model from one umbrella translation unit and classifies project vs system
   headers.
4. `:backend-def`: `headers`, `headerFilter`, `package`, `compilerOpts`, `linkerOpts`,
   `staticLibraries`, `libraryPaths`, `excludedFunctions`, strict/non-strict enums,
   per-platform keys; sorted, deterministic output.
5. `:cli`: Clikt CLI, backend options registered from the registry, `--check`, exit codes.
6. Tests: golden fixtures (`fixtures/<case>/`), unit tests, `:e2e` module that generates
   `.def` files for zlib, sqlite3 and libcurl, runs `cinterop` and executes a program.
7. CI in CUE (`ci/`), generated workflow YAML; README, `docs/parser-choice.md`.

Verify: `gradle build` plus host tests (`gradle macosArm64Test` / `linuxX64Test`) and
`gradle :e2e:runE2e` locally; CI green on the PR.
