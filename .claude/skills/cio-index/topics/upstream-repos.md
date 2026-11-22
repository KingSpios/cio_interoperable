# Upstream repos & docs

<!-- topic `upstream-repos` of cio-index; moved verbatim from the old cio-context skill on 2026-11-17. Keep facts current in the same commit as the code change. -->

- **Create (the base mod both PG and CEE build on)**: `github.com/Creators-of-Create/Create` — official repo. A **real sources jar** is also available locally (see `cio-transformer-architecture`'s hum-sound section for the exact cache path) — check there before decompiling Create-side bytecode.
- **Immersive Engineering** — `github.com/BluSunrize/ImmersiveEngineering` — a separate, unrelated electrical-machinery mod (not part of the Create family, not a dependency of this project). Only relevant as an independent reference point for multiblock/wire-mechanic design comparisons, not as an API this project calls into.
- **NeoForge docs, pinned to this project's exact MC version**: `docs.neoforged.net/docs/1.21.1/gettingstarted/` — use the 1.21.1-specific docs, not the latest/default version, since NeoForge APIs have moved between versions.
