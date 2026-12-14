---
name: cio-index
description: Entry point for every task in Create Interoperable (CIO, C:\JavaProjects\CIO). Index of topic files. Trigger on "cio@", "index@", "CIO", "Interoperable", any change to this repo, or a gradle problem.
---

# CIO index

Read this file, then read **only** the topic files the task needs. Do not read every topic. Topic files live in `.claude/skills/cio-index/topics/<slug>.md`.

## Addressing in prompts

- `cio@` or `index@` with nothing after it: load this index only, for orientation.
- `cio@<topic>` / `index@<topic>`: read that topic file straight away. Both prefixes mean the same thing. Match the name loosely: spaces, hyphens, case, plurals and a leading `-` are ignored (`cio@utility poles` = `index@-utility-pole` = `utility-poles.md`). If more than one topic is named, read each of them.
- An unknown name: pick the closest slug from the table, or the one whose "Use if" fits, and say which you picked.

## Lookups and work

- Read the topic file directly and find code with Grep/Glob. Use `Agent(subagent_type: "Explore", model: "haiku", effort: "low")` only when the search means reading many files.
- Do the work in this session. Start any other subagent only when the prompt asks for one.

## Topics

| Slug | Covers | Use if |
|---|---|---|
| `overview` | What CIO is; the PG<->CEE co-simulation idea | You are new to the repo or explaining it |
| `architecture` | Package rule, modules (`CIOModules`), gating (`LoadSafetyTest`, smoke), twin composition, `Lang`, `CIOTooltips`, dyed textures, `experimental/`, `compat/Mods` | Adding any new block/item/feature, a new optional-mod integration, moving classes, or wondering where code belongs |
| `build-env` | JDK/gradle commands, exit-code trap, dependency pins | Running gradle, a compile/dependency problem, deploying |
| `runtime-pitfalls` | Dedicated-server crashes, stale IDE diagnostics, mixin package/descriptor/RETURN-inject rules | Writing or debugging any mixin, or a "works in singleplayer, crashes on a server" bug |
| `creative-tab` | The one tab, sections, animated banners | Adding items to the tab, banner art, section order |
| `climate-hvac` | Steam Outlet/Hearth, Aircon/HVAC lines, pipe-fed steam engines, Cold Sweat / LSO switch | Changing heating, cooling, steam, aircon, thermostats, temperature mods |
| `telephones` | `TelephoneCore`, sound relay, line filter, keypad, Radio Telephone phases, radio receivers, chunk loading | Any phone (CPG/CEE/Interoperable/Iden/radio), call audio, receivers |
| `radio-stack` | `radio/` API/SPI, reception, stations, `ccee` backend, open-receiver hiss | Anything on the air: transmission, reception, modems, repeaters |
| `radio-devices` | Microphone (Microcast), Radio Goggles | Changing the mic or the goggle rings |
| `computer-peripherals` | `computer/` peripherals over Peripheral Cable | Adding/changing a CC peripheral or its Lua API (+ skill `cee-computer-craft-apps` for Lua apps) |
| `bridge-couplers` | `bridge/`: the `GridCoupling` engine + adapters, Grid Coupler, Mini Grid Coupler, interim/multiblock | Moving power between PG and CEE, coupler blow-ups or trips (+ skill `cio-transformer-architecture` for the multiblock) |
| `power-kits` | DEB/Power Kits both grids, Line Outlet, paint, overvoltage + Industrial protection | Any Power Kit / DEB tier, outlets, protection, kit panels |
| `utility-poles` | Pole blocks, layout bits, the six mount kinds, street signs, hanging points, pole insulators | Changing utility poles, brackets, anything mounted on a pole |
| `inverters` | CIO + CEE Inverter + Rectifiers, control engines `Rectifying` / `Inverting` / `ConverterProtection` (0.1.489), grid tie, panels, voltmeter strip, Synchroscope facts | Inverters, AC phases, grid sync |
| `generator-balance` | CEE/CPG SU-per-watt balance: `generation/`, two mixins, op-only packets, manual page + BUTTONS note | Generator output, SU/W rates, "Auto Match", the balance config or its manual page |
| `grid-devices` | Embedded Connector, CPG Double Connector, Compact/3-phase transformers, Streetlight, Mini Connector | Grid-exclusive connectors, transformers, streetlights |
| `letterino` | Letterino neon sign (CEE + CPG twins since 0.1.402): rows/panels, power sharing, block-perfect / auto-fit layout, 8 fonts + fallback, its 4-tab screen | Any Letterino change; load skill `letterino` (no topic file) |
| `signals` | CEE-wired traffic light + train/searchlight/indicator/crossing/TPS signals (in Texel Utopia 0.1.47+; CIO 0.1.481+ keeps its own copy, used when TU is absent) | Any signal head, aspects, signal UI |
| `windows` | Simple Window 2x3 / 3x3 + Simple Door 3x4 (moved to the Texel Utopia mod 0.1.47; CIO keeps the `climate_openings` tag): generic multi-cell opening framework (OpeningLayout/Block/Mesh), recolourable parts, sliding sash / swinging leaf renderer, styled items, climate seal/leak | Any change to the window or door, their models/OBJs, materials, placement, or a new opening/wood variant |
| `pipes-copycat` | `PipeKind`, Copycat Pipe Casing, Flooring Copycat | Encasing pipes, Create: Encased pipes |
| `appliances` | Native appliance grid (`ApplianceLoads`), Let's Do / Iden / MTS / Vista / SVC packages | Making a third-party block need power, load rows, furniture integrations |
| `urban-decor` | Urban Decor water fixtures, radiator, washing machine | Anything Urban Decor |
| `pantographs` | Pantographs & Wires and Spanish Cantilevers bridges | PnW wires, pantographs, catenary, cantilevers |
| `manual` | Manual item/screen code | Manual code; for **pages** use skill `cio-manual` instead |
| `upstream-repos` | Create/PG/CEE/IE repos, NeoForge 1.21.1 docs | Looking up upstream source |

Load `cio-powergrid-api`, `cio-electroenergetics-api` or other skills only when the topic calls for them.

## Always-on rules (short; the details are in the topics)

- Work on branch `experimental`; deploy the experimental jar after `build` (`deploy_target` memory). No game windows, no smoke tests: build + unit tests + deploy + an in-game checklist.
- Optional-mod code only loads behind its module/mixin plugin (`architecture`). Every player-facing string goes in all eight lang files.
- Geometry and wire nodes never leave their own block.
- CEE canon is Roofino's `1.21.1-1.2.0-132` (`compat/CeeCanon`); read and test CEE against that jar. Where it matters: topic `inverters`.

## Upkeep

- A fact changes: edit its topic file in the same commit as the code. New area: add `topics/<slug>.md` and a row. Keep topics under ~5K tokens.
- `docs/manual-intervention-guide/` holds hand-editing tutorials; update them when a pattern they teach changes.
