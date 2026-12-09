# Audit: parser, ApiModel and backends (T3)

Audit of the libclang parser, the `ApiModel` and the `def` and `jvm` backends at commit
`7c17011`. Each finding names where it was, what it caused and what happened to it. Fixed
findings have a test that failed before the fix.

## Findings

| # | Area | Finding | Effect | Status |
| --- | --- | --- | --- | --- |
| 1 | libclang lookup | No Fedora (`/usr/lib64/llvmN`), Arch or versioned `libclang-N.so` names; no Homebrew `llvm@N`; Xcode path hard-coded; versions sorted as strings (`llvm-9` before `llvm-18`) | libclang not found, or an old one picked | Fixed: per-host candidate lists, numeric version order |
| 2 | libclang lookup | A candidate that existed but failed to load ended the search | One broken install hid a working one | Fixed: automatic candidates are skipped with a reason; explicit ones stay errors |
| 3 | Sysroot | Every Apple target got the macOS SDK; `SDKROOT` was ignored | iOS/tvOS/watchOS headers parsed against macOS | Fixed: SDK chosen from the triple, `SDKROOT` honoured |
| 4 | Sysroot | `xcrun --sdk macosx` may return another Xcode's SDK than `xcode-select` | Headers taken from the active SDK looked like project headers; more than 100 system headers went into `headerFilter` for `zlib.h` | Fixed: plain `xcrun --show-sdk-path` for macOS |
| 5 | `headerFilter` | Headers next to an input in a shared prefix (`/opt/homebrew/include`) or in an unsearched `usr/include` counted as the project | Unrelated libraries and libc in `headerFilter` | Fixed: shared prefixes and any `usr/include` hold no project |
| 6 | C helpers | `realloc` result not checked; macro tokens joined in O(n²) | Crash on out-of-memory; slow on long macros | Fixed: abort with a message; linear join |
| 7 | Parser | An input path with `"` or a newline broke the umbrella `#include` | Wrong file parsed or a confusing clang error | Fixed: rejected with a message |
| 8 | Diagnostics | A missing header gave only clang's "file not found" | No hint how to fix it | Fixed: a note names `-I`, `--pkg-config` and `--sysroot` |
| 9 | `CAbi` | `arm64_32` treated as LP64; plain `char` unsigned on Apple ARM; `long double` wrong on 32-bit ARM and MSVC | Wrong Java layouts on those targets | Fixed |
| 10 | Macro literals | C escapes copied into Java; `*/` in macro text ended the Javadoc | Generated Java did not compile | Fixed: escapes decoded and re-encoded; comment text escaped |
| 11 | `jvm` enums | Unsigned `char`/`short` enum values above the signed range printed without a cast (`byte X = 200`) | Generated Java did not compile | Fixed: narrowing cast |
| 12 | `jvm` docs | Generated code calls `SymbolLookup.findOrThrow` (JDK 23), docs said JDK 22+ | Fails on JDK 22 | Fixed: docs say JDK 23+ |
| 13 | `def` | Unknown platform in `platform-*-opt` (`macos:`) accepted silently | cinterop ignores those flags | Fixed: warning with a suggestion |
| 14 | Backends | Output file name split only on `/` | Wrong default package for Windows paths | Fixed: `/` and `\` |
| 15 | CLI | `--help` printed the exit codes on one line with raw `\u0085` characters | Unreadable help | Fixed |
| 16 | `jvm` | System typedefs other than the `<stdint.h>`/`<stddef.h>` ones are not bound; `off_t` taken as pointer-sized | Functions using `time_t`/`FILE` are skipped; wrong size with `_FILE_OFFSET_BITS=64` on 32-bit | Documented limitation |
| 17 | Model | Global variables are not collected | `jvm` cannot bind them (`def` is unaffected: cinterop reads the headers) | Documented limitation |
| 18 | `def` | An `-I` outside the project is written as an absolute path | A `.def` with such a path is tied to one machine | Documented; see `ideas.md` |
| 19 | Backends | `def` takes the package stem before the first `.`, `jvm` before the last | Inconsistent, but changing it changes existing output | Kept for compatibility |

## Unchanged on purpose

- The output of every fixture that existed before T3 is byte-identical after it; the only
  changed golden file is `jvm_enums/expected.java` (finding 11).
- No option was renamed or removed. `HEADERS` and `-o` became optional on the command line
  because `natigen.toml` can supply them; without a config, leaving them out is still a usage
  error (exit 2).
