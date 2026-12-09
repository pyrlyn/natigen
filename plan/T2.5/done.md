# T2.5. Done

Tests: 70 → 127 on macOS arm64, golden fixtures 22 → 27, e2e generates zlib/sqlite3/libcurl
bindings from the example configs and reruns with `--check` for repeatability. Docs:
`docs/architecture.md` (pipeline, detection, ABI, limitations, what each test proves),
`docs/config.md`, `docs/audit.md`, README. PR: https://github.com/pyrlyn/natigen/pull/5 (commit 4fcba96).

Checked: `gradle build macosArm64Test :e2e:macosArm64Test` passes locally (runtime on macOS
arm64). Linux x64 and arm64 rely on the existing CI jobs of the PR; Windows has unit tests only.
