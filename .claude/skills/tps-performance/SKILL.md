---
name: tps-performance
description: TPS, RAM and chunk-loading best practices for the user's NeoForge 1.21.1 mods (CIO, TexelUtopia, SpiosFixes and friends), built from real profiles and fixes. Rules for world access (never load a chunk by accident), per-tick budgets, queues that survive unloaded chunks, O(N) scans over all lanes/devices, client re-mesh cost, block entity memory, and how to profile (spark, decoding tools). Load before writing or reviewing any code that ticks, touches many blocks, walks a graph, scans all objects of a world, rebuilds meshes, or when TPS/FPS/RAM is the complaint. Add a lesson every time a performance bug is found or fixed.
---

# TPS & Performance

Lessons from real profiles and fixes. Each rule says where it came from. Before adding code that runs often or touches many blocks, check it against the checklist. When you learn something new, add it here, with its source.

## The checklist (run it on every change that ticks or touches the world)

0. **User rule (2026-12-13): nothing we build may ever load a chunk by accident.** It has happened twice: poles 0.1.476 (34 %), then signals TU 0.1.105 (21 %, spark BjL9U3JbxS). Rule 1 below is mandatory, not advice.
1. **Does it read the world at a position that may be unloaded?** `level.getBlockState`, `getBlockEntity`, `getChunkAt`, `setBlock` on a `ServerLevel` all **load the chunk synchronously** when it isn't loaded. Guard with `level.isLoaded(pos)` (or `level.hasChunk(cx, cz)`) **before** the read, not after it. (`if (!level.isLoaded(p)) ...` placed after a `getBlockState(p)` has already loaded the chunk.)
2. **Does it run every tick?** Then it needs a cheap early exit (an epoch/revision counter, a dirty flag, `gameTime % N`). Things waiting on unloaded chunks: check about twice a second, not every tick.
3. **How many blocks can one action touch?** Give it a budget per tick. Queue the rest (and save the queue if the work must survive a restart).
4. **Does it scan every object in the world** (every lane, device, junction)? Inside a loop that makes it O(N²). Build the list once per action, or use a spatial index (chunk -> objects).
5. **Does a "world-wide refresh" happen on a local change?** Scope it to the area the change can reach (TexelUtopia `SidewalkBeds` is the model: `plan()` gives the rectangles, only those columns are redone).
6. **Client: does an update re-mesh more than what changed?** Separate "paint only" updates from shape changes. But remember derived state that depends on **neighbours** (railings, wings, joins): it must be redone for the neighbours of whatever changed, even if they are not in the payload.
7. **Allocations per tick**: no new `HashMap`/`ArrayList` per entity per tick in hot paths; reuse, or cache on an epoch. CEE at microTicks 32 allocated 21-65 MB/tick, which is pure GC pressure.
8. **Block entities**: each one costs an object, its maps, NBT on save and an update packet on change. Keep per-BE maps small. Don't send an update packet per field change in a loop; batch them.

## World access rules

- **Never load a chunk by accident.** CEE ticks devices in unloaded chunks. A CIO pole device that read the world there cost 34 % of the server thread, all in synchronous chunk loads (0.1.476, memory `tps-investigation-2026-11`). Rule: every CEE device checks `level.isLoaded(pos)` first.
- **A CEE device's cached block entity outlives its chunk.** `isRemoved()` stays false after the chunk unloads, so `if (be.isRemoved()) refetch` does not protect you. Signals' `applyOutput` read `worldPosition.above()` through a stale BE every tick: 21 % of the server thread, all `ServerChunkCache.getChunk -> managedBlock -> ReadFromDisk`. Fix (CIO 0.1.486 / TU 0.1.106): the device's `blockEntity()` returns null when `!level.isLoaded(pos)`, the BE method also returns early, and the device keeps its last load meanwhile. Applied to signals, streetlight, Letterino and both transformers.
- **Finding accidental loads in a profile:** look for `MainThreadExecutor.managedBlock` under `ServerChunkCache.getChunk`, then the first non-vanilla frame above it (`tools/syncload.py`, beside the other decoding tools). Read the WHOLE caller chain: the 9.3 % "LSO undercover -> `BeachpartyUtil.isUnderParasol`" load in BjL9U3JbxS started in CIO `RoomClimates.refreshReadings` (rooms in unloaded chunks asking LSO for the outside temperature; fixed 0.1.487 by freezing unloaded rooms). A real third-party one: CEE `ElectricPumpDevice` -> Create pump 2.7 %, guarded in SpiosFixes 0.1.3 (`ElectricPumpDeviceMixin`; Create is not on SpiosFixes' compile classpath, so cast the pump to `BlockEntity` via `Object`).
- **A block entity's `loadAdditional` runs on every chunk load and every client sync.** Bumping a global "something changed" epoch there made every pole refresh again in a loop (0.1.476). Bump epochs only on live, server-side changes.
- **Restoring or removing many blocks** (TexelUtopia `BedReleases`, 0.1.84):
  - In a loaded chunk, within the tick budget (4096 cells): do it now.
  - Otherwise put it in a **saved** queue keyed chunk -> pos -> owner (`PendingReleases`). Drain it every 10 ticks for chunks that are loaded.
  - Anything that claims the cell again cancels its waiting release, so "remove then rebuild in the same place" stays correct.
- **Work that must skip unloaded cells must also keep its records of them.** If a rebuild skips an unloaded cell, keep that cell in the saved list. Otherwise the claim is orphaned and never released. (TexelUtopia `placeStructure` / `GoreBeds` before 0.1.84: the world-wide gore refresh loaded every gore's chunk to clear it, then skipped the unloaded ones when re-laying, so the gores were lost.)
- **A player tool that changes an unbounded number of blocks runs as a tick-budgeted job, never in one click.** TexelUtopia `ClearingJobs` (0.1.87, the to-the-sky clear and the benched trench):
  - A queue per level, working one column at a time, with at most 1024 block changes and 16k looks per tick.
  - It skips columns whose chunk isn't loaded (`hasChunk`) and reads the height through the WORLD_SURFACE heightmap, never by scanning up to the build limit.
  - Neighbour updates go out once per tick's batch, and drops are merged and handed over at the end.
  - One job per player, and the job carries the player's UUID, not a reference to the player.
  - The synchronous path is kept only for small, capped work (the Parallel Lane Tool's auto-clear, at most 16 high).
- **`setBlock` flag 3** sends neighbour updates and a client packet per block. For bulk interior work, consider flag 2 and then update only the edges (as `/fill` does). Expect water from outside to flow back in.

## Scans and caches

- **Cache a graph walk between ticks** and rewalk it on a staggered beat (every 10 ticks, offset by position hash) or on a real change. CIO's DEB `searchNodeNetwork` went from every tick to cached (0.1.479).
- **Epoch caches**: one static counter per level (`PoleChanges`). Bump it on layout edits; readers compare their stored epoch. Cheap and safe across many readers.
- **User rule (2026-12-09): a change refreshes only the lanes it touches, node-to-node segment by segment, never a
  whole network or the world.** TexelUtopia 0.1.86 enforces it with a spatial index:
  - `geom/LaneGrid` uses 16-block cells, each listing the lane ids over its bounds plus `LaneData.GRID_PAD`, and returns ids sorted.
  - The server uses `LaneData.lanesNear`, `lanesAtEnds` and `lanesAtPorts`; the client uses `ClientLanes.lanesNear`. `LaneLookup` covers both.
  - Neighbours, `remark`, `placeStructure`, `check`, `buildCrossing`, `setStreet`, the junction relayout, gores, sidewalk plans, map colours and road surface lookups all go through it.
  - On the client, refreshing lane ends, junctions and gores takes the payload's changed areas. Map colours are cached per chunk and cleared per area.
- **Gores** lie between two lane ends a lane width apart. When a lane changes, only gores owned by that lane or the lanes at its ends can change, and their partners are among the lanes at those lanes' ends. `LaneGridTest` proves this matches the whole-world `Gores.find`. That find was O(ends²) over the whole world and ran on every lane edit, on server and client.
- **Per-block hot paths must never walk every object.** Map colour per block, wheel and footstep surface per entity step: before 0.1.86 each copied every lane, for every block.
- **A cleanup tool beats a global reload.** The Refresh Tool re-applies one segment (sneak: across the road) and forces a client re-mesh via `LanesPayload.fresh`. Glitches get fixed locally, never by refreshing everything.

## Client / rendering

- A payload re-meshes only the lanes it carries. A paint-only lane keeps its mesh. Neighbour-derived parts must be redone for the neighbours of every lane that came, went or changed shape. In ClientLanes 0.1.84 this was the parallel-bridge "railings left in the middle" bug.
- Draw each piece in the section that holds its middle (Sodium section bounds).

## Profiling

- **spark**: `/spark profiler start --thread *` for a few minutes during the problem, or `--only-ticks-over 100` to see only the slow ticks.
  - Singleplayer pause-menu time shows up as long ticks.
  - The CEE worker thread is separate; the server thread shows it as `endTick` waiting.
- **Decoding tools** live in an old scratchpad: `tools/pb.py`, `load.py`, `tree.py`, `bypkg.py`, `sub.py`, `callers.py`. Raw data is at `spark-usercontent.lucko.me/<code>`. In field 7 windows, 4 = TPS, 5 = median MSPT and 6 = max MSPT.
- **Check the environment first when the whole PC is at 99 % CPU.**
  - Distant Horizons `chunkGeneratorMode = FEATURES` dropped Roofino to 2 TPS; PRE_GENERATED ONLY brought it back to 16-17.
  - Also check C2ME and idle Gradle daemons.
  - The laptop (i7-7700HQ, 4c/8t) throttles to about 75 % of its base clock.
- Settings that affect it:
  - CEE `microTicks`: Roofino 4, Testing 32.
  - SpiosFixes CEE throttle: ADAPTIVE.
  - Heap: 12G G1, with one ~4.6 s full GC per session.

## How to add a lesson

Add one bullet under the right heading: **what**, **cost/symptom**, **fix**, **source** (version, spark code or memory file). Keep the file under about 5K tokens; when a section grows, move its detail into `topics/<name>.md` beside this file.

## Lesson (2026-12-09): measuring TPS
`MinecraftServer.getAverageTickTimeNanos()` (mspt) does NOT give real TPS on a loaded modded server: work run between ticks (chunk generation, Distant Horizons, C2ME tasks) is outside it, so `1000 / mspt` read 20 while Spark showed 2-12. Count real ticks over wall-clock time instead (stamp `ServerTickEvent.Post` with `System.nanoTime()`, ticks in the last N s / N), as Texel Utopia's `signal/ServerTps` does since 0.1.93.
