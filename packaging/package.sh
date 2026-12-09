#!/bin/sh
# Pack one natigen executable into the release archive for a target triple.
# The archive member is the file `natigen` (not natigen.kexe) so installers, Homebrew, and mise agree.
set -eu

script_dir=$(CDPATH='' cd -- "$(dirname "$0")" && pwd)
# shellcheck disable=SC1091
. "$script_dir/lib.sh"

triple=${1:?usage: package.sh <triple> <binary> <out-dir>}
binary=${2:?usage: package.sh <triple> <binary> <out-dir>}
out=${3:?usage: package.sh <triple> <binary> <out-dir>}

[ -f "$binary" ] || die "binary not found: $binary"
case $triple in
    aarch64-apple-darwin | x86_64-unknown-linux-gnu | aarch64-unknown-linux-gnu) ;;
    *) die "unknown triple: $triple" ;;
esac

root=$(CDPATH='' cd -- "$script_dir/.." && pwd)
version=${NATIGEN_VERSION:-$(tr -d '[:space:]' < "$root/VERSION")}
case $version in
    '' | *[!0-9A-Za-z.+-]*) die "refusing to embed version '$version' in an asset name" ;;
esac

asset="natigen-${version}-${triple}.tar.gz"
mkdir -p "$out"
stage=$(mktemp -d "${TMPDIR:-/tmp}/natigen-package.XXXXXX")
cleanup() { rm -rf "$stage"; }
trap cleanup EXIT INT TERM

cp "$binary" "$stage/natigen"
chmod 755 "$stage/natigen"
# Host tar (macOS libarchive) stores provenance xattrs that GNU tar warns about.
command -v python3 >/dev/null 2>&1 || die "python3 is required to pack a release archive"
python3 - "$out/$asset" "$stage/natigen" <<'PY'
import gzip
import io
import os
import sys
import tarfile

destination, source = sys.argv[1:]
payload = io.BytesIO()
info = tarfile.TarInfo("natigen")
info.size = os.path.getsize(source)
info.mode = 0o755
info.mtime = 0
info.type = tarfile.REGTYPE
with tarfile.open(fileobj=payload, mode="w", format=tarfile.GNU_FORMAT) as archive:
    with open(source, "rb") as handle:
        archive.addfile(info, handle)
with gzip.GzipFile(destination, "wb", mtime=0) as compressed:
    compressed.write(payload.getvalue())
PY

hash=$(sha256_file "$out/$asset")
sums="$out/SHA256SUMS"
tmp=$(mktemp "${TMPDIR:-/tmp}/natigen-sums.XXXXXX")
if [ -f "$sums" ]; then
    awk -v name="$asset" '$2 != name && $2 != ("*" name)' "$sums" > "$tmp"
else
    : > "$tmp"
fi
printf '%s  %s\n' "$hash" "$asset" >> "$tmp"
mv "$tmp" "$sums"
printf '%s\n' "$version" > "$out/VERSION"
printf '%s\n' "$out/$asset"
