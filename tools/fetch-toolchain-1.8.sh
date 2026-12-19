#!/bin/bash
# Rebuilds the hand-built Forge 1.8 toolchain (Gradle cannot run on a modern host for this era).
#
# Targets Minecraft 1.8 + Forge 11.14.4.1563 — NOT 1.8.9: their SRG maps differ and a jar built for one throws
# NoSuchMethodError on the other.
#
# Produces, all under tools/v18/:
#   mc-readable18.jar      1.8 client, obf -> MCP names   (compile against this)
#   forge18-universal.jar  Forge universal, obf -> MCP
#   readable18.srg         obf -> MCP   (FART --map for reference)
#   reverse18.srg          MCP -> SRG   (FART --map when shipping: this is "reobf")
#   deobf18.srg            obf -> SRG   (verification: does the symbol exist in 1.8?)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
T="$ROOT/tools"
V18="$T/v18"
mkdir -p "$V18" "$T/mcp"

FORGE_VER="11.14.4.1563"
MC_VER="1.8"

need() { command -v "$1" >/dev/null || { echo "missing $1"; exit 1; }; }
need curl; need unzip; need python3
# Download a file only when it is missing OR is not a valid archive: a rate-limited or truncated response used to
# be saved once and then fail every later run with "error in opening zip file".
fetch_valid() {
  url="$1"; dest="$2"
  if [ -f "$dest" ] && unzip -tq "$dest" >/dev/null 2>&1; then return 0; fi
  # Maven Central rate-limits bursty runners (HTTP 429): try the Apache mirror as well and back off.
  alt="$url"
  case "$url" in
    *repo1.maven.org*) alt=$(echo "$url" | sed 's#repo1.maven.org#repo.maven.apache.org#') ;;
  esac
  for attempt in 1 2 3 4 5; do
    target="$url"; [ $((attempt % 2)) -eq 0 ] && target="$alt"
    curl -fsSL --retry 2 --retry-delay 5 -o "$dest" "$target" || true
    if [ -f "$dest" ] && unzip -tq "$dest" >/dev/null 2>&1; then return 0; fi
    echo "[toolchain] retry $attempt for $target" >&2
    sleep $((attempt * 5))
  done
  echo "[toolchain] ERROR: could not download $url" >&2
  return 1
}

# java is not assumed on the host: JDK 8 is downloaded below and used explicitly.

# ---- 1. JDK 8 (javac, not just a JRE) ---------------------------------------------------------------------
if [ ! -x "$T/jdk8u512-b09/bin/javac" ]; then
  echo "== downloading JDK 8"
  url=$(curl -sL "https://api.adoptium.net/v3/assets/latest/8/hotspot?architecture=x64&image_type=jdk&os=linux&vendor=eclipse" \
        | python3 -c "import json,sys; print(json.load(sys.stdin)[0]['binary']['package']['link'])")
  curl -sL "$url" -o /tmp/jdk8.tar.gz
  tar xzf /tmp/jdk8.tar.gz -C "$T"
  mv "$T"/jdk8u* "$T/jdk8u512-b09" 2>/dev/null || true
fi
[ -x "$T/jdk8u512-b09/bin/javac" ] || { echo "JDK 8 extraction failed: no $T/jdk8u512-b09/bin/javac"; exit 1; }

# ---- 2. Forge universal (carries deobfuscation_data-1.8.lzma) ----------------------------------------------
if [ ! -f "$V18/forge18-raw.jar" ]; then
  echo "== downloading Forge $FORGE_VER"
  curl -sL -o "$V18/forge18-raw.jar" \
    "https://maven.minecraftforge.net/net/minecraftforge/forge/1.8-$FORGE_VER/forge-1.8-$FORGE_VER-universal.jar"
fi

# ---- 3. vanilla 1.8 client (URL read from piston-meta, never hardcoded) ------------------------------------
if [ ! -f "$V18/client18-raw.jar" ]; then
  echo "== downloading Minecraft $MC_VER client"
  url=$(python3 - <<'EOF'
import json, urllib.request
m = json.load(urllib.request.urlopen("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"))
print([v for v in m['versions'] if v['id'] == '1.8'][0]['url'])
EOF
)
  meta=$(curl -sL "$url")
  jar=$(echo "$meta" | python3 -c "import json,sys; print(json.load(sys.stdin)['downloads']['client']['url'])")
  curl -sL -o "$V18/client18-raw.jar" "$jar"
fi

# ---- 3b. vanilla 1.8 server (dedicated classes FML references; used only as an inheritance library) --------
if [ ! -f "$V18/server18-raw.jar" ]; then
  echo "== downloading Minecraft $MC_VER server (inheritance library for the Forge remap)"
  url=$(python3 - <<'EOF'
import json, urllib.request
m = json.load(urllib.request.urlopen("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"))
print([v for v in m['versions'] if v['id'] == '1.8'][0]['url'])
EOF
)
  meta=$(curl -sL "$url")
  jar=$(echo "$meta" | python3 -c "import json,sys; print(json.load(sys.stdin)['downloads']['server']['url'])")
  curl -sL -o "$V18/server18-raw.jar" "$jar"
fi

# ---- 4. MCP names: 1.8 shares the stable-22 name set with 1.8.9 for the members that survive ----------------
if [ ! -f "$T/mcp/methods.csv" ]; then
  echo "== downloading MCP stable-22 names"
  curl -sL -o /tmp/mcp.zip "https://maven.minecraftforge.net/de/oceanlabs/mcp/mcp_stable/22-1.8.9/mcp_stable-22-1.8.9.zip"
  unzip -o -q /tmp/mcp.zip -d "$T/mcp"
fi

# ---- 5. FART (the official remapper) and compile-time libraries -------------------------------------------
fetch_valid "https://maven.minecraftforge.net/net/minecraftforge/ForgeAutoRenamingTool/1.0.6/ForgeAutoRenamingTool-1.0.6-all.jar" "$T/fart.jar"
fetch_valid "https://repo1.maven.org/maven2/com/google/guava/guava/17.0/guava-17.0.jar" "$T/guava.jar"
fetch_valid "https://repo1.maven.org/maven2/org/lwjgl/lwjgl/lwjgl/2.9.1/lwjgl-2.9.1.jar" "$T/lwjgl.jar"
fetch_valid "https://repo1.maven.org/maven2/org/lwjgl/lwjgl/lwjgl_util/2.9.1/lwjgl_util-2.9.1.jar" "$T/lwjgl_util.jar"

# ---- 6. obf -> SRG from the lzma Forge ships --------------------------------------------------------------
if [ ! -f "$V18/deobf18.srg" ]; then
  echo "== extracting deobfuscation_data"
  unzip -o -q "$V18/forge18-raw.jar" 'deobfuscation_data-1.8.lzma' -d "$V18" || \
    unzip -o -q "$V18/forge18-raw.jar" 'deobfuscation_data*.lzma' -d "$V18"
  python3 - "$V18" <<'EOF'
import lzma, sys, pathlib
d = pathlib.Path(sys.argv[1])
src = next(d.glob("deobfuscation_data*.lzma"))
raw = lzma.decompress(src.read_bytes())
(d / "deobf18.srg").write_bytes(raw)
print("deobf18.srg", raw.count(b"\n"), "lines")
EOF
fi

# ---- 7. readable + reverse maps --------------------------------------------------------------------------
# The SRG -> MCP step needs the csv pair and descriptor remapping; tools/build_maps18.py does it and asserts
# that every emitted line is well formed. It is the one piece that must be re-derived for 1.8 rather than 1.8.9.
python3 "$T/build_maps18.py"

# ---- 8. mapped jars --------------------------------------------------------------------------------------
if [ ! -f "$V18/mc-readable18.jar" ]; then
  echo "== remapping client 1.8 to MCP names"
  "$T/jdk8u512-b09/bin/java" -jar "$T/fart.jar" --input "$V18/client18-raw.jar" \
     --output "$V18/mc-readable18.jar" --map "$V18/readable18.srg" --threads 2
fi
if [ ! -f "$V18/forge18-universal.jar" ]; then
  echo "== remapping Forge to MCP names"
  # Forge's universal jar references both client and dedicated-server vanilla classes. FART resolves the
  # hierarchy while renaming, so those raw jars (plus the libraries it links against) must be supplied as
  # inheritance libraries or it dies with an NPE on FMLServerHandler's reference to the dedicated server.
  "$T/jdk8u512-b09/bin/java" -jar "$T/fart.jar" --input "$V18/forge18-raw.jar" \
     --output "$V18/forge18-universal.jar" --map "$V18/readable18.srg" \
     --lib "$V18/client18-raw.jar" --lib "$V18/server18-raw.jar" \
     --lib "$T/lwjgl.jar" --lib "$T/lwjgl_util.jar" --lib "$T/guava.jar" --threads 2
fi

echo "== toolchain ready"
ls -l "$V18"
