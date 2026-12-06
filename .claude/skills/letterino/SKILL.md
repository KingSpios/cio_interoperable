---
name: letterino
description: CIO's Letterino neon letter sign (CEE-wired, blocks in rows of up to 32) - rows vs. hard-locked panels, power sharing, the shared glyph layout (block perfect / auto fit), the eight fonts (Minecraft + seven bundled open TrueType fonts with client-side fallback), bold/italic, the four-tab Create-style screen, lang keys, tests and the font pipeline (prepare_fonts.py). Load for ANY change to the Letterino - its block, block entity, renderer, screen, settings, fonts, manual page or lang strings - instead of re-reading all ten classes.
---

# Letterino

A modular neon letter sign wired to Create: Electro Energetics. Package `letterino/` (pure, both sides) +
`letterino/cee/` (the block, BE, device, renderer, screen, packet: everything that touches CEE or the client).
Registered in `modules/ElectroEnergeticsModule` (+ `...ModuleClient` for the renderer, packet at ~line 626),
creative tab section Electro Energetics, manual page `letterino` (`manual/ManualPages`). Memory note:
`letterino.md`. Not playtested (0.1.324 base, 0.1.334 fonts/panels/auto fit).

## Files (what lives where)

| File | Side | What |
|---|---|---|
| `LetterinoSettings` | pure | What a panel shows: text (96), colour (16-entry `PALETTE`), `Mode` glow, `Overflow` SHRINK/SCROLL, `Align`, speed 1-4, `both`, `Switch` ON/NIGHT/DAY/OFF, `Background` + wool, `size` 1-3, **`font`, `bold`, `italic`, `fit` BLOCK/AUTO, `locked`**. NBT (`Font` saved as the font's string id) + `STREAM_CODEC` + equals/hashCode + `set` + `clamp`. Add a field = touch all six. |
| `LetterinoFont` | pure | Enum of the 8 fonts: id, family (proper name for tiles), `cap` / `desc` / `probe` / `trailing` in Minecraft font units. `BASELINE` 7, `SIZE` 24. |
| `LetterinoLayout` | pure | Block-perfect slots: scale (limited by panel length + headroom), cap, scroll period, alignment offset. Unit tested (`LetterinoLayoutTest`). |
| `LetterinoFlow` | pure | **Where every glyph goes**, in block units, for both fit modes; `Metrics` interface (advance per char, font, italic). Shared by renderer and preview. `LetterinoFlowTest`. |
| `LetterinoPanels` | pure | Row -> panels from per-block start marks; `lock` / `unlock` return new marks. `LetterinoPanelsTest`. |
| `LetterinoGlow` | pure | Brightness 0..1 by power state, mode, slot, phase, brownout flicker. |
| `cee/LetterinoBlock` | common | `SimpleElectricalDeviceBlock`; `FACING` + `OFFSET` (back/middle/front); `chain()` reads block states only (works on the client); pins = nodes 0/1; empty hand on the front opens the screen. |
| `cee/LetterinoBlockEntity` | common | Row head's `distribute()` every 5 ticks; panels; `applySettings(next, length)`; goggles; NBT. |
| `cee/LetterinoDevice` | common | CEE device: constant-power resistor sized from last volts, 1 MOhm sense tap when idle. |
| `cee/LetterinoEditPacket` | c->s | `(pos, settings, length)`; server clamps, checks reach, calls `applySettings`. |
| `cee/LetterinoFonts` | client | Font availability probe, fallback, `MeasuredFont` (cached advances), `Style`s. |
| `cee/LetterinoRenderer` | client | Backing / supports + letters from `LetterinoFlow`, halo, both-sides flip. |
| `cee/LetterinoScreen` | client | Four tabs; see "Screen". |
| `assets/createinteroperable/font/letterino/` | client | `<id>.json` + `<id>.ttf` x7, `licenses/`. |

## Rows, panels, power (the model)

- **Row** = same block + `FACING` + `OFFSET`, adjacent along the facing's left-right axis, cut into segments of
  `MAX_CHAIN` 32 from the left end (`LetterinoBlock.chain`). The row's index-0 block is the **head**.
- **Power is per row.** The head reads every loaded member's measured volts, picks the row state
  (OFF < 89 V (hysteresis 85 V once lit), BROWN < 120, ON, OVER > 480 = dark), and splits
  `20 W x (blocks of panels not held dark by their switch)` across the members that are actually fed. Wiring any
  one block lights the whole row. `rowPower` keeps the hysteresis apart from the per-panel shown state.
- **Panel** = a run of the row with its own settings. Each BE has a `cut` mark ("a panel starts here"),
  persisted, server-side; index 0 always starts one. The head pushes each panel master's (its first block's)
  settings, `panelIndex/panelLength`, panel headroom, held flag and **the master's animation clock** to the
  panel's members (`accept`). Clients only see the synced panel place, never the marks.
- **Lock / free** (`LetterinoPanels`): locking to N marks start+N and clears marks inside; a shorter lock
  leaves the rest as its own panel (their settings copy stays); a longer lock eats into the next panel.
  **Free = the panel runs to the row's end** (clears every later mark). Invariant: only the last panel can
  be free. `settings.locked` additionally makes `adopt()` start a new panel when a block is appended after
  a locked panel's last block (so a 4-block "OPEN" locked at 4 + 4 new blocks = a separate panel).
- `adopt()` (first server tick of a new BE): copy the LEFT neighbour's settings (else the right's).
- Known edge: filling the gap between two rows merges the left row's last panel with the right row's
  first (the old right head carries no mark). The player re-locks; not worth more state.

## Mounts (0.1.387, not playtested)

Blockstate `MOUNT` (`LetterinoBlock.Mount`): `row` | `hanging` | `hanging_flipped` | `column_up` | `column_down`.
Each has `modelRoll` / `textRoll` (degrees CCW seen from the front), `textRight(facing)` (chain growth = reading
direction) and `textUp(facing)` (where letter tops point; `headroomAbove` looks that way).

- Placement: wall face -> row/BACK; floor -> row/MIDDLE facing player; **ceiling underside -> hanging**/MIDDLE.
  Clicking the top/bottom face of a **lone row** sign (chain length 1, not sneaking) -> `column_down`, and
  `setPlacedBy` converts that lone sign to the same mount. Otherwise clicking a Letterino copies its state.
- A chain **starts where its text starts** (column_down head = top block; hanging_flipped head = right end), so
  panels / lock / adopt follow reading order unchanged. `sameSign` (facing+offset+mount) gates joining.
- Screen Sign tab "Text direction" (y 102/113), shown only for columns and hanging signs, sends a **mount-only**
  `LetterinoEditPacket(..., mount)`; server `applyMount` sets every chain member's state, moves marks with
  `LetterinoPanels.reverse` (same blocks keep the same panels) and locks every panel but the new last one; the
  screen re-reads `locked` for 20 ticks (`resync`) so its next edit doesn't unlock them.
- Models: `letterino[_north|_south]_roll{90,180,270}.json`, generated (with the 60-variant blockstate) by a
  roll script (faces permuted + face `rotation` recomputed). Hanging uses roll 180 for both text directions.
- Renderer: `roll(ms, textRoll)` after the yaw, for backing and letters; backing trims the base-strip pixel at the
  letters' feet or (upright hanging) their heads; the back view of a column uses `-textRoll`.
- Pin labels follow the roll (`node.left/bottom/right/top`). Shape unchanged (square face).
- **Base = back** (0.1.397, user: "think of the DOWN face as the back, not NORTH"): the model's bottom (plate + pins) goes against the clicked face. Floor = ROW, ceiling = HANGING, **wall = blade column** sticking out of the wall (`onWall`): OFFSET MIDDLE, facing = the wall-parallel direction towards the player, base side via `Mount.baseSide`; continues a column above/below whose base is on the same wall. Columns are 4 mounts (modelRoll = base side 90 right / 270 left, textRoll = 90 bottom-up / 270 top-down): `column_up`, `column_down`, `column_up_base_left`, `column_down_base_right`; `reversed()` keeps the base. Default top-down. The old flush wall row and the 0.1.396 stacking/lone-sign conversion are gone (sneak no longer special). Blockstate 168 variants (roll_models.py).
- **Both sides on a column** (0.1.398, user: back read the other direction): the back view of a column keeps `roll(textRoll)` and the unmirrored block index (vertical order doesn't flip from behind), and shifts by `1 - rows` so multi-row lettering covers the same blocks (its lines come in the other order). Rows/hanging still mirror the index.
- **Hide base plate** (0.1.389): setting `hidePlate` (per panel) mirrored by the BE (`syncPlate`, server, every
  5 ticks + on edit) into blockstate `PLATE`; `plate=false` picks `*_noplate` models (element `letterno_base`
  dropped, pins kept). Shape unchanged, so still clickable. Backing then fills the whole face (no trim).
  Models + 120-variant blockstate come from `.claude/skills/letterino/roll_models.py <repo>` (never edits the
  artist's three base files).

## Layout (`LetterinoFlow`)

Coordinates: x from the panel's left (front view), y up from the row's bottom, blocks. A `Glyph(slot, ch,
column, x, y, sx, sy)` is drawn by translating to (x - column, y) inside block `column` and scaling font
units by (sx, -sy): font unit 0 = top of line, baseline at unit 7 for **every** font (vanilla bitmap
ascent 7 and FreeType `getTop() = 7 - bearingTop` agree; verified in the 1.21.1 sources jar
`build/moddev/artifacts/neoforge-21.1.228-sources.jar`, `SheetGlyphInfo` / `TrueTypeGlyphProvider`).

- **BLOCK** ("block perfect", the original look): `LetterinoLayout` slots; box (7-cap .. 7+desc) fills
  16*scale-1 px with the top at the block top; glyphs wider than scale - 2 px are narrowed (sx < sy), never
  shrunk. With the Minecraft font this reproduces 0.1.324's placement exactly (tested).
- **AUTO**: panel = one surface `length` x `rows` (rows = size limited by headroom only, so a 1-block
  panel can be 3 tall). Ink box = cap top .. baseline, plus descender depth only if the text has one of
  `gjpqyQ,;_`; scale = min(height fit, width fit) inside a 1 px margin; centred vertically on that ink,
  aligned left/centre/right. SCROLL keeps the height fit and steps whole letters through a cyclic
  `text + a panel of blanks` window (no partial glyphs: they cannot be clipped).
- Ink extents: bitmap font's 1-unit trailing gap off (`trailing`); italic shears 0.25 unit x per unit y
  (vanilla `BakedGlyph`: shift = 1 - 0.25*y), accounted on both sides; bold is inside the advance.
- Each block draws the glyphs whose `column` is its own (mirrored column when "both sides" and the camera
  is behind). Render bounding box inflated 5 (an auto-fit 3-tall wide glyph overhangs its block).
  View distance `VIEW_DISTANCE` = 96 blocks / 6 chunks (0.1.335, user: "at least 6 chunks"; vanilla
  BER default 64). Measured from each block's centre, so a long row fades block by block at the edge.
  The user allowed letters to leave their block (exception to the "geometry stays in its block" rule).

## Fonts

| id | Family | Licence | File handling |
|---|---|---|---|
| minecraft | vanilla | - | `Style.DEFAULT_FONT` |
| sans | Arimo (Arial metrics) | OFL 1.1 | variable -> wght 400 static, subset |
| serif | Domitian (Palatino / URW Palladio clone) | OFL 1.1 (tri-licensed OFL/AGPL/LPPL, no RFN) | CFF .otf -> TrueType (cu2qu), subset |
| terminal | Share Tech Mono | OFL 1.1, **RFN "Share"** | shipped byte-identical |
| typewriter | Courier Prime | OFL 1.1 | subset |
| thin | Poppins Light | OFL 1.1 | subset |
| blackletter | UnifrakturMaguntia | OFL 1.1, **RFN** | shipped byte-identical |
| comic | Comic Neue | OFL 1.1 | subset |

- Real Times New Roman / Arial / Palatino / Comic Sans are proprietary (Monotype / Microsoft): never ship them.
  URW base35 (P052 etc.) is AGPL: rejected. TeX Gyre Pagella is CFF + GUST licence: rejected.
- **Minecraft 1.21.1 only loads TrueType outlines**: `TrueTypeGlyphProviderDefinition` throws unless
  `FT_Get_Font_Format == "TrueType"`, so .otf/CFF must be converted. OFL counts a subset as a modified
  version: fonts with a Reserved Font Name ship unmodified.
- JSON per font: `ttf` provider (`size` 24, `oversample` 4 -> 96 px/em rasters, nearest-sampled) then
  vanilla's `minecraft:include/space|default|unifont` references (NEVER `minecraft:default`, see 0.1.451) so a missing glyph (e.g. Cyrillic in Comic Neue, `ł`
  in Maguntia) falls back glyph by glyph. Known wart: fallback glyphs are vanilla-size (8 units) inside a
  24-unit line, so they look small.
- **Client fallback** (`LetterinoFonts`): server stores only the enum; the client measures "H" in the
  font: must be within 1 unit of `probe` and not vanilla's 6, else the Minecraft font (and its metrics)
  is used. Rechecked every 2 s (resource reloads). Covers: resource pack removing the font, TTF failing to
  load (provider rejected, JSON keeps only the reference), any client without the assets.
- Bold / italic = vanilla `Style` flags (fake bold = second copy offset 1 unit = 1/24 em; italic = shear)
  for every font. Real bold/italic files would mean 3 more fonts per family; not done.
- Faux bold on the bitmap font is 1/8 em, on TTF 1/24 em, by design of `SIZE`.
- Change a font: download to a scratch dir, `python -I .claude/skills/letterino/prepare_fonts.py <dl> src/main/resources/assets/createinteroperable/font/letterino`,
  copy the printed `capUnits/descUnits/probeH` into `LetterinoFont`, keep the licence in `licenses/`,
  add lang `letterino.font.<id>` + `letterino.font.credit.<id>` in all eight files. Sources: google/fonts
  `ofl/<family>/` raw files; Domitian GitHub release 1.0.1 `domitian.zip`.

## Screen (`LetterinoScreen`, Create style; load `cio-create-style-ui` before changing it)

Frame `EXTRA_W` 96 x `EXTRA` 36 (352 x 262). Preview y 18-56: the panel face in true proportions with
faint block seams, lettered via `LetterinoFlow` at p px/block. Tabs y 59, 60 wide: TEXT | FONT | LAYOUT |
SIGN (`rememberedTab`). Card y 72, 311 x 152, content x 9..302 (card-relative):

- **Text**: label 6 / glass 17-37 (EditBox) / colour chips 53 / Glow segments 85 (x 9) + Switch 85 (x 163) / Speed slider 119.
- **Font**: 4 x 2 tiles 70 x 28 at y 17 / 49 (pitch 74 / 32), each the family name in its own face
  (`sample`), red lamp = not drawable here; Bold / Italic latching keys y 95; credit at x 166; note y 124 (red when the chosen font is missing).
- **Layout**: Fit BLOCK/AUTO y 17 + size 1-3 at `SIZE_X` (label "Letter size" or "Sign height", unusable
  sizes veiled); Overflow + Align y 53; Panel: FREE/LOCKED `toggle` y 89 + [-] N of M [+] stepper (scroll
  works), span + "power shared" lines 114 / 126.
- **Sign**: backing segments 17, wool chips 42, Both sides key 77.
- Every change sends `LetterinoEditPacket(pos, settings, lockLength)` at once; `lockLength` follows
  the panel length while free.

## Lang keys (all `createinteroperable.letterino.*`, all eight files: de_de en_us es_es es_mx fr_fr pl_pl pt_br ru_ru)

`tab.*`, `screen.*`, `font.<id>`, `font.credit.<id>`, `fit.block|auto`, `panel.free|locked`, `tip.*`
(`tip.fit.block|auto` are full literals in `FIT_TIPS`: `LangKeysTest` reads literals and fails on
`"prefix" + (a ? "x" : "y")`), `goggles.*` (incl. `goggles.panel`, `goggles.font`), `status.*`, `mode.*`,
`overflow.*`, `bg.*`, `align.*`, `switch.*`. Bulk-add with a JSON + a merge (the files round-trip through
`json.dumps(indent=2, ensure_ascii=False)` byte-identically); insert after `letterino.goggles.state.held`.
Manual text: `cio-manual` skill (`merge_manual_lang.py`; check its es_es derivation for gender, e.g. foco -> bombilla rojo/roja).

## Tests and build

`./gradlew build --offline` (JDK setup: cio-index topic `build-env`) runs `LetterinoLayoutTest`,
`LetterinoFlowTest`, `LetterinoPanelsTest`, `LangKeysTest`, `ManualPagesTest`. No smoke tests, no game
windows (user rules); deploy the experimental jar to both instances.

## In-game checklist (not playtested yet)

1. Each font tile renders its name in its face; choosing one changes the world sign and the preview identically.
2. Remove a font JSON with a resource pack: its tile gets the red lamp, the sign shows the Minecraft font.
3. Auto fit "Hi" on 6 blocks x 1, 2, 3 rows: centred both ways; adding "g" lowers the baseline room only then.
4. Block perfect with Maguntia "MW": wide letters narrowed inside their squares, not overlapping.
5. Lock a 10-row panel at 4: blocks 5-10 keep the text until edited separately; power one block anywhere, all light.
6. Lock at 4 on a 4-block row, then place 4 more: they form their own panel.
7. Italic + bold + scroll on Courier Prime: no letter pokes past the panel edges.

## Viability notes (2026-11-17 assessment)

Feasible with vanilla machinery only: 1.21.1 ships FreeType TTF fonts as resource-pack fonts and `Style.withFont`
selects them per glyph, so no mixin, no shader, no network payload beyond one enum. Costs: ~490 KB of fonts (+85 KB
licences) in the jar, lazy glyph rasterising (only used glyphs, 96 px/em), and nearest-sampled edges up close. Out of scope: kerning
and ligatures (vanilla lays glyphs by advance only, so blackletter loses its OpenType ligatures), real bold/italic
faces, partial-glyph clipping in scroll mode.
- **Item icon** (0.1.399, user): GUI shows only the base plate (`models/item/letterino_gui.json`, base moved to y 7.5-8.5 so it is centred, scale 0.8, [30,45,0]) via `neoforge:separate_transforms`; hand/ground keep the full block model.

## 0.1.402: two grids, pole bracket, defaults, schedule-card screen (not playtested)

- **Split (user: "Create the CPG compatible Letterino").** `letterino/` is now a neutral feature package (in `LoadSafetyTest.NEUTRAL_FEATURE_PACKAGES`): `Letterino` (static: FACING/OFFSET/MOUNT/PLATE, Offset, Mount, Chain, `chain`, `sameSign`, `placement(self, ctx)`, `use`, `shape`, `pinPosition`, `pinLabel`, `tooltip`, marker interface `Letterino.Sign`), and the shared `LetterinoBlockEntity`, `LetterinoRenderer`, `LetterinoScreen`, `LetterinoFonts`, `LetterinoClient`, `LetterinoEditPacket` (registered in `CIONetworking` now). `cee/` keeps `LetterinoBlock` (thin shell, id `letterino`, named "CEE Letterino") + `LetterinoDevice`. `cpg/CpgLetterinoBlock` (`Block` + `IElectric`, terminals = the pins, 1.5 px boxes) + `CpgLetterinoBlockEntity` (extends the shared BE, implements `IElectricEntity`, adds PG's `ElectricBehaviour` itself: PG's `ElectricBehaviour` only needs `SmartBlockEntity & IElectricEntity`, verified by javap on PG 0.6.0.1; one `connect()` resistor re-sized each tick like the CEE device). Id `cpg_letterino`, PowerGridModule, tab POWER_GRID, recipe N/S/powergrid:wire_connector. CEE and CPG signs never chain (`sameSign` compares the block). Blockstate written for both by roll_models.py.
- **Pole:** `UtilityPoleMounts.kindAt` gives any `Letterino.Sign` whose `baseSide` points at the pole the tall BLOCK bracket (the telephone one); `isDevice` counts the item.
- **Defaults:** new panels Align CENTER + Fit AUTO (saved signs keep theirs; three tests pin the old values).
- **Screen:** card = `CreateStyle.entryCard` (schedule entry: light rim, dark border, medium body, 3 px light header band the chosen tab joins); every button = `CreateStyle.pill` (Create's schedule condition box art, schedule.png u116/123/144 v239; off = tinted 0.56, hover 0.74); font tiles = `CreateStyle.plate`; text on the card white, no shadow; lamps moved to x+8 off the pill's point.

## 0.1.427: Neon Blur toggle (not playtested)

- User: the halo looked odd on non-Minecraft fonts for some players. Per-panel setting `neonBlur` (default **on**; NBT `NeonBlur`, missing = on, so old signs keep the halo), in `LetterinoSettings` (all six places).
- `LetterinoRenderer.drawLetters`: halo drawn when `s.neonBlur || font.font() == MINECRAFT` (`font.font()` is the font actually used after client fallback, so a missing TTF falls back with its halo).
- Font tab: full-width key "Render Neon Blur for non-Minecraft fonts" at `BLUR_Y` 115 (x PAD, w CARD_W - 2*PAD); note moved to `NOTE_Y` 136. Lang `letterino.screen.neon_blur` + `letterino.tip.neon_blur` in all eight files. Preview never drew the halo, unchanged.

## 0.1.451: font JSONs never reference `minecraft:default` (I-Want-A-Better-Font crash)

- **Cause (verified in the 1.21.1 sources):** `FontManager.finalizeProviderLoading` runs one background task per font set, in parallel, calling `getGlyph` on every provider for every glyph. `TrueTypeGlyphProvider.getGlyph` = `FT_Load_Glyph` on its face with no lock (only face create/destroy hold `FreeTypeUtil.LIBRARY_LOCK`). A `reference` shares the provider instance, so when I-Want-A-Better-Font turns `minecraft:default` into a TrueType-only stack, our seven sets plus default read one FreeType face from 8 threads at once: native crash at load. Without the mod, default is bitmap (thread-safe); without CIO, only one set uses the face.
- **Fix:** each Letterino JSON = its ttf, then vanilla's own chain `minecraft:include/space`, `include/default` (filter uniform:false), `include/unifont` (bitmap/unihex, which vanilla shares across threads). `FontJsonReferencesTest` fails on any font `reference` outside `minecraft:include/`. Residual: a pack that makes `include/default` TrueType would reopen it.
- **Support:** new `font/letterino/minecraft.json` (just that chain). `LetterinoFonts.location(MINECRAFT)` = `createinteroperable:letterino/minecraft` while loaded (probe "i" == 2; "H" can't tell, the missing glyph is 6 wide too), else `Style.DEFAULT_FONT`. So a sign's "Minecraft" font stays the bitmap font with correct `LetterinoFont` metrics even when a font mod replaced the game font.
- **0.1.452 closes the residual gap for every pack/mod:** client mixins `mixin/TrueTypeFaceLockMixin` (`@WrapMethod` `getGlyph` + `getSupportedGlyphs`, `synchronized` on the provider's `FT_Face`) and `mixin/NativeImageFontLockMixin` (`copyFromFont`, same face object, since the provider passes its own `face`). A shared TrueType face is now read by one thread at a time; different faces still load in parallel; after load only the render thread reads, so the lock is uncontended. The JSON rule + test stay as defence in depth.
