---
status: in progress
priority: P1
complexity: 4
readiness: 100%
agent: Claude Code / claude-opus-5-5
---

# T3. Generator and CLI quality

Make natigen dependable on real projects without breaking the existing CLI or its
deterministic output: audit the parser, model and backends, add a `natigen.toml` project
config, detect libclang and the SDK predictably, improve diagnostics, widen the tests and
document the architecture. Release packaging and CI workflows are out of scope (another
agent owns them); this task does not touch `.github/`, `ci/` or packaging.

Done when T3.1 to T3.5 are closed and one PR carries them with measured results (test and
fixture counts before and after, which platforms ran which tests). A cross-compiled binary
is never reported as a runtime pass.

## Subtasks

- T3.1 Audit of the libclang parser, `ApiModel`, `def` and `jvm` backends; fix what it finds.
- T3.2 `natigen.toml`: CLI > config > defaults, diagnostics for unknown or invalid keys.
- T3.3 Detection of libclang, SDK/sysroot and (opt-in) pkg-config libraries.
- T3.4 CLI UX: `--doctor`, better `--check` output, examples for real libraries.
- T3.5 Tests (golden, unit, e2e, negative, repeatability) and docs (architecture, ABI, limits).

## Execution plan

1. Audit (`docs/audit.md`): read every `:clang`, `:core`, `:backend-*` source; list findings
   with severity; fix them in the modules they belong to, each with a test.
2. Config: `:cli` reads TOML with ktoml (maintained, Kotlin/Native targets incl. mingwX64);
   `--config FILE`, else `./natigen.toml`, `--no-config` to skip. Relative paths resolve
   against the config file. Scalars: CLI wins; lists: a CLI list replaces the config list.
   Backend options live in a `[<backend id>]` table. Unknown keys and wrong types are errors
   with the key and a "did you mean" hint (exit 2).
3. Detection: `LibclangLocator` learns Fedora/Arch `libclang.so.N`, Homebrew `llvm@N` kegs,
   the active Xcode (`xcode-select -p`), and tries the next auto-found candidate when one
   fails to load (wrong architecture), reporting why. Sysroot: `--sysroot`/config >
   `-isysroot` in flags > `SDKROOT` > `xcrun --sdk <sdk for the target triple>` for Apple
   targets > none. pkg-config only when asked (`--pkg-config NAME`, `pkg-config = [...]`):
   its flags are used for parsing and written to the host platform's `compilerOpts.<p>` /
   `linkerOpts.<p>` so the shared keys stay portable. Shared prefixes (`/usr/local/include`,
   `/opt/homebrew/include`, `/opt/local/include`) never make sibling headers part of the
   project, so `headerFilter` never picks up unrelated system headers.
4. UX: `--doctor` prints version, host, config file, libclang (path, version, how it was
   found), resource dir, target, sysroot (and why), pkg-config results, then exits 0 or
   the matching error code. `--check` names the first differing line. Warnings for unknown
   cinterop platform suffixes. `examples/{zlib,sqlite3,curl}/natigen.toml`, used by `:e2e`.
5. Tests: unit tests for config, locator (macOS, Linux, Windows paths), sysroot choice,
   include layout; golden negatives (syntax error, missing include, bad config, unknown
   platform); e2e runs each example through natigen, `--check` (repeatability), cinterop
   and a Kotlin/Native call.
6. Docs: `docs/architecture.md` (pipeline, modules, ABI notes, limits), `docs/config.md`,
   README; PR with before/after numbers.

Verify: `gradle build macosArm64Test :e2e:macosArm64Test` on macOS arm64 locally; Linux x64
and the linuxArm64 runner through the existing CI on the PR.
