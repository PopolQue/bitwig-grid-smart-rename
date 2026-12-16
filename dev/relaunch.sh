#!/bin/sh
# Dev only. Quits Bitwig 6.1.4 (BITWIG_APP from scripts/env.sh; unsaved changes there are lost), installs the
# mods built in out/ into the Patchbay install, and starts 6.1.4 through Patchbay with the mods the Patchbay
# window has ticked plus the ones built here. Waits until the Grid Bridge answers on 127.0.0.1:8765.
set -eu
. "$(dirname -- "$0")/../scripts/env.sh"
pids=$(pgrep -f "$BITWIG_APP/Contents/MacOS/BitwigStudio --launch" || true)
if [ -n "$pids" ]; then
  kill -TERM $pids
  for _ in $(seq 1 30); do pgrep -f "$BITWIG_APP/Contents/MacOS/BitwigStudio" >/dev/null || break; sleep 1; done
  pgrep -f "$BITWIG_APP/Contents/MacOS/BitwigStudio" >/dev/null && { echo "Bitwig did not quit" >&2; exit 1; }
fi
SELECTION="$BUILD/enabled-mods.txt"
cp "$BML/state/launch-enabled-mods.txt" "$SELECTION"
for d in "$ROOT"/out/*/; do
  id=$(basename "$d"); rm -rf "$BML/mods/$id"; cp -R "$d" "$BML/mods/$id"; echo "$id" >> "$SELECTION"
done
(BML_MOD_SELECTION_ACTIVE=1 BML_ENABLED_MODS_FILE="$SELECTION" nohup sh "$BML/launch-bitwig.sh" "$BITWIG_APP" > "$BUILD/launch.log" 2>&1 &)
for _ in $(seq 1 90); do
  sleep 2
  if echo ping | nc -w 1 127.0.0.1 8765 2>/dev/null | grep -q '"ok":true'; then tail -n 2 "$BUILD/launch.log"; echo RELAUNCH_OK; exit 0; fi
done
tail -n 20 "$BUILD/launch.log"; echo "bridge did not answer" >&2; exit 1
