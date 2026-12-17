# Grid Smart Rename (Patchbay mod)

Design: `docs/TDD.md`. Discovery results: `docs/findings.md`.

## Commands
- `scripts/test.sh`: compile and run the engine's plain-Java tests (no Bitwig needed).
- `scripts/build.sh`: build the installable mod into `out/grid-smart-rename/` (JDK 25, mod kit, Bitwig 6.1.4 jars).
- `scripts/check.sh`: offline check (BML preparation against Bitwig 6.1.4 in a throwaway copy of the BML install), expects `PREPARE_OK`.
- `scripts/release.sh`: run tests, build, offline check, and package `releases/<mod-id>-<version>.zip` (with `src/`, `build.json`, `uses.tsv`, `SHA256SUMS.txt`).
- Paths live in `scripts/env.sh`.

## Rules
- Every Bitwig (obfuscated) class, method and field name lives in `BitwigBinding` (and its holder classes) only, written in 6.1.4 macOS names with a plain-words comment. Never put a Bitwig name in a string.
- `RenameEngine` has no Bitwig imports and is covered by `test/`.
- Hooks fail open: catch everything, log one line via `MOD.log`, fall back to stock behavior.
- Never commit or share Bitwig's jars or the compile jar (`build/` is ignored).

## Testing in Bitwig (no clicking needed)
- `dev/relaunch.sh`: quits Bitwig 6.1.4, installs everything in `out/` into Patchbay, relaunches, waits for the Grid Bridge (127.0.0.1:8765).
- `dev/selftest.sh`: in an empty unsaved project, builds a Poly Grid via the bridge, selects modules and runs the dev-only `dev/devtest` mod's scripted keystrokes; prints `DEVTEST PASS/FAIL` lines.
- Build the devtest mod with `MOD_DIR=dev/devtest scripts/build.sh` (never ship it).
