# Roadmap

In this order, after T3:

- `mingwX64` target with a binary that actually runs on Windows (libclang through
  `LoadLibrary`, Windows paths, a Windows CI run); a cross-compiled binary alone does not count.
- Phase 2 of `PLAN.md`: `c-wrapper` backend, C wrappers for C++ classes and templates with
  explicit ownership, a documented ABI and negative tests.
- `kotlin` backend: generate Kotlin/Native bindings directly instead of a `.def`.
