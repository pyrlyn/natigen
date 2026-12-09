# T2.3. Done

Predictable detection: libclang candidates per host (Homebrew `llvm@N`, Fedora/Arch, versioned
names, Windows LLVM/MSYS2) in numeric version order with skip-and-continue for detected ones;
sysroot by target (Apple SDK per triple, `SDKROOT`, active `xcrun` SDK for macOS, Kotlin/Native
sysroot for non-host Linux); opt-in pkg-config written as host flags; `headerFilter` never takes
shared prefixes or any `usr/include`. Failures exit 7 with a fix. PR: https://github.com/pyrlyn/natigen/pull/5 (commits a5f11bc,
98fcf9f, ac03a27).

Checked: `LibclangLocatorTest`, `SysrootResolverTest`, `PkgConfigTest` and `IncludeLayoutTest`
with fake macOS/Linux/Windows layouts; e2e `headerFilter` for zlib, sqlite3 and curl on macOS.
