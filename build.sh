#!/bin/bash
# Builds the mod for Minecraft 1.8 + Forge 11.14.4.1563 without Gradle.
#
#   1. compile  : MCP names, against tools/v18/mc-readable18.jar + tools/v18/forge18-universal.jar (JDK 8)
#   2. reobf    : MCP -> SRG with FART, using tools/v18/reverse18.srg (this is what ForgeGradle's "reobf" does)
#   3. verify   : every func_/field_ in the jar exists in 1.8's own map, and no MCP name survived
#   4. pack     : classes + mcmod.info with LITERAL values (there is no Gradle to expand placeholders)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
T="$ROOT/tools"
V="$T/v18"
JAVA="$T/jdk8u512-b09/bin"; [ -x "$JAVA/javac" ] || JAVA="$(dirname "$(command -v javac)")"
FART="$T/fart.jar"
CP="$V/mc-readable18.jar:$V/forge18-universal.jar:$T/lwjgl.jar:$T/lwjgl_util.jar:$T/guava.jar"

OUT="$ROOT/build"; rm -rf "$OUT"; mkdir -p "$OUT/mcp" "$OUT/classes" "$OUT/reobf" "$OUT/stage"
VERSION="0.4.2"
JAR="$OUT/bwbot-$VERSION.jar"

echo "== 1/4 compile (MCP names)"
find "$ROOT/src/main/java" "$ROOT/src/core/java" -name '*.java' > "$OUT/sources.txt"
"$JAVA/javac" -encoding UTF-8 -Xlint:-options -source 1.8 -target 1.8 -cp "$CP" -d "$OUT/mcp" @"$OUT/sources.txt"

echo "== 2/4 reobfuscate (MCP -> SRG)"
# FART resolves the class hierarchy, so it must see our classes inside the Minecraft jar: merge, remap, extract.
cp "$V/mc-readable18.jar" "$OUT/combined.jar"
( cd "$OUT/mcp" && "$JAVA/jar" uf "$OUT/combined.jar" . )
if ! "$JAVA/java" -jar "$FART" --input "$OUT/combined.jar" --output "$OUT/reobf-all.jar" \
        --map "$V/reverse18.srg" --threads 2 > "$OUT/fart.log" 2>&1; then
  echo "FART failed:"; tail -40 "$OUT/fart.log"; exit 1
fi
( cd "$OUT/reobf" && "$JAVA/jar" xf "$OUT/reobf-all.jar" com/m3mo2 )
cp -r "$OUT/reobf/." "$OUT/classes/"

echo "== 3/4 verify SRG symbols"
python3 "$T/verify_srg_symbols.py" "$OUT/classes" "$V/deobf18.srg" || {
  echo "the jar would throw NoSuchMethodError at runtime - not packing it"; exit 1; }

echo "== 4/4 pack"
cp -r "$OUT/classes/." "$OUT/stage/"
cat > "$OUT/stage/mcmod.info" <<EOF
[{
  "modid": "bwbot",
  "name": "BW-Bot",
  "description": "A BedWars player that behaves like a person.",
  "version": "$VERSION",
  "mcversion": "1.8",
  "authorList": ["M3-mo2"],
  "credits": "Built with the hand-made 1.8 toolchain (no ForgeGradle).",
  "logoFile": ""
}]
EOF
( cd "$OUT/stage" && "$JAVA/jar" cf "$JAR" . )
echo "== built $JAR"
unzip -l "$JAR" | tail -3
