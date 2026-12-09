# shellcheck shell=sh
# Shared by the packaging scripts. Source it; do not execute it.
# Checksums are sha256sum text format: 64 hex digits, two spaces, the file name.

die() {
    printf 'natigen: %s\n' "$1" >&2
    exit "${2:-1}"
}

sha256_file() {
    _file=$1
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$_file" | awk 'NR == 1 { print tolower($1) }'
    elif command -v shasum >/dev/null 2>&1; then
        shasum -a 256 "$_file" | awk 'NR == 1 { print tolower($1) }'
    else
        die "sha256sum or shasum is required to verify downloads"
    fi
}

# Write $4 with every literal occurrence of $1 in $3 replaced by $2.
replace_literal() {
    _from=$1
    _to=$2
    _src=$3
    _dst=$4
    FROM=$_from TO=$_to awk '
        BEGIN { from = ENVIRON["FROM"]; to = ENVIRON["TO"]; flen = length(from) }
        {
            out = ""
            rest = $0
            while (flen > 0) {
                i = index(rest, from)
                if (i == 0) break
                out = out substr(rest, 1, i - 1) to
                rest = substr(rest, i + flen)
            }
            print out rest
        }
    ' "$_src" > "$_dst"
}

# Prints the single matching hash, or returns 1 when the name is missing or repeated.
lookup_sha256() {
    _sums=$1
    _name=$2
    _hash=$(awk -v name="$_name" '
        $1 ~ /^[0-9a-fA-F]{64}$/ && ($2 == name || $2 == ("*" name)) { print tolower($1); n++ }
        END { if (n != 1) exit 1 }
    ' "$_sums") || return 1
    printf '%s\n' "$_hash"
}
