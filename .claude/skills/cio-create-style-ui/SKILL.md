---
name: cio-create-style-ui
description: CIO's "Create style" screen conventions (CEE Inverter, Power Kit panel, Traffic / Train signals) - text colours, title rule, header colours, surfaces, components, layout and the exact Create / Electro Energetics art coordinates behind them, plus lessons learned drawing them. Load before building or changing ANY CIO screen (GUI), so new ones match; update it when a convention changes.
---

# Create-style UI: conventions and art facts

CIO has two screen families:

- **Create style** (this skill): built on Create's train-schedule frame with Electro Energetics' Energy Meter touches. Used by the **CEE Inverter** (`inverter/cee/client/CeeInverterScreen`), the **CEE Rectifier** (`inverter/cee/client/CeeRectifierScreen`, same layout read AC in / DC out: ripple trace strip, tap gauge; reuses the inverter screen's static `knob` / `disc` / `line` / `bezel` helpers), the **tier-4 Power Kit panel** (`powerkit/client/PowerKitPanelScreen`), the **Traffic Signal** and **Train Signal** screens (`trafficsignal/cee/*Screen`), the **Aircon Motor** (`thermal/aircon/client/AirconMotorScreen`: room / outside / kW drums, LCD, supply + scale selectors, knob + typed window card; header green under a wall thermostat) and the **Thermostat** (`thermal/thermostat/client/ThermostatScreen`: room / set / outside drums, the block's coloured dial, LCD, OFF/ON + SET + scale card), both redone 2026-11-13, their old PNGs retired to `z_working_assets/retired_gui/`. The **Urban Decor washer / dryer / dishwasher** (`urbandecor/client/UrbanWasherScreen`, 0.1.446) is the first container screen in the family: slot wells on `sunken` panels, the player's inventory in its own sunken panel, all drawn in `renderBg` (`renderLabels` empty). The **Interoperable Manual** (`manual/client/ManualScreen`, 0.1.311) is the biggest: the wide frame, folder tabs as a nav bar, a sidebar list with a search box, and paper notes on a dark board. New device screens should use this family.
- **Chunky-pixel panel art** (the Radio Telephone Exchange, the CIO Inverter's rusty box, telephones...): a PNG panel at 2x art pixels from scratch PIL scripts. Not covered here; don't mix the two in one screen.

**All drawing goes through `ui/client/CreateStyle`** (client-only helper). Don't re-implement a header, footer, card, drum or lamp in a screen; add it to `CreateStyle` and use it everywhere. The conventions below are what `CreateStyle` encodes; change both together.

## Text: one size, colour by surface

| Where | Colour | Shadow |
|---|---|---|
| Header title and header status tag | `CreateStyle.TITLE` `0xFFFFFFEE` (CEE Energy Meter's own) | **yes** |
| Light grey Create surfaces: cards, footer line, raised/selected buttons | `TEXT_DARK` `0xFF505050` (Create's own) | no |
| Dark meter panels: captions | `CAPTION` `0xFFB8B8C0` | no |
| Dark panels: the active choice / bright values | `BRIGHT` `0xFFF0F0E6` | no |
| Dark panels: inactive choices | `DIM` `0xFF7A7A82` | no |
| LCDs | `VisorText` ink + shadow (`drawGui`) | its own |

- **One font size**: vanilla font at scale 1 for titles, labels, values, buttons. Text only **shrinks to fit** its box (`CreateStyle.fitLeft / fitCentered / fitRight`), never grows. Deliberate smaller text only for: strip labels (0.75), the override cover's ON/OFF marks (0.5), a footer line that needs two lines (0.85 then 0.7).
- **Title rule**: the title is **left-aligned** 5 px into the header bar, y = top + 4; an optional status tag is right-aligned (max 110 px). Same on every screen. (Before 2026-11-13 the signal screens drew Create's centred `0x505050` title on the light bar while the inverter drew a shadowed white one: that was the reported mismatch. The "bigger" look was only the shadow.)
- `GuiGraphics.drawString(font, text, x, y, colour)` (no boolean) **draws a shadow by default**. Always pass the shadow flag explicitly.
- All words through `Lang` in all seven lang files (user rule); values (numbers, units appended as literals) stay literals. Long tooltips are fine; they're split at 200 px.

## Header colours: mode and state at a glance

`CreateStyle.Header`: `SLATE` (normal / running, the Energy Meter's), `GREEN` (a special good mode: following a grid), `AMBER` (waiting, listening, brownout, no input), `RED` (fault, trip, overload, hot, override on), `GRAY` (switched off / no power). The footer lamp uses the same meaning (`LAMP_GREEN` normal running, `LAMP_BLUE` following, `LAMP_AMBER`, `LAMP_RED`, grey off). A screen with no states uses `SLATE`.

## Layout (GUI px from the frame's top left, frame 256 wide)

- **Frame** `CreateStyle.frame(g, l, t, extra)`: Create's `schedule.png` (256 x 226). Header bar y 0-14 (paint x 15-236, y 1-14), body x 15-236 / y 15-189 (content area x 18-233), footer y 190-219. To make it taller, `extra` px (keep it **even** so the 2 px checker stays in step) of body band (source rows `120 - band .. 120`) are repeated at y 120 and everything below moves down. Centre with `top = (height - frameHeight(extra)) / 2`.
- **Gaps**: 3-4 px between panels; panels inset to x 18-233. Typical rows: odometer card y 18-59 (or taller with a strip), instrument row y 62-136, control card below, footer last.
- **Footer** `CreateStyle.footer(...)`: lamp in the baked slot (x 22, y 197 + extra), the status line x 44-204 (one line, else two at 0.85 / 0.7, centred in 17 px), the baked Done tick x 209-231 / y 196-214 (+ extra; `overDone`). The footer line says **what the device is doing or what to fix**, in a sentence (the same sentence the goggles' reason line gives where there is one); hovering the slot shows it in full.

## Components (all in `CreateStyle` unless noted)

- `sunken(x0, y0, x1, y1)`: dark recessed meter panel (`METER_DARK` rim, `METER_MID` body, lighter lower edge). Readouts, selectors, dials sit on these.
- `card(x, y, w, h)`: a light schedule card from the schedule sheet's own 1 px swatches (u 7 v 233 light, u 5 v 233 dark border). Controls (knobs, levers, toggles) sit on cards, labelled in `TEXT_DARK`.
- `drums(g, font, x, y, value, drums, decimals)`: Energy Meter odometer drums, 13 x 20, pitch 15, decimal point 3 px; true odometer roll (a higher drum rolls only while all below pass 9 to 0). **Ease** shown values with `settle(shown, target, 0.12f, step)` and **round targets to the display step** so drums stand still when the value does. With CEE absent (CPG-only installs) the drums fall back to cream boxes with printed digits.
- `digits(g, x, y, value, count, decimals)` (0.1.313): drop-in for `drums` at the same size, a green seven-segment readout on dark glass with ghost segments, halo, scanlines and a per-digit flicker; leading zeros blank, value rounded (eased values count, not roll). Used by the tier-4 Power Kit panel (user asked for "flickering greenish low-tech digits" there) and the HVAC panel from the Commercial tier on (0.1.315, with `signedDigits` for temperatures); other screens keep drums. Over-limit tints still fill over it.
- `glowLine(x0, x1, y, fraction)`: the Energy Meter's glow line as a bar (white, amber > 70 %, red > 95 %). Use it for "how close to the limit" (load).
- `segment(...)`: one cell of a segmented selector on a dark panel; selected = raised light grey + `TEXT_DARK`, others dark + `CAPTION`. Selectors are rows of these (intake tap, line volts, probe, sequence).
- `lamp(x, y, size, colour, lit)`: bezelled square lamp with a highlight when lit.
- `tabs(x, y, tabW, h, labels, selected, mx, my)` + `tabAt(...)`: folder tabs standing on a card whose top is at `y + h` (draw the card first). Chosen tab = card grey joined to the card, `TEXT_DARK`; others darker and set back, label `0xFFA8A8AC` (`0x6E` was unreadable on swatch u6). Usual row: tabs y 18 (no LCD above) or under an LCD, h 13, from x 20; the tab in front can be remembered in a static field. Hide other tabs' EditBoxes/widgets with `visible = false` and drop their focus.
- `key(x, y, w, h, label, pressed, hover, textX0)`: raised push key on a card (PING, LOCK latched, Dial with a `lamp` let in at its left: `textX0` 12).
- `glass(x0, y0, x1, y1, focused)`: a telephone's dark green-black number window (EditBox text `GLASS_TEXT`, hint `GLASS_HINT`, brass rim when focused) - the phones' "colour-lit" display.
- `lcdRow(name, value, x0, x1, y, ink)` / `lcdText(...)`: LCD rows with the VisorText shadow, value right-aligned and shrunk.
- RTI-style **LCD** in a speckled steel bezel: `bezel(...)` alone, or `lcd(x0, y0, x1, y1, lit, green)` = bezel + glass (lit blue, green for a special mode, unlit `LCD_UNLIT`); inks `LCD_INK_LIVE / WARN / FAULT` (bezel `0xFFD2D0CC`, speck `0xFFB9B6B1`, dark `0xFF6C6964`, four 2 px bolts, inner gradient `0xFF8BA2B8 -> 0xFF7F97AE`, green `0xFF8DBA9C -> 0xFF7FAE90` for a special mode). Row height 10, names `LCD_INK_DIM`, values `LCD_INK` right-aligned; state inks live `0xFF1D5B2A`, warn `0xFF7A5A12`, fault `0xFF7A1C1C`.
- **Wide frame** `frame(g, l, t, extraW, extraH)` (0.1.311): also stretches sideways by repeating schedule columns 64..128 at x 128 (plain header / body / footer there; verified from Create 6.0.10's sheet). Pass the same `extraW` to `header(..., extraW, ...)`, `footer(g, font, l, t, extraW, extraH, lamp, line, statusX1, mx, my)` (status line ends at `statusX1`, so keys fit before the Done tick) and `overDone(mx, my, l, t, extraW, extraH)`. Keep both extras even. The manual sizes it to the window (max 512 x 352).
- **Paper notes** `paper(g, x, y, w, h, Paper, seed, behind, ruleY, ruleStep)` on a dark panel: `NOTE` cream ruled + red pin, `STICKY` yellow + tape, `TIP` blue index card + red head rule + blue pin, `WARN` pink + hazard band. Drop shadow, folded corner cut to `behind`. Text on paper: `Paper.ink` (titles bold, underlined), `Paper.accent` for `_highlighted_` words, no shadow, 10 px lines matching the rules (paragraph gap = one blank ruled line).
- `scrollbar(x, y0, y1, offset, view, total, hover)` (3 px, on dark panels) and `arrow(cx, cy, size, dir, colour)` (prev / next / back keys drawn on `key`).
- Padlock for locked controls: `InverterScreen.padlock(g, cx, cy)` over a `0x88505458` veil; locked controls refuse input with a dull click and a tooltip saying **why and how to unlock**.
- Guarded switch: `inverter/cee/client/OverrideCover` (hazard cover hinged at the top, animated by scaling the pose by cos(angle); shutting it over an ON switch turns it off).
- Knobs: round, drawn in code (`CreateStyle.knob(cx, cy, r, sweep, fraction, pointer)`; `CeeInverterScreen.knob` delegates): drag round (270 deg sweep) or scroll (shift / ctrl for bigger / finer steps). Round pieces: `disc`, `dot`, `line` (2 px).
- `rocker(g, font, x, y, w, h, on, hover)` (0.1.446): an I / O rocker on a card, the pushed half dark and low, the other raised; O left, I right. For a machine's POWER switch.
- `toggle(...)`: a two-way toggle on a card (the Inverter's ABC / ACB, OFF / ON, AUTO / MAX, °C / °F): chosen half raised with `TEXT_DARK`.
- `signedDrums(...)` / `signedDrumsWidth`: drums with a sign cell in front for values that go negative (temperatures); `x` is the sign cell.
- Levers: vertical slot with detent ticks (OFF detent red), knob green at the top, amber between, red at OFF; click / drag / scroll; travels one detent per 2 ticks (Power Kit).

## Behaviour conventions

- No world blur: override `renderBlurredBackground` empty (user rule). `isPauseScreen` false.
- Tooltips are **educational and short**: what it is, what it means for devices, what to do. Put numbers from the device in them.
- Something abnormal must be visible without hovering: header colour + footer lamp + footer line, and an animation / tint where a value is unstable (e.g. swinging volts drums under an amber tint).
- Changes are sent as they happen (packets); a just-changed switch ignores the synced value for ~10 ticks so it doesn't flicker back.
- Draw tooltips with the pose translated to z 100 (the override cover draws at z 50).

## Goggle readouts (same family, in-world)

- Create's goggle box **doesn't wrap**: its width is the longest line. Keep every short-readout line to about **36 characters** (`ui/GoggleText.WRAP`), bold ones shorter (bold adds a pixel per character).
- Short readout = name, state, the one or two figures that matter (inverters: volts **between phases** + Hz, load), and a **headline** for anything wrong (`inverter.note_short.*`, `*_short` keys), then `tooltip.hold_sneak`.
- Sneak view = the explanations as full sentences, wrapped with `GoggleText.wrapped(...)` (common-safe, wraps by characters), then the detail (per phase, sequence, regulator, ranges, hints such as "Empty hand: control panel").
- Never put "how to use it" hints (right-click..., wrench...) in the short readout; they go in the sneak view or the item tooltip.

## Art reference (verified from the jars)

**Create `create:textures/gui/schedule.png`** (Create 6.0.10): background 256 x 226. Header: black y 0, white y 1, grey `198` y 2-12, `85` y 13, black y 14. Body checker `64/48` 2 px, rim `184` at x 15 and 236. Footer: y 190 black, 191 white, 192-217 grey, 218 `85`; sunken slot x 21-38 / y 196-213; Done tick button x 209-231 / y 196-213; arrow tab to x 246. Card swatches at v 233 (u 5 dark, 6 medium, 7 light).

**Electro Energetics `electroenergetics:textures/gui/energy_meter.png`** (CEE 1.1.3, 256 x 256): header slate body `(104,132,159)`, light rim `(168,196,223)`, dark rim `(68,72,90)`; body checker `(43,42,48)/(56,55,60)`; drum cream `(248,248,236)`, digit ink `(47,46,46)`, separator `(205,188,168)`. **Digit strip** x 243-255, cells 18 px at y 11 + 21k, top to bottom 0,9,8,...,1,0 (k = 0..10); value v (0-10, fractional rolls) is centred at y = 230 - 21v. **Icon buttons** 15 x 16 at y 121: orange "0" reset x 195, red "<- ->" disconnected x 211, green "-" connected x 227 (CIO uses red/green as off/on). CEE's own screen title: `drawString(font, title, x, y + 4, 0xFFFFEE)` (shadow on).

## Lessons learned

- The schedule card grey is `0x6F6F6F` (swatch u7; u6 `0x575757`, u5 `0x393939`): `TEXT_DARK` `0x505050` on it barely reads. The user asked (2026-11-14) for **white text, no shadow** on the card in the manual (a vanilla shadow is the ink at 1/4 brightness: white's is `0x3F3F3F`, a stark outline on this grey; the old RTI's stark shadows were a complaint too) (`ManualScreen.ON_CARD`; `CreateStyle.tabs` overload takes the chosen tab's ink). Text on cream keys stays `TEXT_DARK`. Other screens still use `TEXT_DARK` on cards: ask before changing them.
- A transparent `fill` can't erase: build shapes (padlock shackle, rings) from filled pieces.
- Scissor doesn't follow pose scaling; clip by hand when drawing inside a scaled pose (the cover's stripes).
- `Mods.ELECTRO_ENERGETICS.present()` before blitting CEE art: Power Kits exist in CPG-only installs.
- The IDE's Java diagnostics in this workspace are stale (they claim Java 5 source level); only `./gradlew build` counts.
- Preview layouts without the game with a scratch PIL mock that composites the real `schedule.png` / `energy_meter.png` (extract them from the jars in the Testing instance) at the screen's own coordinates, 3x upscaled. It caught overlapping captions and a crowded footer before shipping. PIL's font is wider than Minecraft's; judge spacing, not text fit.

## Checklist for a new Create-style screen

1. `CreateStyle.frame` (+ `extra` if taller), `header` with the state colour and a tag, `footer` with a lamp and a sentence.
2. Readouts on `sunken` panels (drums / LCD / dial), controls on a `card`, selectors as `segment` rows.
3. Text colours per the table; no stray `0xFFFFFF` titles, no centred titles, shadow flag explicit.
4. Every word in all seven lang files; tooltips explain and give numbers.
5. Build, then preview with a PIL mock; note in the screen's class doc which parts are which.
