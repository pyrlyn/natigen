# natigen

GitHub: https://github.com/pyrlyn/natigen

Kotlin/Native CLI that parses C/C++ headers with libclang and writes `.def` files for
Kotlin/Native `cinterop`. The specification is `PLAN.md`.

## Decisions

- libclang is loaded at runtime with `dlopen`, not linked: see `docs/parser-choice.md`.
