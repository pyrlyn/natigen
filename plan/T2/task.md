---
status: in progress
priority: P0
complexity: 5
readiness: 90%
agent: Cursor / grok-4.7
---

# T2. Binary releases and installation

Users should install a native `natigen` binary without a JVM, Gradle, or a C compiler.
libclang stays a visible system dependency: the archives do not bundle it.

Done when a tag `vX.Y.Z` whose `VERSION` file matches is the only commit that can be
published; macOS Apple Silicon, Linux x86_64, and Linux arm64 each produce one archive
containing the `natigen` executable; the publish job creates the GitHub Release only
after those archives have been smoke-tested on the target OS (the linuxArm64
cross-compile is not that test), checksums match, and GitHub artifact attestations
verify. The installer checks SHA-256 before it replaces a binary, installs under the
user directory without sudo, and reports a missing libclang instead of hiding it.
Homebrew formula, mise asset names, install docs, and the platform matrix ship in the
same change.

## Execution plan

1. Bake `VERSION` / `-Pnatigen.version` into the binary and print `natigen <version>`.
2. `packaging/`: archive layout, installer, smoke, fresh-libclang container, formula, publish.
3. Extend `ci/workflows.cue` (regenerate YAML): keep the current test jobs, add archive
   smoke on each target, and a tag-only release workflow that publishes last.
4. Document install paths and the libclang decision.
5. Verify: `packaging/install_test.sh`, host release smoke on macOS arm64, CI on the PR.
   Tag `v0.1.0` only after those checks are green.

Check: install from the archive, `natigen --version`, `.def` for zlib, sqlite3, and
libcurl, fixture golden files and `--check`, upgrade, uninstall, and a clean failure
when libclang is absent.
