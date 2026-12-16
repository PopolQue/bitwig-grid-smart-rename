# Grid: Smart Rename Self-test (dev only)

Never shipped. Registers two Bitwig actions, run through the Grid Bridge (`action <id>`) or the Commander:

- `grid_smart_rename_devtest_report`: logs the current Grid module selection (names, Name field text).
- `grid_smart_rename_devtest_run`: with two or more Grid modules selected, gives them test names, then types a scripted sequence into the Name field through Bitwig's own setter (`sWu.MRY(String)`, the call the Inspector makes) and logs `DEVTEST PASS`/`DEVTEST FAIL` for each step.

Build: `MOD_DIR=dev/devtest scripts/build.sh`. Lines appear in `~/Library/Logs/Bitwig/BitwigStudio.log` as `[grid-smart-rename-devtest]`.
