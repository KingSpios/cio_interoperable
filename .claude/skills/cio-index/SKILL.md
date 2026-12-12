---
name: cio-index
description: Entry point for EVERY task in Create Interoperable (CIO, C:\JavaProjects\CIO, NeoForge 1.21.1 addon bridging Create Power Grid and Create Electro Energetics). A small index of topic files (utility poles, power kits, telephones, radio, climate/HVAC, inverters, pantographs, build environment, ...) with a "use if" line, related memory files and a recommended model per topic. Load it first; then read only the topic file(s) the task needs. Trigger on "cio@", "index@", "CIO", "Interoperable", any change to this repo's Java/build/asset files, or a gradle problem. Replaces the old monolithic cio-context skill.
---

# CIO index

Read this file, then read **only** the topic files the task needs. Do not read every topic. Topic files live in `.claude/skills/cio-index/topics/<slug>.md`.

## Addressing in prompts

- `cio@` or `index@` with nothing after it: load this index only, for orientation.
- `cio@<topic>` / `index@<topic>`: read that topic file straight away. Both prefixes mean the same thing. Match the name loosely: spaces, hyphens, case, plurals and a leading `-` are ignored (`cio@utility poles` = `index@-utility-pole` = `utility-poles.md`). If more than one topic is named, read each of them.
- An unknown name: pick the closest slug from the table, or the one whose "Use if" fits, and say which you picked.

## Model routing (token budget)

1. **Finding your way runs on Sonnet 5.5 at low effort.** If the task does **not** name a topic and the right one isn't obvious from the table, or you need to locate code (which class, which file, where a hook lives), hand the lookup to `Agent(subagent_type: "Explore", model: "sonnet", effort: "low")`. Ask it to return only: the topic slug(s), the file paths/lines, and a summary of 150 words or fewer. No file dumps. When the address is explicit or obvious, skip the agent and Read the topic file yourself, because a direct Read costs less than starting an agent.
2. **The work itself runs on** the model the prompt asks for (`model=opus|sonnet|haiku|fable`, or the words "use Sonnet" and similar). If the prompt doesn't name one, use the topic's **Model** column below. If that differs from the model this session is running on, delegate the edit to `Agent(subagent_type: "general-purpose", model: <that>)` with the topic file path and the exact task, or simply do it here when the change is small (a lang string, one constant). The main session's model cannot be switched from inside a turn, only by the user with `/model`.
3. Never load the specialised API skills (`cio-electroenergetics-api`, `cio-powergrid-api`, ...) unless the topic says you need them.

## Topics

| Slug | Covers | Use if | Memory files | Model |
|---|---|---|---|---|
| `overview` | What CIO is; the PG<->CEE co-simulation idea | You are new to the repo or explaining it | `branch-model`, `deploy_target` | sonnet |
| `architecture` | Package rule, modules (`CIOModules`), gating (`LoadSafetyTest`, smoke), twin composition, `Lang`, `CIOTooltips`, dyed textures, `experimental/`, `compat/Mods` | Adding any new block/item/feature, a new optional-mod integration, moving classes, or wondering where code belongs | `cio-module-architecture`, `pg-cee-twin-composition`, `one-creative-tab`, `player-text-in-lang`, `shift-gated-tooltips`, `dyeable-kits-phones` | opus |
| `build-env` | JDK/gradle commands, exit-code trap, dependency pins | Running gradle, a compile/dependency problem, deploying | `deploy_target`, `skip-smoke-tests`, `defer-ingame-testing`, `create-packagestyles-startup-crash` | sonnet |
| `runtime-pitfalls` | Dedicated-server crashes, stale IDE diagnostics, mixin package/descriptor/RETURN-inject rules | Writing or debugging any mixin, or a "works in singleplayer, crashes on a server" bug | `native-crashes-hardware-suspect`, `tps-investigation-2026-11` | opus |
| `creative-tab` | The one tab, sections, animated banners | Adding items to the tab, banner art, section order | `one-creative-tab`, `creative-tab-banners` | sonnet |
| `climate-hvac` | Steam Outlet/Hearth, Aircon/HVAC lines, pipe-fed steam engines, Cold Sweat / LSO switch | Changing heating, cooling, steam, aircon, thermostats, temperature mods | `aircon-motor-redesign`, `thermostat`, `climate-heat-budget`, `climate-blocks-independent`, `lso-temperature-model`, `cold-sweat-lso-parity`, `cold-sweat-effects-fragile`, `pipes-n-physics-steam-compat` | opus |
| `telephones` | `TelephoneCore`, sound relay, line filter, keypad, Radio Telephone phases, radio receivers, chunk loading | Any phone (CPG/CEE/Interoperable/Iden/radio), call audio, receivers | `telephone-voice-chat`, `radio-telephone`, `radio-telephone-exchange`, `interoperable-tap-pin`, `telephone-gray-screen`, `telephone-dial-attempt`, `beachparty-radio-antenna-visor` | opus |
| `radio-stack` | `radio/` API/SPI, reception, stations, `ccee` backend, open-receiver hiss | Anything on the air: transmission, reception, modems, repeaters | `radio-stack-architecture`, `cee-radio-and-radiotronic` | opus |
| `radio-devices` | Microphone (Microcast), Radio Goggles | Changing the mic or the goggle rings | `microphone-microcast`, `radio-goggles` | opus |
| `computer-peripherals` | `computer/` peripherals over Peripheral Cable | Adding/changing a CC peripheral or its Lua API | `ccee-computer-peripherals`, `telecontrol-kitcontrol-apps`, `computer-apps-preinstall`, `greenlight-frostfire-apps` (+ skill `cee-computer-craft-apps` for Lua apps) | opus |
| `bridge-couplers` | `bridge/`: Grid Coupler, Mini Grid Coupler, interim/multiblock | Moving power between PG and CEE | `interoperable-coupler`, `mini-grid-coupler`, `shelved-roadmap-items-2026-09-22` (+ skill `cio-transformer-architecture` for the multiblock) | opus |
| `power-kits` | DEB/Power Kits both grids, Line Outlet, paint, overvoltage + Industrial protection | Any Power Kit / DEB tier, outlets, protection, kit panels | `cee-power-kits`, `power-kit-master-switch`, `power-kit-overvoltage-protection`, `power-kit-line-outlet`, `deb-network-conflict-detection` | opus |
| `utility-poles` | Pole blocks, layout bits, the six mount kinds, street signs, hanging points, pole insulators | Changing utility poles, brackets, anything mounted on a pole | `utility-pole`, `block-geometry-stays-in-block` | opus |
| `inverters` | CIO + CEE Inverter, grid tie, panels, voltmeter strip, Synchroscope facts | Inverters, AC phases, grid sync | `dc-to-ac-inverter`, `cee-rectifier` | opus |
| `generator-balance` | CEE/CPG SU-per-watt balance: `generation/`, two mixins, op-only packets, manual page + BUTTONS note | Generator output, SU/W rates, "Auto Match", the balance config or its manual page | `generator-balance` | opus |
| `grid-devices` | Embedded Connector, CPG Double Connector, Compact/3-phase transformers, Streetlight, Mini Connector | Grid-exclusive connectors, transformers, streetlights | `embedded-connector`, `compact-transformer`, `tri-phase-pole-transformer`, `cee-streetlight`, `cee-mini-connector`, `uv-bulb` | opus |
| `letterino` | Letterino neon sign (CEE + CPG twins since 0.1.402): rows/panels, power sharing, block-perfect / auto-fit layout, 8 fonts + fallback, its 4-tab screen | Any Letterino change; load skill `letterino` (no topic file) | `letterino` | opus |
| `signals` | CEE-wired traffic light + train/searchlight/indicator/crossing/TPS signals (in Texel Utopia 0.1.47+; CIO 0.1.481+ keeps its own copy, used when TU is absent) | Any signal head, aspects, signal UI | `traffic-signal`, `train-signal-flaresley` | sonnet |
| `windows` | Simple Window 2x3 / 3x3 + Simple Door 3x4 (moved to the Texel Utopia mod 0.1.47; CIO keeps the `climate_openings` tag): generic multi-cell opening framework (OpeningLayout/Block/Mesh), recolourable parts, sliding sash / swinging leaf renderer, styled items, climate seal/leak | Any change to the window or door, their models/OBJs, materials, placement, or a new opening/wood variant | `simple-window` | opus |
| `pipes-copycat` | `PipeKind`, Copycat Pipe Casing, Flooring Copycat | Encasing pipes, Create: Encased pipes | `copycat-pipe-casing` (never bring back the 0.1.154 rendering) | sonnet |
| `appliances` | Native appliance grid (`ApplianceLoads`), Let's Do / Iden / MTS / Vista / SVC packages | Making a third-party block need power, load rows, furniture integrations | `third-party-appliance-power`, `refurbished-fixture-supply-optional`, `vista-tv-power`, `crn-display-power`, `waterframes-displays-power`, `bibliocraft-integration-candidates`, `idens-decor-integration`, `mts-aa-spotlight-power`, `recycle-bin-unpowered`, `toilets-baths-sittable` | sonnet |
| `urban-decor` | Urban Decor water fixtures, radiator, washing machine | Anything Urban Decor | `urban-decor-water-fixtures` | opus |
| `pantographs` | Pantographs & Wires and Spanish Cantilevers bridges | PnW wires, pantographs, catenary, cantilevers | `pnw-cee-wire-bridge`, `spanish-cantilevers-compat` | opus |
| `manual` | Manual item/screen code | Manual code; for **pages** use skill `cio-manual` instead | `interoperable-manual` | sonnet |
| `upstream-repos` | Create/PG/CEE/IE repos, NeoForge 1.21.1 docs | Looking up upstream source | n/a | sonnet |

Memory files are in `~/.claude/projects/c--JavaProjects-CIO/memory/<slug>.md`. Read one only when its decision history matters to the task.

## Specialised skills (load only when the topic calls for them)

- `cio-powergrid-api`: verified PG API facts (`ElectricBlock`, terminals, solver).
- `cio-electroenergetics-api`: verified CEE API facts (`SimulatedDevice`, node ids, micro-ticks).
- `cio-create-style-ui`: load before building or changing ANY CIO screen.
- `cio-manual`: adding/changing/translating manual pages.
- `cio-transformer-architecture`: the Interoperable Transformer multiblock / interim blocks.
- `cee-computer-craft-apps`: Lua apps for CC / CEE computers.
- `letterino`: the Letterino sign (model, layout, fonts, screen, lang keys, prepare_fonts.py).

## Always-on rules (short; the details are in the topics)

- Work on branch `experimental`; deploy the experimental jar after `build` (`deploy_target` memory). No game windows, no smoke tests: build + unit tests + deploy + an in-game checklist.
- Optional-mod code only loads behind its module/mixin plugin (`architecture`). Every player-facing string goes in all eight lang files.
- Geometry and wire nodes never leave their own block.

## Human guides

`docs/manual-intervention-guide/` holds step-by-step tutorials for people editing by hand (01 simple block, 02 CEE lamp with emissive glass + god rays). Their code was compile-checked on 2026-11-17. When a pattern they teach changes (registries, `StreetlightRenderer.ADDITIVE`, CEE base classes), update the guide in the same commit.

## Maintaining this index

- A fact changes: edit the topic file that owns it, in the same commit as the code.
- A new feature area: add `topics/<slug>.md` and one row above (slug, covers, "Use if", memories, model). Keep each topic under ~5K tokens; split it when it grows past that.
- Topic files are written for an AI assistant: give file/class names, versions, and how each fact was verified.
