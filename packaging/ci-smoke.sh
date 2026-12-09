#!/bin/sh
# Package one target and run the installer tests plus a real smoke of that archive.
# linuxArm64 is packaged only on the arm64 runner: the cross-compile job must not call this with that binary.
set -eu

script_dir=$(CDPATH='' cd -- "$(dirname "$0")" && pwd)
triple=${1:?usage: ci-smoke.sh <triple> <binary>}
binary=${2:?usage: ci-smoke.sh <triple> <binary>}
root=$(CDPATH='' cd -- "$script_dir/.." && pwd)
dist="$root/dist"
rm -rf "$dist"

version=$(tr -d '[:space:]' < "$root/VERSION")
NATIGEN_VERSION="$version" sh "$script_dir/package.sh" "$triple" "$binary" "$dist"
sh "$script_dir/install_test.sh"
sh "$script_dir/publish_test.sh"
sh "$script_dir/smoke.sh" "$dist"

case $triple in
    x86_64-unknown-linux-gnu | aarch64-unknown-linux-gnu)
        sh "$script_dir/fresh-libclang.sh" "$dist"
        ;;
esac
printf 'ci smoke passed for %s\n' "$triple"
