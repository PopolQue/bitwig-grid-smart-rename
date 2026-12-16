# Grid Smart Rename (Patchbay mod)

Design: `docs/TDD.md`. Discovery results: `docs/findings.md`.

## Commands
- `scripts/test.sh`: compile and run the engine's plain-Java tests (no Bitwig needed).
- `scripts/build.sh`: build the installable mod into `out/grid-smart-rename/` (JDK 25, mod kit, Bitwig 6.1.4 jars).
- `scripts/check.sh`: offline check (BML preparation against Bitwig 6.1.4 in a throwaway copy of the BML install), expects `PREPARE_OK`.
- Paths live in `scripts/env.sh`.

## Rules
- Every Bitwig (obfuscated) class, method and field name lives in `BitwigBinding` (and its holder classes) only, written in 6.1.4 macOS names with a plain-words comment. Never put a Bitwig name in a string.
- `RenameEngine` has no Bitwig imports and is covered by `test/`.
- Hooks fail open: catch everything, log one line via `MOD.log`, fall back to stock behavior.
- Never commit or share Bitwig's jars or the compile jar (`build/` is ignored).
