#!/bin/sh
# Upload a draft, require GitHub's asset digests to match SHA256SUMS, then publish it.
# GET /releases/tags/{tag} hides drafts, so a digest check against that URL 404s and would delete the release.
set -eu

out=${1:?usage: publish-draft.sh <out-dir> <tag> <repo>}
tag=${2:?usage: publish-draft.sh <out-dir> <tag> <repo>}
repo=${3:?usage: publish-draft.sh <out-dir> <tag> <repo>}
version=${tag#v}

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
import json, os, subprocess, sys, time

repo, tag, sums = sys.argv[1:]
expected = {}
for line in open(sums):
    parts = line.split()
    if len(parts) >= 2 and len(parts[0]) == 64:
        expected[parts[1]] = parts[0].lower()

retries = int(os.environ.get("NATIGEN_DIGEST_RETRIES", "12"))
pause = float(os.environ.get("NATIGEN_DIGEST_SLEEP", "10"))

def load():
    proc = subprocess.run(
        ["gh", "release", "view", tag, "--repo", repo, "--json", "isDraft,assets"],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )
    if proc.returncode != 0:
        raise subprocess.CalledProcessError(proc.returncode, proc.args, proc.stdout, proc.stderr)
    return json.loads(proc.stdout)

reason = "release digest check did not run"
for _ in range(retries):
    try:
        release = load()
    except subprocess.CalledProcessError as exc:
        detail = (exc.stderr or exc.output or "").strip()
        reason = "could not read the draft release: " + detail
        time.sleep(pause)
        continue
    if not release.get("isDraft"):
        sys.exit("release is not a draft; refusing to continue")
    assets = {asset["name"]: asset.get("digest") or "" for asset in release.get("assets") or []}
    pending = [
        name for name, digest in expected.items()
        if assets.get(name) != f"sha256:{digest}"
    ]
    if not pending and "natigen.rb" in assets and "install.sh" in assets:
        break
    reason = "release asset digests did not match SHA256SUMS: " + ", ".join(pending)
    time.sleep(pause)
else:
    sys.exit(reason)
PY

gh release edit "$tag" --repo "$repo" --draft=false
created=0
trap - EXIT
printf 'published %s\n' "$tag"
