#!/usr/bin/env python3
"""Build the mapping a Minecraft 1.8 mod needs, without ForgeGradle.

Forge 1.8 runs vanilla classes under their SRG names (func_77624_a), while mods
are written against MCP names (addInformation). ForgeGradle normally bridges the
two; on this host it cannot, because Gradle 2.14/4.10 SIGSEGV inside glibc's
setenv before any task runs.

The bridge is rebuilt by hand from data Forge already ships:

  deobfuscation_data-1.8.lzma    obf  -> srg      (from forge-*-universal.jar)
  mcp_stable-22-*/methods.csv    srg  -> mcp      (the names people actually write)

Three maps come out of it, all under tools/v18/:

  deobf18.srg     obf -> srg   verification: does the symbol exist in 1.8?
  readable18.srg  obf -> mcp   FART --map for the raw client and Forge jar
  reverse18.srg   mcp -> srg   FART --map when shipping (this is "reobf")

Descriptors have to be remapped too: a descriptor carries class names
(La; -> Lnet/minecraft/util/EnumChatFormatting;) and FART matches on the whole
key, so leaving them alone silently produces no matches at all.

1.8 is not a patch bump from 1.8.9: their SRG maps differ. This script reads
1.8's own deobfuscation_data and never reuses a 1.8.9-derived map.
"""
from __future__ import annotations

import csv
import lzma
import re
import sys
import zipfile
from pathlib import Path

T = Path(__file__).resolve().parent
V18 = T / "v18"
MCP = T / "mcp"

# Below these the map is broken, not merely sparse. 1.8 has ~27k SRG entries.
MIN_CLASSES = 1000
MIN_METHODS = 10000
MIN_FIELDS = 5000


def read_csv(name: str) -> dict[str, str]:
    """searge -> readable, from an MCP csv. Tolerates the CRLF/quote soup."""
    path = MCP / name
    if not path.exists():
        raise SystemExit(f"missing MCP csv: {path}")
    out: dict[str, str] = {}
    with path.open(encoding="latin-1", errors="ignore", newline="") as fh:
        for row in csv.DictReader(fh):
            s, n = (row.get("searge") or "").strip(), (row.get("name") or "").strip()
            if s and n and n != s:
                out[s] = n
    if not out:
        raise SystemExit(f"MCP csv parsed to zero names: {path}")
    return out


def load_deobf() -> str:
    """1.8's own obf -> srg text, from the lzma Forge ships.

    The fetch script may already have decompressed it; prefer the lzma so this
    script is the one deriving the map, as the task requires.
    """
    lz = V18 / "deobfuscation_data-1.8.lzma"
    if not lz.exists():
        candidates = sorted(V18.glob("deobfuscation_data*.lzma"))
        if candidates:
            lz = candidates[0]
    if lz.exists():
        raw = lzma.decompress(lz.read_bytes())
        return raw.decode("latin-1")

    srg = V18 / "deobf18.srg"
    if srg.exists():
        return srg.read_text(encoding="latin-1", errors="ignore")

    raw_jar = V18 / "forge18-raw.jar"
    if raw_jar.exists():
        with zipfile.ZipFile(raw_jar) as zf:
            member = next((n for n in zf.namelist()
                           if n.startswith("deobfuscation_data") and n.endswith(".lzma")), None)
            if member:
                return lzma.decompress(zf.read(member)).decode("latin-1")

    raise SystemExit(f"no deobfuscation_data-1.8.lzma or deobf18.srg under {V18}")


def main() -> int:
    V18.mkdir(parents=True, exist_ok=True)
    methods = read_csv("methods.csv")
    fields = read_csv("fields.csv")
    print(f"  mcp csv: {len(methods)} methods, {len(fields)} fields")

    srg_text = load_deobf()
    (V18 / "deobf18.srg").write_text(srg_text if srg_text.endswith("\n") else srg_text + "\n",
                                     encoding="latin-1")

    class_map: dict[str, str] = {}                     # obf class -> srg class
    srg_md: list[tuple[str, str, str, str, str]] = []  # obfOwner, obfName, obfDesc, srgOwner, srgName
    srg_fd: list[tuple[str, str, str, str]] = []       # obfOwner, obfName, srgOwner, srgName

    for line in (l.strip() for l in srg_text.replace("\r\n", "\n").split("\n")):
        if not line:
            continue
        p = line.split()
        if p[0] == "CL:" and len(p) == 3:
            class_map[p[1]] = p[2]
        elif p[0] == "MD:" and len(p) == 5:
            so, sn = p[1].rsplit("/", 1) if "/" in p[1] else ("", p[1])
            do, dn = p[3].rsplit("/", 1) if "/" in p[3] else ("", p[3])
            srg_md.append((so, sn, p[2], do, dn))
        elif p[0] == "FD:" and len(p) == 3:
            so, sn = p[1].rsplit("/", 1) if "/" in p[1] else ("", p[1])
            do, dn = p[2].rsplit("/", 1) if "/" in p[2] else ("", p[2])
            srg_fd.append((so, sn, do, dn))

    print(f"  srg: {len(class_map)} classes, {len(srg_md)} methods, {len(srg_fd)} fields")
    if len(class_map) < MIN_CLASSES or len(srg_md) < MIN_METHODS or len(srg_fd) < MIN_FIELDS:
        raise SystemExit("deobf18.srg is empty or truncated — refusing to write a partial map")

    classre = re.compile(r"L([^;]+);")

    def remap_desc(desc: str) -> str:
        return classre.sub(lambda m: "L" + class_map.get(m.group(1), m.group(1)) + ";", desc)

    readable: list[str] = []   # obf -> mcp   (FART on the raw client / Forge)
    reverse: list[str] = []    # mcp -> srg   (FART on the finished mod)

    for obf, srg in sorted(class_map.items()):
        readable.append(f"CL: {obf} {srg}")

    matched_m = matched_f = 0
    for so, sn, sdesc, do, dn in srg_md:
        srg_owner = class_map.get(so, so)
        mcp_name = methods.get(dn)
        if mcp_name:
            matched_m += 1
            desc = remap_desc(sdesc)
            readable.append(f"MD: {so}/{sn} {sdesc} {srg_owner}/{mcp_name} {desc}")
            reverse.append(f"MD: {srg_owner}/{mcp_name} {desc} {srg_owner}/{dn} {desc}")

    for so, sn, do, dn in srg_fd:
        srg_owner = class_map.get(so, so)
        mcp_name = fields.get(dn)
        if mcp_name:
            matched_f += 1
            readable.append(f"FD: {so}/{sn} {srg_owner}/{mcp_name}")
            reverse.append(f"FD: {srg_owner}/{mcp_name} {srg_owner}/{dn}")

    print(f"  renamed on the way out: {matched_m} methods, {matched_f} fields")

    if matched_m < MIN_METHODS // 2 or matched_f < MIN_FIELDS // 2:
        raise SystemExit("MCP csv matched too few SRG symbols — wrong csv pair for this version")

    def validate(lines: list[str], label: str) -> None:
        if not lines:
            raise SystemExit(f"{label} is empty")
        for line in lines:
            p = line.split()
            if p[0] == "CL:":
                ok = len(p) == 3
            elif p[0] == "MD:":
                ok = len(p) == 5 and "(" in p[2] and ")" in p[2]
            elif p[0] == "FD:":
                ok = len(p) == 3
            else:
                ok = False
            if not ok:
                raise SystemExit(f"{label} has a malformed line: {line!r}")
            if label == "reverse18.srg":
                # Source must be readable MCP, never SRG; and identity lines are noise.
                if p[0] == "MD:":
                    same = p[1] == p[3]
                    leaked = p[1].rsplit("/", 1)[-1].startswith(("func_", "field_"))
                else:
                    same = p[1] == p[2]
                    leaked = p[1].rsplit("/", 1)[-1].startswith("field_")
                if same:
                    raise SystemExit(f"{label} kept an identity line: {line!r}")
                if leaked:
                    raise SystemExit(f"{label} source is already SRG: {line!r}")

    validate(readable, "readable18.srg")
    validate(reverse, "reverse18.srg")

    (V18 / "readable18.srg").write_text("\n".join(readable) + "\n", encoding="latin-1")
    (V18 / "reverse18.srg").write_text("\n".join(reverse) + "\n", encoding="latin-1")

    print(f"  wrote deobf18.srg ({len(srg_text.splitlines())} lines), "
          f"readable18.srg ({len(readable)} lines), reverse18.srg ({len(reverse)} lines)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
