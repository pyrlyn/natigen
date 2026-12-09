#!/bin/sh
# Proves libclang is a real system dependency: a new Ubuntu root has none, then the apt package is enough.
# Cross-compiling the binary is not this check. The container runs the archive built for its own architecture.
set -eu

script_dir=$(CDPATH='' cd -- "$(dirname "$0")" && pwd)
# shellcheck disable=SC1091
. "$script_dir/lib.sh"

dist=${1:?usage: fresh-libclang.sh <release-dir>}
[ -d "$dist" ] || die "release dir not found: $dist"
# Docker rejects a relative mount source.
dist=$(CDPATH='' cd -- "$dist" && pwd)
command -v docker >/dev/null 2>&1 || die "docker is required for the fresh libclang check"
root=$(CDPATH='' cd -- "$script_dir/.." && pwd)

docker run --rm \
    -v "$root:/src:ro" \
    -v "$dist:/release:ro" \
    ubuntu:24.04 \
    sh /src/packaging/fresh-inside.sh
