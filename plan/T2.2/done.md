# T2.2. Done

`natigen.toml`: one binding per file, per-key precedence command line > config > defaults,
`[def]`/`[jvm]` backend tables, all problems reported at once with `file:line` and a
did-you-mean hint (exit 2). Paths resolve against the config's directory. Uses `ktoml-core`.
Reference: `docs/config.md`. PR: https://github.com/pyrlyn/natigen/pull/5 (commit c3703ed).

Checked: `ConfigReaderTest`, `SettingsTest`, a `--config` precedence test in `GeneratorTest`,
golden fixtures `config_project` and `negative_config`.
