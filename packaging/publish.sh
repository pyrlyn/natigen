#!/bin/sh
# Publish the GitHub release only after checksums and attestations verify.
# The release is created as a draft and deleted again if a later check fails.
set -eu

script_dir=$(CDPATH='' cd -- "$(dirname "$0")" && pwd)
# shellcheck disable=SC1091
. "$script_dir/lib.sh"

root=$(CDPATH='' cd -- "$script_dir/.." && pwd)
cd "$root"
sh "$script_dir/verify-tag.sh"
out=$(sh "$script_dir/stage-release.sh" dist/parts dist/release)
version=$(tr -d '[:space:]' < VERSION)
tag="v$version"
repo=${NATIGEN_REPO:-${GITHUB_REPOSITORY:-pyrlyn/natigen}}

if [ "${NATIGEN_PUBLISH:-}" != 1 ]; then
    printf 'staged %s (NATIGEN_PUBLISH is not 1, not publishing)\n' "$out"
    exit 0
fi

command -v gh >/dev/null 2>&1 || die "gh is required to publish"
command -v python3 >/dev/null 2>&1 || die "python3 is required to read the release API"
# gh refuses to call the API in Actions unless GH_TOKEN is set, even when GITHUB_TOKEN is present.
if [ -z "${GH_TOKEN:-}" ] && [ -n "${GITHUB_TOKEN:-}" ]; then
    GH_TOKEN=$GITHUB_TOKEN
    export GH_TOKEN
fi

verify_attestation() {
    _asset=$1
    _n=0
    while [ "$_n" -lt 12 ]; do
        if gh attestation verify "$_asset" --repo "$repo"; then
            return 0
        fi
        _n=$((_n + 1))
        sleep 10
    done
    die "attestation did not verify for $_asset; the release was not created"
}

for archive in "$out"/natigen-*.tar.gz; do
    verify_attestation "$archive"
done

if gh release view "$tag" --repo "$repo" --json isDraft --jq .isDraft 2>/dev/null | grep -q true; then
    printf 'removing leftover draft %s\n' "$tag"
    gh release delete "$tag" --repo "$repo" --yes
elif gh release view "$tag" --repo "$repo" >/dev/null 2>&1; then
    die "release $tag already exists; refusing to replace a published release"
fi

created=0
cleanup_draft() {
    if [ "$created" = 1 ]; then
        printf 'removing unpublished release %s\n' "$tag" >&2
        gh release delete "$tag" --repo "$repo" --yes || true
    fi
}
trap cleanup_draft EXIT INT TERM

gh release create "$tag" --repo "$repo" --draft --title "natigen $version" --notes-file "$out/RELEASE_NOTES.md"
created=1

# shellcheck disable=SC2086
gh release upload "$tag" --repo "$repo" "$out"/*

python3 - "$repo" "$tag" "$out/SHA256SUMS" <<'PY'
import json, subprocess, sys, time

repo, tag, sums = sys.argv[1:]
expected = {}
for line in open(sums):
    parts = line.split()
    if len(parts) >= 2 and len(parts[0]) == 64:
        expected[parts[1]] = parts[0].lower()

def load():
    raw = subprocess.check_output([
        "gh", "api", f"repos/{repo}/releases/tags/{tag}",
        "-H", "Accept: application/vnd.github+json",
    ])
    return json.loads(raw)

release = None
for _ in range(12):
    release = load()
    if not release.get("draft"):
        sys.exit("release is not a draft; refusing to continue")
    assets = {asset["name"]: asset.get("digest") or "" for asset in release["assets"]}
    pending = [
        name for name, digest in expected.items()
        if assets.get(name) != f"sha256:{digest}"
    ]
    if not pending and "natigen.rb" in assets and "install.sh" in assets:
        break
    time.sleep(10)
else:
    sys.exit("release asset digests did not match SHA256SUMS: " + ", ".join(pending))
PY

gh release edit "$tag" --repo "$repo" --draft=false
created=0
trap - EXIT
printf 'published %s\n' "$tag"
