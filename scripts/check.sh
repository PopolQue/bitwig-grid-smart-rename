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
# Every mod it needs, transitively (classpath_mods, requires, registration consumers): from out/ if built here, else the BML install
for id in $(python3 -I -c '
import json, os, sys
root, bml, first = sys.argv[1:4]
def folder(i): return os.path.join(root, "out", i) if os.path.isdir(os.path.join(root, "out", i)) else os.path.join(bml, "mods", i)
def needs(d):
    m = json.load(open(os.path.join(d, "mod.json")))
    ids = {r["id"] for r in m.get("requires", [])} | {r["consumer"] for r in m.get("registrations", [])}
    b = os.path.join(d, "build.json")
    if os.path.exists(b): ids |= {x.split("@")[0] for x in json.load(open(b)).get("classpath_mods", [])}
    return ids
seen, todo = set(), list(needs(first))
while todo:
    i = todo.pop()
    if i in seen: continue
    seen.add(i); todo += needs(folder(i))
print(" ".join(sorted(seen)))' "$ROOT" "$BML" "$MOD_DIR"); do
  if [ -d "$ROOT/out/$id" ]; then cp -R "$ROOT/out/$id" "$CHECK/mods/$id"; else cp -R "$BML/mods/$id" "$CHECK/mods/$id"; fi
done
sh "$CHECK/install/loader/prepare-mod.sh" "$BITWIG_APP/Contents/Java" "$CHECK/mods" 2>&1 | tee "$CHECK/prepare.log" | tail -n 25
grep -q '^PREPARE_OK' "$CHECK/prepare.log"
