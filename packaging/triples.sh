# shellcheck shell=sh
# Release triples. Source it; do not execute it.
# mise's GitHub backend matches these rust target triples without extra configuration.

natigen_release_triples() {
    printf '%s\n' \
        aarch64-apple-darwin \
        x86_64-unknown-linux-gnu \
        aarch64-unknown-linux-gnu
}

# $1 os (darwin|linux), $2 arch (arm64|x64). Returns 1 when that pair is not shipped.
natigen_triple_for() {
    case "$1:$2" in
        darwin:arm64) printf '%s\n' aarch64-apple-darwin ;;
        linux:x64) printf '%s\n' x86_64-unknown-linux-gnu ;;
        linux:arm64) printf '%s\n' aarch64-unknown-linux-gnu ;;
        *) return 1 ;;
    esac
}
