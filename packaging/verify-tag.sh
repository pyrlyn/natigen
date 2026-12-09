#!/bin/sh
# A release build is the commit the tag points at, and that tag's version is the VERSION file.
set -eu

script_dir=$(CDPATH='' cd -- "$(dirname "$0")" && pwd)
# shellcheck disable=SC1091
. "$script_dir/lib.sh"

[ "${GITHUB_REF_TYPE:-}" = "tag" ] || die "this build is not a tag ($GITHUB_REF_TYPE)"
tag=${GITHUB_REF_NAME:?GITHUB_REF_NAME is not set}
version=${tag#v}
printf '%s\n' "$version" | awk 'BEGIN { ok = 0 } /^[0-9]+\.[0-9]+\.[0-9]+$/ { ok = 1 } END { exit(ok ? 0 : 1) }' \
    || die "tag $tag is not vMAJOR.MINOR.PATCH"

root=$(CDPATH='' cd -- "$script_dir/.." && pwd)
file_version=$(tr -d '[:space:]' < "$root/VERSION")
[ "$file_version" = "$version" ] || die "VERSION is $file_version but the tag is $tag"

git fetch --force --depth=1 origin "refs/tags/${tag}:refs/tags/${tag}"
head_commit=$(git rev-parse HEAD)
tagged_commit=$(git rev-parse "refs/tags/${tag}^{}")
[ "$head_commit" = "$tagged_commit" ] || die "HEAD $head_commit is not tag $tag ($tagged_commit)"
[ "$head_commit" = "${GITHUB_SHA:?GITHUB_SHA is not set}" ] || die "HEAD $head_commit is not GITHUB_SHA $GITHUB_SHA"
printf 'building %s at %s\n' "$tag" "$head_commit"
