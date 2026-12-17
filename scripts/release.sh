#!/bin/sh
# Runs unit tests, builds the mod, runs the offline check, packages releases/<mod-id>-<version>.zip,
# and verifies the unpacked release ZIP itself passes BML's offline preparation check.
set -eu
. "$(dirname -- "$0")/env.sh"

sh "$ROOT/scripts/test.sh"
sh "$ROOT/scripts/build.sh"
sh "$ROOT/scripts/check.sh"

python3 -I "$ROOT/scripts/make_release.py" "$MOD_DIR" "$OUT" "$BITWIG_JAR" "$ROOT/releases"

VERSION=$(python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))["mod"]["version"])' "$OUT/mod.json")
ZIP="$ROOT/releases/$MOD_ID-$VERSION.zip"

RCHECK="$BUILD/release-check"
rm -rf "$RCHECK"; mkdir -p "$RCHECK/install" "$RCHECK/mods"
cp -R "$BML/loader" "$RCHECK/install/loader"
mkdir -p "$RCHECK/install/maps" && cp -R "$BML/maps/macos-6.1.4-map1" "$RCHECK/install/maps/"
python3 -I -m zipfile -e "$ZIP" "$RCHECK/mods"

for id in $(python3 -I -c '
import json, os, sys
bml, first = sys.argv[1:3]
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
    seen.add(i); todo += needs(os.path.join(bml, "mods", i))
print(" ".join(sorted(seen)))' "$BML" "$RCHECK/mods/$MOD_ID"); do
  cp -R "$BML/mods/$id" "$RCHECK/mods/$id"
done

sh "$RCHECK/install/loader/prepare-mod.sh" "$BITWIG_APP/Contents/Java" "$RCHECK/mods" 2>&1 | tee "$RCHECK/prepare.log" | tail -n 25
grep -q '^PREPARE_OK' "$RCHECK/prepare.log"
