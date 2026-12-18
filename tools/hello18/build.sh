#!/bin/bash
# Build tools/hello18 with the hand-made Forge 1.8 toolchain: compile against MCP
# names, reobfuscate MCP -> SRG with FART, then verify every SRG symbol against
# 1.8's own map. No Gradle, no 1.8.9 artefacts.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
T="$ROOT/tools"
V18="$T/v18"
JAVA="$T/jdk8u512-b09/bin"
FART="$T/fart.jar"

MC="$V18/mc-readable18.jar"
FORGE="$V18/forge18-universal.jar"
LWJGL="$T/lwjgl.jar"
LWJGL_UTIL="$T/lwjgl_util.jar"
GUAVA="$T/guava.jar"
REVERSE="$V18/reverse18.srg"
SRG="$V18/deobf18.srg"

CP="$MC:$FORGE:$LWJGL:$LWJGL_UTIL:$GUAVA"
OUT="$ROOT/build18/hello18"
CLASSES="$OUT/classes"
REOBF="$OUT/reobf"
STAGE="$OUT/stage"
WORK="$OUT/work"
JAR="$V18/hello18.jar"
SOURCES="$OUT/sources.txt"

for f in "$MC" "$FORGE" "$REVERSE" "$SRG" "$JAVA/javac" "$FART"; do
    [ -f "$f" ] || { echo "missing input: $f (run tools/fetch-toolchain-1.8.sh)"; exit 1; }
done

rm -rf "$OUT"
mkdir -p "$CLASSES" "$REOBF" "$STAGE" "$WORK"

echo "== 1/3 compile against Minecraft 1.8 / Forge 11.14.4.1563 (MCP names) =="
find "$ROOT/tools/hello18/src/main/java" -name '*.java' > "$SOURCES"
JAVAC_CMD="$JAVA/javac -Xlint:-options -source 1.8 -target 1.8 -cp \"$CP\" -d \"$CLASSES\" @\"$SOURCES\""
echo "   $JAVAC_CMD"
"$JAVA/javac" -Xlint:-options -source 1.8 -target 1.8 -cp "$CP" -d "$CLASSES" @"$SOURCES"
echo "   $(find "$CLASSES" -name '*.class' | wc -l) classes"

echo "== 2/3 reobfuscate MCP -> SRG with FART (1.8 reverse map) =="
# FART resolves the class hierarchy while renaming. Put the MCP-named client jar
# beside our classes so Minecraft's own hierarchy is resolvable, then take only
# our package back out.
cp "$MC" "$WORK/combined.jar"
( cd "$WORK" && "$JAVA/jar" uf combined.jar -C "$CLASSES" . )
FART_CMD="$JAVA/java -Xmx1500M -jar \"$FART\" --input \"$WORK/combined.jar\" --output \"$OUT/reobf-all.jar\" --map \"$REVERSE\" --threads 2"
echo "   $FART_CMD"
if ! "$JAVA/java" -Xmx1500M -jar "$FART" \
        --input "$WORK/combined.jar" --output "$OUT/reobf-all.jar" \
        --map "$REVERSE" --threads 2 > "$OUT/fart.log" 2>&1; then
    echo "FART failed:"; tail -40 "$OUT/fart.log"; exit 1
fi
( cd "$REOBF" && "$JAVA/jar" xf "$OUT/reobf-all.jar" hello18 )
echo "   $(find "$REOBF" -name '*.class' | wc -l) classes reobfuscated"

echo "== 3/3 pack =="
cp -r "$REOBF"/. "$STAGE"/
cp -r "$ROOT/tools/hello18/src/main/resources"/. "$STAGE"/
( cd "$STAGE" && "$JAVA/jar" cf "$JAR" . )
echo "   $JAR ($(stat -c%s "$JAR") bytes)"

echo
echo "== verify every referenced SRG symbol exists in 1.8's deobf18.srg =="
python3 "$T/verify_srg_symbols.py" "$JAR" "$SRG" \
    --expect-mcp thePlayer --expect-mcp getMinecraft

echo "== verify mcmod.info =="
"$JAVA/jar" tf "$JAR" | grep -qx 'mcmod.info' || { echo "  FAIL: jar has no mcmod.info"; exit 1; }
unzip -p "$JAR" mcmod.info > "$OUT/mcmod.info"
grep -qx '  "mcversion": "1.8",' "$OUT/mcmod.info" || { echo "  FAIL: mcversion is not the literal 1.8"; exit 1; }
if grep -q '\${version}' "$OUT/mcmod.info"; then
    echo "  FAIL: mcmod.info still contains \${version}"; exit 1
fi
echo "  PASS: mcmod.info present and \"mcversion\": \"1.8\" is literal"
echo
echo "== hello18.jar ready: $JAR =="
