#!/bin/sh
# Builds the installable mod folder out/grid-smart-rename/ (building.md, "Build, step by step", for macOS).
set -eu
. "$(dirname -- "$0")/env.sh"
WORK="$BUILD/work"

# 1. Start clean
rm -rf "$WORK" "$OUT"
mkdir -p "$WORK/classes" "$WORK/deps" "$OUT"

# 2. Compile jar (once per Bitwig version)
[ -f "$COMPILE_JAR" ] || "$JAVA" -jar "$KIT/bml-modkit.jar" compile-jar "$BITWIG_JAR" "$COMPILE_JAR"

# 3. Framework jars from build.json's classpath_mods (taken from the BML install's mods/)
CP="$COMPILE_JAR:$LIBS_JAR:$KIT/bml-api.jar"
set --   # the framework jars, one positional argument each (their paths contain spaces)
for dep in $(python3 -I -c 'import json,sys; print(" ".join(json.load(open(sys.argv[1]))["classpath_mods"]))' "$ROOT/build.json"); do
  id=${dep%@*}; want=${dep#*@}
  have=$(python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))["mod"]["version"])' "$BML/mods/$id/mod.json")
  [ "$have" = "$want" ] || { echo "framework $id: build.json wants $want, BML install has $have" >&2; exit 1; }
  CP="$CP:$BML/mods/$id/helper.jar"
  set -- "$@" "$BML/mods/$id/helper.jar"
done

# 4. Compile
find "$ROOT/src" -name '*.java' > "$WORK/sources.txt"
"$JAVAC" --release 21 -proc:none -encoding UTF-8 -implicit:none -sourcepath "$ROOT/src" -cp "$CP" -d "$WORK/classes" @"$WORK/sources.txt"

# 5. Finish: check hooks against Bitwig's jar, write hooks.json, rewrite the classes
"$JAVA" -jar "$KIT/bml-modkit.jar" finish "$WORK/classes" "$WORK/hooks.json" "$BITWIG_JAR" "$LIBS_JAR" "$@"

# 6. helper.jar (non-Java files in src/ go in too)
(cd "$ROOT/src" && find . -type f ! -name '*.java' -exec sh -c 'mkdir -p "$0/$(dirname "$1")" && cp "$1" "$0/$1"' "$WORK/classes" {} \;)
"$JAR" --create --file "$OUT/helper.jar" -C "$WORK/classes" .

# 7. Finished mod.json
python3 -I "$ROOT/scripts/finish_manifest.py" "$ROOT/mod.json" "$WORK/hooks.json" "$OUT/mod.json"
cp "$WORK/hooks.json" "$BUILD/hooks.json"

# 8. README, its images, package files
cp "$ROOT/README.md" "$OUT/"
[ -d "$ROOT/images" ] && cp -R "$ROOT/images" "$OUT/"
[ -d "$ROOT/package" ] && cp -R "$ROOT/package/." "$OUT/"

echo "BUILD_OK $OUT"
