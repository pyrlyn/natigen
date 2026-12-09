# T2. Done

Native release binaries are published as GitHub Release [v0.1.0](https://github.com/pyrlyn/natigen/releases/tag/v0.1.0).
The tag points at `3d01fa4` on branch `t2-releases`. Pull request: https://github.com/pyrlyn/natigen/pull/4.

## What was done

- `VERSION` is linked into the binary. `natigen --version` prints `natigen 0.1.0`.
- Release archives are flat gzip tarballs with one executable, `natigen`, named as Rust triples so mise can select them: macOS Apple Silicon, Linux x86_64, Linux arm64. Intel macOS is rejected.
- `packaging/install.sh` installs and upgrades under `~/.local` without sudo, checks SHA-256 before replacing the binary, and leaves the previous binary in place when the download is empty, corrupt, or not a single regular file.
- libclang is not bundled. The formula depends on Homebrew `llvm`. Linux packages document `libclang-18-dev`. A missing library exits 5 and names those packages.
- The Homebrew formula is rendered at stage time and uploaded as `natigen.rb`. mise installs `github:pyrlyn/natigen@0.1.0`.
- CI stays generated from `ci/workflows.cue`. The tag workflow builds that commit, smoke-tests each archive on its target OS, attests the archives, and publishes the release only after checksums and attestations match. A failed publish deletes the draft.

## How it was checked

- `packaging/install_test.sh` and `packaging/publish_test.sh` (dash): bad checksums, empty and non-archive downloads, a symlink member, an unwritable directory, Intel macOS, and a draft whose digests do not match.
- macOS arm64 smoke of the release archive: `natigen --version`, fixture goldens and `--check`, zlib, sqlite3, and libcurl, upgrade, uninstall.
- Linux arm64 archive, cross-built then executed on the arm64 runner and in a fresh Ubuntu 24.04 container: generation fails until `libclang-18-dev` is installed, then the same library and golden checks pass. The cross-compile job does not count as that pass.
- Release workflow run [48201534808](https://github.com/pyrlyn/natigen/actions/runs/48201534808) succeeded, including the publish job. The release is not a draft. `SHA256SUMS` matches the assets. `gh attestation verify` accepts each archive; the attestations are from `pyrlyn/natigen` workflow `Release` at `refs/tags/v0.1.0` and commit `3d01fa4`.
