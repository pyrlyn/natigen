#!/bin/sh
# Run the packaged binary against fixture goldens and the three real libraries.
# System-library .def files are not committed goldens: zlib, sqlite, and curl headers differ by OS.
# Those runs must regenerate byte-for-byte (`--check`) and must contain the keys cinterop needs.
# Fixture expected.def files are the golden comparison.
set -eu

script_dir=$(CDPATH='' cd -- "$(dirname "$0")" && pwd)
# shellcheck disable=SC1091
. "$script_dir/lib.sh"

bin=${NATIGEN_BIN:?NATIGEN_BIN is required}
root=$(CDPATH='' cd -- "$script_dir/.." && pwd)
fixtures=${NATIGEN_FIXTURES:-$root/fixtures}
[ -x "$bin" ] || die "not executable: $bin"
[ -d "$fixtures" ] || die "fixtures not found: $fixtures"

work=$(mktemp -d "${TMPDIR:-/tmp}/natigen-smoke.XXXXXX")
trap 'rm -rf "$work"' EXIT INT TERM

golden_fixtures() {
    for case_dir in "$fixtures"/*; do
        [ -d "$case_dir" ] || continue
        [ -f "$case_dir/expected.def" ] || continue
        [ -f "$case_dir/args" ] || continue
        name=$(basename "$case_dir")
        out="$work/$name.def"
        set --
        while IFS= read -r line || [ -n "$line" ]; do
            [ -n "$line" ] || continue
            if [ "${line#-}" = "$line" ] && [ -e "$case_dir/$line" ]; then
                set -- "$@" "$case_dir/$line"
            else
                set -- "$@" "$line"
            fi
        done < "$case_dir/args"
        "$bin" "$@" -o "$out"
        # '$CASE' is the literal token in the golden files, not a shell expansion.
        # shellcheck disable=SC2016
        replace_literal "$case_dir" '$CASE' "$out" "$work/$name.normalized"
        diff -u "$case_dir/expected.def" "$work/$name.normalized"
        # shellcheck disable=SC2016
        replace_literal '$CASE' "$case_dir" "$case_dir/expected.def" "$work/$name.expected"
        "$bin" "$@" -o "$work/$name.expected" --check
        printf 'golden %s\n' "$name"
    done
}

include_roots() {
    if [ "$(uname -s)" = Darwin ]; then
        sdk=$(xcrun --show-sdk-path)
        printf '%s\n' "$sdk/usr/include"
        printf '%s\n' /usr/include
    else
        # Multiarch directories first so `#include <curl/curl.h>` stays `curl/curl.h`
        # instead of `aarch64-linux-gnu/curl/curl.h` when /usr/include is also a root.
        printf '%s\n' /usr/include/x86_64-linux-gnu
        printf '%s\n' /usr/include/aarch64-linux-gnu
        printf '%s\n' /usr/include
    fi
}

find_header() {
    _rel=$1
    _found=
    while IFS= read -r root; do
        if [ -f "$root/$_rel" ]; then
            _found="$root/$_rel"
            break
        fi
    done <<EOF
$(include_roots)
EOF
    [ -n "$_found" ] || return 1
    printf '%s\n' "$_found"
}

check_library() {
    _header_rel=$1
    _package=$2
    _link=$3
    _headers_line=$4
    header=$(find_header "$_header_rel") || die "header not found: $_header_rel (install the library's development package)"
    out="$work/$_package.def"
    set -- "$header" --package="$_package" --linker-opt="$_link"
    while IFS= read -r root; do
        [ -d "$root" ] || continue
        set -- "$@" -I "$root"
    done <<EOF
$(include_roots)
EOF
    "$bin" "$@" -o "$out"
    grep -F -x "headers = $_headers_line" "$out" >/dev/null || die "$_package def is missing headers = $_headers_line (got $(grep '^headers = ' "$out"))"
    grep -F -x "package = $_package" "$out" >/dev/null || die "$_package def is missing package = $_package"
    grep -F -x "linkerOpts = $_link" "$out" >/dev/null || die "$_package def is missing linkerOpts = $_link"
    "$bin" "$@" -o "$out" --check
    tampered="$work/$_package.tampered.def"
    cp "$out" "$tampered"
    printf '\n# stale\n' >> "$tampered"
    _status=0
    "$bin" "$@" -o "$tampered" --check >/dev/null 2>&1 || _status=$?
    [ "$_status" -eq 1 ] || die "tampered $_package def: --check exited $_status, expected 1"
    printf 'library %s\n' "$_package"
}

parse_error_exits_4() {
    _status=0
    "$bin" "$fixtures/parse_error/broken.h" -o "$work/broken.def" >/dev/null 2>&1 || _status=$?
    [ "$_status" -eq 4 ] || die "parse_error fixture exited $_status, expected 4"
    printf 'parse_error\n'
}

golden_fixtures
check_library zlib.h zlib -lz zlib.h
check_library sqlite3.h sqlite3 -lsqlite3 sqlite3.h
check_library curl/curl.h curl -lcurl curl/curl.h
parse_error_exits_4
printf 'smoke checks passed\n'
