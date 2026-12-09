# T3. Done

All subtasks are closed: T3.1 audit, T3.2 `natigen.toml`, T3.3 detection, T3.4 CLI UX and
examples, T3.5 tests and docs. Existing options and the output of every pre-existing fixture are
unchanged (one `.java` fixed). The next steps (`mingwX64`, C-wrapper backend, `kotlin` backend)
are in `roadmap.md`. PR: https://github.com/pyrlyn/natigen/pull/5.

Checked on macOS arm64 by running the tests; Linux through the PR's CI; no cross-compiled
binary is counted as a pass.

The task was written as T2 on its branch; `main` took T2 for the release binaries (PR #4) first,
so the folders were renumbered to T3 and T3.1–T3.5 when `main` was merged in. Earlier commits on
the branch still say T2.
