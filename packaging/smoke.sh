#!/bin/sh
# Install a release directory, run smoke checks, then prove upgrade, a bad download, and uninstall.
# A failed download must leave the previously installed binary byte-for-byte.
set -eu

script_dir=$(CDPATH='' cd -- "$(dirname "$0")" && pwd)
# shellcheck disable=SC1091
. "$script_dir/lib.sh"

dist=${1:?usage: smoke.sh <release-dir>}
[ -d "$dist" ] || die "release dir not found: $dist"
version=$(tr -d '[:space:]' < "$dist/VERSION")

prefix=$(mktemp -d "${TMPDIR:-/tmp}/natigen-prefix.XXXXXX")
trap 'rm -rf "$prefix"' EXIT INT TERM
export HOME="$prefix/home"
mkdir -p "$HOME"
export NATIGEN_RELEASE_DIR="$dist"
export NATIGEN_VERSION="$version"
export NATIGEN_INSTALL_DIR="$prefix/bin"
export NATIGEN_STATE_DIR="$prefix/share"
export PATH="$prefix/bin:$PATH"

sh "$script_dir/install.sh" install
bin="$NATIGEN_INSTALL_DIR/natigen"
reported=$("$bin" --version)
[ "$reported" = "natigen $version" ] || die "installed binary reports '$reported'"

NATIGEN_BIN="$bin" sh "$script_dir/smoke-checks.sh"

before="$prefix/before"
cp "$bin" "$before"
sh "$script_dir/install.sh" upgrade
cmp -s "$before" "$bin" || die "upgrade replaced the binary with different bytes for the same archive"
"$bin" --version >/dev/null

bad="$prefix/bad-release"
mkdir -p "$bad"
cp "$dist/VERSION" "$bad/VERSION"
cp "$dist"/*.tar.gz "$bad/"
asset=$(basename "$dist"/*.tar.gz)
hash=$(sha256_file "$bad/$asset")
flipped=$(printf '%s' "$hash" | awk '{ print ($1 ~ /^a/) ? "b" substr($1, 2) : "a" substr($1, 2) }')
printf '%s  %s\n' "$flipped" "$asset" > "$bad/SHA256SUMS"
NATIGEN_RELEASE_DIR="$bad"
_status=0
sh "$script_dir/install.sh" upgrade >"$prefix/bad.out" 2>"$prefix/bad.err" || _status=$?
[ "$_status" -ne 0 ] || die "a checksum mismatch was installed"
cmp -s "$before" "$bin" || die "checksum mismatch replaced the installed binary"
grep -q 'existing install was left untouched' "$prefix/bad.err" || die "checksum failure did not say the existing install was left untouched"
unset NATIGEN_RELEASE_DIR
export NATIGEN_RELEASE_DIR="$dist"

sh "$script_dir/install.sh" uninstall
[ ! -e "$bin" ] || die "uninstall left $bin in place"
sh "$script_dir/install.sh" uninstall
printf 'smoke passed for %s\n' "$version"
