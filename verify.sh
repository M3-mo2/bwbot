#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
JAVA="java"
if ! command -v java >/dev/null 2>&1 && [ -x "$ROOT/tools/jdk8u512-b09/bin/java" ]; then
    JAVA="$ROOT/tools/jdk8u512-b09/bin/java"
fi
if [ ! -d "$ROOT/build/core/classes" ]; then
    "$ROOT/build-core.sh"
fi
"$JAVA" -cp "$ROOT/build/core/classes" com.m3mo2.bwbot.sim.ScenarioSelfTest
python3 "$ROOT/tools/verify_behaviour.py" "$ROOT"
