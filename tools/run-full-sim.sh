#!/bin/bash
# Compile the pure core and run the full-match simulation (20 seeds by default). Tees the report to build/.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/core"
rm -rf "$OUT/classes"; mkdir -p "$OUT/classes"
find "$ROOT/src/core/java" -name '*.java' > "$OUT/sources.txt"
JAVAC="javac"; JAVA="java"
if ! command -v javac >/dev/null 2>&1 && [ -x "$ROOT/tools/jdk8u512-b09/bin/javac" ]; then
    JAVAC="$ROOT/tools/jdk8u512-b09/bin/javac"
    JAVA="$ROOT/tools/jdk8u512-b09/bin/java"
fi
"$JAVAC" -encoding UTF-8 -source 1.8 -target 1.8 -Xlint:-options -d "$OUT/classes" @"$OUT/sources.txt"
SEEDS="${1:-20}"
mkdir -p "$ROOT/build"
"$JAVA" -cp "$OUT/classes" com.m3mo2.bwbot.sim.FullMatchSim "$SEEDS" | tee "$ROOT/build/sim-report.txt"
