# Ideas

- Portable include paths: write an `-I` outside the project relative to a variable or drop it
  when cinterop's own sysroot already has the directory, so a committed `.def` passes `--check`
  on other machines (`docs/audit.md`, finding 18).
- `jvm`: bind system typedefs beyond `<stdint.h>`/`<stddef.h>` (`time_t`, `off_t` with
  `_FILE_OFFSET_BITS`) from what libclang reports for the target instead of a name table.
- Collect global variables in the model so `jvm` can bind them.
- `natigen init`: write a starting `natigen.toml` from the headers and flags given once.
