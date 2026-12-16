#!/bin/sh
# Offline check: BML's own preparation against Bitwig 6.1.4, without starting Bitwig.
# Runs on a throwaway copy of the install's loader (prepare-mod.sh rewrites loader/mod-runtime/).
# Checks out/grid-smart-rename/ plus the frameworks named in build.json and mod.json's requires.
set -eu
. "$(dirname -- "$0")/env.sh"
[ -f "$OUT/mod.json" ] || { echo "run scripts/build.sh first" >&2; exit 1; }
CHECK="$BUILD/check"
rm -rf "$CHECK"; mkdir -p "$CHECK/install" "$CHECK/mods"
cp -R "$BML/loader" "$CHECK/install/loader"
mkdir -p "$CHECK/install/maps" && cp -R "$BML/maps/macos-6.1.4-map1" "$CHECK/install/maps/"
cp -R "$OUT" "$CHECK/mods/$MOD_ID"
for id in $(python3 -I -c '
import json,sys
b=json.load(open(sys.argv[1])); m=json.load(open(sys.argv[2]))
ids={d.split("@")[0] for d in b.get("classpath_mods",[])} | {r["id"] for r in m.get("requires",[])} | {r["consumer"] for r in m.get("registrations",[])}
print(" ".join(sorted(ids)))' "$ROOT/build.json" "$ROOT/mod.json"); do
  cp -R "$BML/mods/$id" "$CHECK/mods/$id"
done
sh "$CHECK/install/loader/prepare-mod.sh" "$BITWIG_APP/Contents/Java" "$CHECK/mods" 2>&1 | tee "$CHECK/prepare.log" | tail -n 25
grep -q '^PREPARE_OK' "$CHECK/prepare.log"
