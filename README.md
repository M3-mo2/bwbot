# BW-Bot

A **BedWars player that behaves like a person**: leaves spawn, farms iron, banks it, buys wool and gear, walls the
bed, fights when it can win and runs when it cannot.

Minecraft **1.8** + **Forge 11.14.4.1563**, client-side. Forge 1.8.9 is *not* the target: `1.8` and `1.8.9` have
different SRG maps, and a jar built for one throws `NoSuchMethodError` on the other.

Status: **M0 — skeleton**. Nothing here is a working bot yet.

| Document | What it fixes |
|---|---|
| [docs/SPEC.md](docs/SPEC.md) | what the bot must *do*: economy numbers, priorities, defence pattern, combat rules, humaniser limits |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | how it is built: pure core + thin Minecraft adapter, module boundaries, tick budget |
| [docs/PLAN.md](docs/PLAN.md) | milestones M0..M7 and the task board |

## Why not an existing mod

Nothing public does this. The 1.8 "bot" mods that exist are either *pathfinders* (Baritone — walks, mines, builds,
knows nothing about a shop or a bed), *combat helpers* (aimbot/killaura — no economy, no defence) or *macro
recorders* (fixed key sequences that break on the first unexpected block). A BedWars player is a **planner** over a
small economy plus movement plus combat; that has to be written.

What we do reuse is the underground half of **PreSight** (`M3-mo2/presight`): the hand-built 1.8 toolchain, the
feature/tick/config skeleton, the OS-level input injection and the HUD. Its ~3.4k lines are the shell; the bot is
new code.

## Build

```bash
tools/fetch-toolchain-1.8.sh      # once: JDK 8, 1.8 client + Forge 11.14.4.1563, MCP names, FART, mapped jars
./build.sh                        # compile against MCP names, reobfuscate to SRG, verify, pack the jar
```

The pure core has no Minecraft dependency and builds on its own:

```bash
./build-core.sh                   # javac the core + run the self-test (no game, no jars)
```
