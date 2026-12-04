# natigen agent instructions

If an `AGENTS.md` or `CLAUDE.md` exists higher in the tree, follow it too; on conflict, ask the creator.

- `PLAN.md` is the specification. Tasks live in `plan/`.
- Everything in the repository is English.
- Build and test: `mise install`, then `gradle build` and `gradle macosArm64Test` (or `linuxX64Test`).
  libclang must be installed (Homebrew `llvm` or apt `libclang-dev`).
- Golden fixtures live in `fixtures/<case>/`; regenerate with `NATIGEN_UPDATE_GOLDEN=1 gradle macosArm64Test`
  and review every changed `expected.*` file.
- CI workflows are written in CUE under `ci/`; regenerate the YAML with `ci/generate.sh`, never edit
  `.github/workflows/*.yml` by hand.
- Backends stay pure: no file I/O and no libclang calls in `backend-*` modules.
