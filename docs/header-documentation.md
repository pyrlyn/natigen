# Header documentation

Documentation transfer is opt-in. The default (`off`) leaves the generated `.def` and Java
source unchanged. Natigen obtains raw and brief comments associated with declarations by
libclang. It recognizes common multiline Doxygen `@brief`, `@param`, `@return` and
`@deprecated` block commands, but does not promise complete Doxygen markup interpretation.

## Kotlin/Native: comments visible in source and IDE

```sh
natigen include/api.h -o api.def --package=example.raw --documentation=kotlin
```

Run cinterop with `api.def` normally; add generated `api.def.kt` to your application/library's
native Kotlin source set with the matching cinterop dependency. Import the documented
functions from `example.raw.documented`, not the raw package, to see KDoc in source-aware IDEs.
When distributing compiled libraries, include the corresponding source artifact for IDE use.

The official [definition-file configuration](https://kotlinlang.org/docs/native-definition-file.html)
and installed Kotlin/Native 2.5.0 cinterop CLI offer no option for decorating raw imported
C declarations with KDoc. This source facade is **not** a patch to the raw `.klib`: it delegates
calls to the existing imported symbols, does not redefine C types, and does not alter the
`.def` or the native ABI. It is intentionally limited to documented, non-variadic, named
C function prototypes whose arguments/return use unambiguous scalar types. Pointer/string
conversion, typedefs, records, enums, variadics and target-dependent integer types must stay
in the raw API until their exact cinterop metadata mapping is supported. Unsupported documented
functions emit a warning. The source facade is not a full Kotlin backend, nor does it attach
KDoc to raw types, fields or enum entries.

For these unsupported declarations, `--documentation=markdown` writes `api.def.md`,
containing raw header comments for the model's declarations and members. The reference is not
KDoc and does not establish that every declaration is bound by cinterop.

## JVM

```sh
natigen include/api.h --backend=jvm -o Api.java --documentation=javadoc
```

JavaDoc is emitted at actual generated methods (using the mapped Java parameter names),
record classes, field accessors and constants. Header text is escaped; the C deprecation note
is rendered as documentation rather than adding Java annotations or changing runtime behavior.
Unbound declarations and typedefs without a generated element have no JavaDoc declaration.

## Reproducibility and rights

The mode may be saved as `documentation = "kotlin"` in `[def]`, or `"javadoc"` in `[jvm]`.
`--check` compares the explicitly requested sidecar as well as the primary `.def`; even an
empty facade/reference is emitted when its mode is requested to detect drift. Switching modes
or turning documentation off does not delete previously generated files; remove obsolete
sidecars from your build's source inputs. Header comments may have their own licensing terms.
Generate from headers locally only when you have the right to use them; no Apple SDK text
or generated Apple documentation is supplied or published by this feature.
