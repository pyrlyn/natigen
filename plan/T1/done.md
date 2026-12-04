# T1. Done

Phase 1 of `PLAN.md` is implemented in PR https://github.com/pyrlyn/natigen/pull/2 (branch
`t1-phase1`).

## What was done

- Gradle multi-module Kotlin/Native build (`:core`, `:clang`, `:backend-def`, `:cli`, `:e2e`)
  for `macosArm64`, `linuxX64`, `linuxArm64`; tools pinned with mise.
- `:clang`: hand-written `libclang.def`; libclang is opened at runtime with `dlopen` and looked
  up through `--libclang`, `LIBCLANG_PATH`, `llvm-config`, Homebrew, apt and Xcode.
- `:core`: language-neutral `ApiModel`, header discovery, compiler flag merging, include layout
  (input / project / system headers), the `Backend` interface and `BackendRegistry`.
- `:backend-def`: the `def` backend (`headers`, `headerFilter`, `package`, compiler and linker
  options per platform, `excludedFunctions`, strict and non-strict enums).
- `:cli`: `natigen` binary with `--backend`, `--check`, `--help` and documented exit codes.
  C++ classes, templates, scoped enums, namespaces and C++-linkage functions are reported as
  errors with `file:line:col` (exit 3); `extern "C"` APIs are bound.
- `README.md` and `docs/parser-choice.md`.
- CI in CUE (`ci/workflows.cue`) generating `.github/workflows/ci.yml`.

## How it was checked

- Unit tests: def writer, enum style, def backend, compiler flags, globs, include layout,
  header discovery, backend registry, libclang locator, command line, generator.
- Golden tests: 16 cases in `fixtures/` (`expected.def`, `expected.api`, `expected.stderr`).
- End-to-end: zlib, sqlite3 and libcurl go through natigen, cinterop and Kotlin/Native calls.
- CI on commit `bea0440` passed: macOS arm64 (unit, golden, e2e), Linux x64 (unit, golden,
  e2e, linuxArm64 cross-build), Linux arm64 (cross-built unit and golden test binaries) and the
  generated-workflow check.
