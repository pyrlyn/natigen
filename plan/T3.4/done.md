# T3.4. Done

`--doctor`, `--check` naming the first changed line, warnings for unknown platform suffixes, a
hint for missing headers, exit codes one per line in `--help`, and `examples/{zlib,sqlite3,curl}`
configs. `--version` and `--check` already existed and were reused. PR: https://github.com/pyrlyn/natigen/pull/5 (commits 6c1fe03,
e812edf, dd6d3a4).

Checked: `GeneratorTest` (`--check` text, `--doctor` ok and failing, exit 7 cases),
`CommandLineTest` help test, golden `platform_suffix_warning` and `negative_missing_include`.
