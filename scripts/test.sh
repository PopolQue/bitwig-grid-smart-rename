#!/bin/sh
# Compiles the Bitwig-free sources (RenameEngine, RenameSession) with the tests and runs them.
set -eu
. "$(dirname -- "$0")/env.sh"
OUTDIR="$BUILD/test-classes"
rm -rf "$OUTDIR"; mkdir -p "$OUTDIR"
"$JAVAC" --release 21 -encoding UTF-8 -Xlint:all -d "$OUTDIR" \
  "$ROOT/src/patchbaymods/gridsmartrename/RenameEngine.java" \
  "$ROOT/src/patchbaymods/gridsmartrename/RenameSession.java" \
  $(find "$ROOT/test" -name '*.java')
"$JAVA" -ea -cp "$OUTDIR" patchbaymods.gridsmartrename.TestRunner
