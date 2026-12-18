#!/bin/bash
# Builds and runs the pure core (no Minecraft, no jars, no display). This is the fast loop for decision logic.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT="$ROOT/build/core"
rm -rf "$OUT/classes"; mkdir -p "$OUT/classes"
find "$ROOT/src/core/java" -name '*.java' > "$OUT/sources.txt"
javac --release 8 -Xlint:-options -d "$OUT/classes" @"$OUT/sources.txt"
java -cp "$OUT/classes" com.m3mo2.bwbot.selftest.SelfTest
