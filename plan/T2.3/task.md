---
status: in progress
priority: P1
complexity: 3
readiness: 100%
agent: Claude Code / claude-opus-5-5
---

# T2.3. Detection of libclang, SDK and libraries

Predictable, documented lookup of libclang and the SDK/sysroot per platform with a safe fallback and diagnostics that say why and how to fix; opt-in pkg-config; no unrelated system headers in `headerFilter`. Part of T2.
