#!/bin/sh
# Dev only. End-to-end self-test in a running Bitwig 6.1.4 (dev/relaunch.sh) through the Grid Bridge:
# adds a Poly Grid to track 1 of the open project, inserts three LFO modules, selects them, runs the
# grid-smart-rename-devtest sequence, then undoes it. Use an empty, unsaved project.
set -eu
LOG="$HOME/Library/Logs/Bitwig/BitwigStudio.log"
q() { printf '%s\n' "$*" | nc -w 4 127.0.0.1 8765; }
field() { python3 -I -c 'import json,sys; print(json.load(sys.stdin)[sys.argv[1]])' "$1"; }
POLY_GRID=a33bba66-8cd4-4f89-aee5-68bf67f70a54
LFO=b89c1bce-203a-46be-8869-a44eb7868860

start=$(wc -l < "$LOG")
q track 0 > /dev/null
q device-insert end "$POLY_GRID" "$(q devices | field selection_token)" > /dev/null; sleep 2
for y in 0 3 6; do q graph-edit "$(q graph-state | field revision)" insert "$LFO" 4 "$y" > /dev/null; sleep 1; done
q action grid_smart_rename_devtest_select_recent > /dev/null; sleep 1
q action grid_smart_rename_devtest_run > /dev/null; sleep 2
tail -n +"$((start + 1))" "$LOG" | grep -E '^\[grid-smart-rename(-devtest)?\]' | sed -E 's/^\[([a-z-]+)\] [0-9T:.-]+Z\t/[\1] /'
echo "history: $(q history)"
