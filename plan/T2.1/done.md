# T2.1. Done

Audited the libclang parser, `ApiModel` and the `def`/`jvm` backends; 19 findings in
`docs/audit.md`, 15 fixed with tests (C helper realloc and token join, `CAbi` for
`arm64_32`/Apple ARM/32-bit ARM/MSVC, Java macro escapes and comment text, narrow unsigned enum
literals, JDK 23 minimum in the docs). PR: https://github.com/pyrlyn/natigen/pull/5 (commits ccafcec, f82374d).

Checked: `gradle build macosArm64Test` locally; every golden `expected.java` compiles with
`javac --release 23`; all pre-existing golden outputs unchanged except `jvm_enums/expected.java`.
