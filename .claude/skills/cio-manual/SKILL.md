---
name: cio-manual
description: How to add or change pages of CIO's in-game Interoperable Manual (item interoperable_manual, ManualPages data + ManualScreen) cheaply - the data model, lang key scheme, writing rules, the existing pages, a per-language glossary of established names, and merge_manual_lang.py that writes all eight lang files from one JSON. Load whenever a manual entry is added, changed or translated; you should not need to read ManualScreen.java for that.
---

# Interoperable Manual: adding entries

A new page is **data + text only**: one `page(...)` call in `ManualPages.PAGES` and one JSON of
text run through `merge_manual_lang.py`. No screen code. Don't read `manual/client/ManualScreen.java`
(~1,300 lines) unless you are adding a new *kind* of note or changing the layout; this file has
what you need. `ManualPages.java` only needs reading around `PAGES` (search `--- Start`).

## Files

| File | What |
|---|---|
| `src/main/java/com/cio/createinteroperable/manual/ManualPages.java` | All pages (`PAGES`), categories, note kinds, papers, pin colours, key builders. Neutral (no client types). |
| `manual/client/ManualScreen.java` | Layout + drawing. Only for new note kinds / layout. |
| `manual/ManualItem.java`, `manual/client/ManualClient.java` | Item (right-click opens, sneak + right-click a block opens the page listing that block's item). |
| `src/test/.../architecture/ManualPagesTest.java` | Fails on: a key missing in any of the eight langs, an unknown See-also id, a duplicate page id, an item id with no item model (incl. build-generated models). |
| `.claude/skills/cio-manual/merge_manual_lang.py` | Writes text into all eight lang files after checking them (es_es derived from es_mx by `es_es_from_mx.py` when the JSON leaves it out; review its printout). |
| Paper/frame drawing | `ui/client/CreateStyle` (`paper`, wide `frame`, `scrollbar`, `arrow`); see `cio-create-style-ui`. |

## Data model (what to write in `PAGES`)

```java
page("my_page",                                   // id: lowercase_underscores, unique
     List.of(Category.INTEROPERABLE),             // tabs it is listed under (first = home tab)
     List.of("double_coupler"),                   // CIO item ids, no namespace; first = icon + sneak-click target
     List.of(Mods.POWER_GRID, Mods.ELECTRO_ENERGETICS), // header-card lamps (green/red) + amber footer if missing
     List.of("mini_grid_coupler", "wires"),       // See also: other page ids
     pins("pins", PinColor.CPG, PinColor.CEE),    // notes, in reading order
     text("flow", Paper.NOTE),
     text("why", Paper.STICKY),
     text("reverse", Paper.WARN),
     wide("overview", Paper.NOTE),                // spans both columns
     items("models", "telephone", "cpg_telephone")) // icon row, clickable to each item's page, + body
     // mods("group", "modid>pageId", ...)            // Compatibility List rows: lamp + text (keys .1, .2 like pins)
```

- **Categories**: `START`, `ELECTRO_ENERGETICS`, `COMPUTER_ENERGETICS`, `POWER_GRID`, `INTEROPERABLE`,
  `CLIMATE`, `FURNITURE`, `TEXEL_UTOPIA`, `EXPERIMENTAL` (= creative tab sections + Start). Sections
  get an automatic Overview page first (banner + every item the section lists); don't write one.
- **Papers** (pick by meaning): `NOTE` cream, the default; `STICKY` yellow, the one idea to remember
  / a clever use; `TIP` blue card, extras and good-to-know; `WARN` pink + hazard band, limits,
  things that burn out or break.
- **PinColor**: `POSITIVE` red, `NEGATIVE` black, `TAP` yellow, `FEED` green, `BREAKER` grey,
  `CPG` copper, `CEE` blue, `DATA` violet. One colour per pin row, in order.
- **Layout is automatic**: header card, then notes in two columns (shorter column first) when the
  board is wide, wide notes / ITEMS notes across; See also at the end. 4-6 notes per page reads best.
- **Badges**: wrap a page in `wip(page(...))` (amber "WIP" pill + a wide STICKY `wip` note first). WIP means
  "being worked on: testing and tweaks are ongoing, testers are looking for bugs", NEVER "not tried in a real
  game yet" (user rule 2026-11-20). Say what can still change and ask players to report problems) or `topic("icon_item", page(...))` or `icon("icon_item", page(...))` (icon only, no badge) (blue "Topic" pill; a mechanic, not a block,
  no `items`; the icon item is shown but not linked). Labels: `manual.badge.wip|topic[.long]`.
- **Compatibility List**: when CIO gains an integration, add a "modid>pageId" row to the `compatibility` page's
  `mods(...)` note for its group and the row text (`page.compatibility.<group>.<n>`) in all eight langs. A "show all
  integrations" toggle was rejected: missing mods' items can't render, so pictures would break.
- **Adding a language**: new lang file, a 40 x 26 flag at `textures/gui/manual/flags/<code>.png` (pixel art,
  generator in the session scratchpad was PIL), `flag("<code>")` on the `languages` page, and its native
  `page.languages.<code>.title/.body` copied unchanged into EVERY lang file; add the code to `LANGS` in
  merge_manual_lang.py and ManualPagesTest.
- **Settings tab** (Category.SETTINGS, no creative section): the written `settings` intro page, then one page per
  `CIOConfig` section GENERATED at class init (`config_<section>`, NoteKind.CONFIG notes reading the live spec:
  name/tooltip = the config's own translation keys, now/default/range/restart type, yellow paper when changed,
  a key that opens NeoForge's ConfigurationScreen). New config options appear by themselves; nothing to write.
- **BUTTONS note** (`buttons(id, paper)`, only the Generator Balance page uses it): title + body + three big keys whose labels are `.1`-`.3` like pin rows; the screen block sends `GeneratorBalanceSetPacket`. A page id in `ManualPages.NEEDS_ALL_REQUIRES` is hidden unless every mod on its header card is installed.
- **Sidebar order**: a tab lists its own pages (first category = that tab) in `PAGES` order, then pages
  cross-listed from other tabs.
- **Visibility**: a page shows if `items` is empty or any listed item is registered (so mod-gated
  pages hide themselves); a tab shows if its section lists items or has a visible page.
- **Items**: a bare name is a CIO item (must have an item model; the test checks). A full `mod:item` id is another
  mod's item (not checked): use it for third-party mod pages, so the page hides itself without that mod, sneak-click on
  that mod's block opens it, and `items(...)` rows show that mod's blocks. `items(id, Paper.STICKY, ...)` puts a row on
  other paper (secrets on STICKY).
  `pageForItem` returns the
  FIRST page listing an item, so list an item in `items` of one page only; elsewhere use an
  `items(...)` note (icons there link to the item's own page).

## Lang keys (all under `createinteroperable.manual.`)

| Key | For |
|---|---|
| `page.<id>.title` / `page.<id>.summary` | Header card (summary: one sentence). |
| `page.<id>.<note>.title` + `.body` | TEXT and ITEMS notes. |
| `page.<id>.<note>.title` + `.1`, `.2`, ... | PINS notes: one key per pin row, in order. |
| `category.<id>` / `category.<id>.blurb` | Tab label (short!) / overview text. Exist already for all categories. |

UI keys already exist (`title`, `search_hint`, `footer.*`, `open_page`, `coming_soon.*`, `item.*`, ...):
don't add new ones unless the screen code changes.

## Writing rules (the text is player-facing and in eight languages: es_es = Spain, es_mx = Latin America, pl_pl = Polish)

- Short sentences, second person, present tense; say what to click and what happens. A body is
  ~25-70 words. Numbers come from the code (ratings, volts, ranges); verify, don't recall.
- `\n` splits paragraphs; a paragraph starting `- ` is a bullet (no blank line between bullets;
  a plain paragraph after another gets one). `_words_` highlight (accent ink): controls, item
  names, key terms. **Never use `_` for anything else**: the merge script rejects odd counts.
- Pin rows: `"_+_: power in, about 12 V. Above 20 V the phone overheats."` - highlighted pin name,
  colon, what it does.
- Don't translate mod names (Power Grid, Electro Energetics, Pantographs & Wires, CC: Tweaked,
  ComputerCraft CEE Addon, Simple Voice Chat), CPG/CEE, or Lua commands (`_help telephone_`).
- Use each language's established block names (glossary below, or grep that lang file for
  `block.createinteroperable.<id>`); French puts a space before `: ; ? !`, Russian uses «», German and Polish „”.

## Workflow (token-cheap order)

1. Facts: read the block's code / its memory note / `en_us.json` tooltip keys for the item, not the screen.
2. Add the `page(...)` to `PAGES` (Edit, near the matching `// ---` comment) and link it from 1-2
   related pages' `related` lists.
3. Write one JSON in the scratchpad: `{"en_us": {...}, "pt_br": {...}, "ru_ru": {...}, "fr_fr": {...}, "es_mx": {...}, "de_de": {...}, "pl_pl": {...}}`
   with short keys (`"page.my_page.title"`). Run
   `PYTHONIOENCODING=utf-8 python .claude/skills/cio-manual/merge_manual_lang.py <file> --dry-run`, then without `--dry-run`.
4. Build (`./gradlew build --offline`, JDK setup in `cio-index` topic `build-env`): runs `ManualPagesTest` + `LangKeysTest`. Deploy per the deploy memory.
5. Update the **Pages** table below and the `interoperable-manual` memory note.

Template (en_us half; the other five mirror its keys):
```json
{"en_us": {
  "page.my_page.title": "Thing",
  "page.my_page.summary": "One sentence on what it is for.",
  "page.my_page.pins.title": "Its pins",
  "page.my_page.pins.1": "_+_: power in, 120 V.",
  "page.my_page.use.title": "Using it",
  "page.my_page.use.body": "Right-click the _front_ to open its panel.\n- First step.\n- Second step.",
  "page.my_page.limits.title": "Mind the rating",
  "page.my_page.limits.body": "Above _10 kW_ it smokes."
}}
```

## Pages (keep current)

Every creative-tab item is covered (63 items, checked 2026-11-14). New items need a page or a
place in an existing page's `items`.

| id | Tabs | Items (first installed = icon) | Requires |
|---|---|---|---|
| welcome | START | interoperable_manual | - |
| wires | START | - | - |
| generator_balance (TOPIC, icon double_coupler; START + INTEROPERABLE; hidden unless PG + CEE: `ManualPages.NEEDS_ALL_REQUIRES`; has the BUTTONS note) | START, INTEROPERABLE | - | PG, CEE |
| simple_voice_chat | START | - | SVC |
| compatibility (MODS notes: every integration with installed/missing lamps) | START | - | - |
| languages ("Supported Languages": one FLAG note per locale) | START | - | - |
| pantographs (WIP: Headspans + Spanish Cantilevers catenaries still being tested) | START, INTEROPERABLE | - | PnW, CEE |
| grid_coupler | INTEROPERABLE | double_coupler | PG, CEE |
| mini_grid_coupler | INTEROPERABLE | mini_grid_coupler | PG, CEE |
| telephones | INTEROPERABLE, POWER_GRID, ELECTRO_ENERGETICS | telephone, cpg_telephone, cee_telephone | - |
| pipes_n_physics | INTEROPERABLE, CLIMATE | - | PnP |
| crn_displays (Create Railways Navigator) | INTEROPERABLE, FURNITURE | createrailwaysnavigator:advanced_display, ... (7 shapes) | - |
| rectifiers (WIP; `versions` WARN note: supported CEE 1.1.4 + 1.2.0 dev build 132, 0.1.406) | ELECTRO_ENERGETICS, INTEROPERABLE | cee_rectifier, cee_coupling_rectifier | CEE |
| utility_poles | ELECTRO_ENERGETICS, POWER_GRID | utility_pole, cpg_utility_pole | - |
| pole_fittings | ELECTRO_ENERGETICS, POWER_GRID | utility_pole, cpg_utility_pole | - |
| power_kits | ELECTRO_ENERGETICS, POWER_GRID | deb_rectifier(_tier1/_tier3), cee_deb_rectifier(_tier1/_tier3) | - |
| industrial_kit | ELECTRO_ENERGETICS, POWER_GRID | deb_rectifier_tier4, cee_deb_rectifier_tier4 | - |
| streetlights | ELECTRO_ENERGETICS, POWER_GRID | cee_streetlight, cpg_streetlight | - |
| letterino (notes chain, screen, size, fonts, panels, power; 0.1.334) | ELECTRO_ENERGETICS | letterino | CEE |
| cee_connectors ("Additional Connectors") | ELECTRO_ENERGETICS | cee_mini_connector | - |
| cpg_connectors ("Additional Connectors") | POWER_GRID | cpg_double_connector | - |
| embedded_connectors | ELECTRO_ENERGETICS, POWER_GRID | cee/cpg_embedded_connector, cee/cpg_large_embedded_panel | - |
| compact_transformer | ELECTRO_ENERGETICS | cee_mini_transformer | CEE |
| three_phase_transformers | ELECTRO_ENERGETICS, EXPERIMENTAL | cee_style_tri_phase_transformer, cee_tri_phase_transformer(_large) | CEE |
| inverters (WIP; `versions` WARN note: dev vs stable sign-flip story, supported CEE 1.1.4 + 1.2.0 dev build 132, 0.1.406) | ELECTRO_ENERGETICS, EXPERIMENTAL (never TEXEL_UTOPIA: the CIO Inverter moved to Experimental 2026-11-14) | cee_style_inverter, cee_inverter | CEE |
| uv_bulb | POWER_GRID | uv_light_bulb | PG |
| ir_bulb | POWER_GRID | ir_light_bulb | PG |
| radio_telephone | COMPUTER_ENERGETICS | radio_telephone | CEE, CC, addon |
| interconnect (Radio Telephone Exchange; id kept) | COMPUTER_ENERGETICS | comms_relay | CEE, CC, addon |
| microphone (WIP) | COMPUTER_ENERGETICS | microphone | CEE, CC, addon |
| radio_goggles | COMPUTER_ENERGETICS | radio_goggles | CEE, CC, addon |
| radio_bling (WIP; pins, knobs, kit, gauge; 0.1.452) | COMPUTER_ENERGETICS | radio_bling | CEE, CC, addon |
| steam_outlet (WIP) | CLIMATE | steam_outlet | - |
| copycat_pipe_casing | CLIMATE | copycat_pipe_casing | - |
| flooring_copycat (use, halves, rooms, wrench, glass TIP; 0.1.467) | CLIMATE | flooring_copycat | - |
| embedded_valve (icon copycat_pipe_casing; the valve has no item) | CLIMATE | - | - |
| heating_cooling (TOPIC + WIP, icon thermostat; 0.1.356 doors, refresh, capacity-vs-volume examples) | CLIMATE | - | - |
| plumbing (TOPIC, icon copycat_pipe_casing) | CLIMATE, FURNITURE, INTEROPERABLE | - | - |
| steam_hearth (WIP) | CLIMATE | multi_radiator_north | - |
| water_outlet (WIP) | CLIMATE | multi_radiator_south | - |
| air_conditioning (WIP, "Air Conditioning & HVAC", 0.1.333: lines, stacks, tiers by COP, Reversing Valves, pipes, buckets) | CLIMATE | aircon_motor_bottom, cee_aircon_motor_bottom, aircon_intake, aircon_venter, steam/hot_air/cold_air_bucket | - |
| heat_pump (WIP, "Heat Pumps & Duct Heaters", 0.1.333: valve, COP vs cold, defrost, outdoor air, feed + 125 A limit, worked example, steam comparison) | CLIMATE | duct_heater, cee_duct_heater | - |
| thermostat (WIP; 0.1.356 status, MAP colours, leaks, turbo, efficiency) | CLIMATE | thermostat | - |
| furniture_power (TOPIC, icon deb_rectifier) | FURNITURE | - | - |
| refurbished_furniture | FURNITURE | refurbished_furniture:light_fridge, ... | RF |
| shared_cookware ("Shared Cookware": stove as hob, foreign vessels, RF pan elsewhere, Brewery oven, why the cooktop vanishes, oven bakes only potato/pizza/sea salt; 0.1.442) | FURNITURE | refurbished_furniture:frying_pan | RF |
| mod_rules (TOPIC, icon refurbished_furniture:light_stove, "Cooking Rules": supported furniture mods' own recipes/rules (RF oven/pan/microwave/toaster/freezer/cutting board, stove vs grill fuel, Let's Do heat/bowl/Brew Oven, FD heat/bowl), not CIO bugs; facts from the jars 2026-11-25; 0.1.443) | FURNITURE | - | - |
| urban_decor | FURNITURE | urban_decor:washing_machine, ... | - |
| letsdo_furniture | FURNITURE | furniture:lamp_white, ..., furniture:gramophone | - |
| beachparty | FURNITURE | beachparty:radio, beachparty:mini_fridge | - |
| candlelight | FURNITURE | candlelight:lamp | - |
| alpine_whispers | FURNITURE | alpinewhispers:fairy_lights, ... | - |
| another_furniture | FURNITURE | another_furniture:white_lamp, ... | - |
| bibliocraft | FURNITURE | bibliocraft:oak_fancy_crafter, ... | - |
| idens_decor | FURNITURE | iden_decor:computer, ... | Iden |
| vista (WIP) | FURNITURE | vista:television | - |
| waterframes | FURNITURE | waterframes:frame, ... | RF |
| electric_switches | FURNITURE | the 10 electric_* Iden twins | Iden's Decor |
| traffic_light | TEXEL_UTOPIA | cee_traffic_signal | CEE |
| train_signal | TEXEL_UTOPIA | cee_flaresley_signal | CEE |
| searchlight_signal | TEXEL_UTOPIA | cee_searchsley_signal | CEE |
| indicator_signal | TEXEL_UTOPIA | cee_topsley_signal | CEE |
| tps_signal (IV rubberbanding WARN, wait-at-town STICKY, pairing ITEMS, aspects, averaging; 0.1.480) | TEXEL_UTOPIA | texelutopia:cee_tpsley_signal | CEE |
| crossing_light | TEXEL_UTOPIA | cee_crossingsley_signal | CEE |
| simple_window (place, wide = 3x3 note, cottage, recolour, style, pillars, open, climate; 0.1.463) | TEXEL_UTOPIA | simple_window_2x3, simple_window_3x3, simple_window_2x3_cottage, simple_window_3x3_cottage | - |
| simple_door (place, recolour, leaf, dye, style, open, climate; 0.1.466) | TEXEL_UTOPIA | simple_door_3x4 | - |
| mini_display_link | EXPERIMENTAL | mini_display_link | - |

Coverage check (run after adding items): every id in `CIOCreativeTab.add` calls should appear in
`PAGES`; a quick script compares the item ids against the quoted strings after `PAGES = List.of(`.
Where facts came from: item tooltips in `en_us.json` (e.g. `inverter.item.*`, `uv_bulb.tooltip.*`,
`traffic_signal.item.*`), class docs, `DebTier` (kit taps/caps), and the memory notes per feature.

## Glossary: names already used in the lang files

| en_us | pt_br | ru_ru | fr_fr | es_mx | de_de | pl_pl |
|---|---|---|---|---|---|---|
| Interoperable Manual | Manual Interoperável | Интероперабельный справочник | Manuel interopérable | Manual interoperable | Interoperables Handbuch | Podręcznik interoperacyjny |
| Grid Coupler | Acoplador de Rede | Сетевой соединитель | Coupleur de réseau | Acoplador de red | Netzkoppler | Sprzęgło sieciowe |
| Compact Grid Coupler (id `mini_grid_coupler`; was "Mini Grid Coupler" until 0.1.425) | Acoplador de Rede Compacto | Компактный сетевой соединитель | Coupleur de réseau compact | Acoplador de red compacto | Kompakt-Netzkoppler | Kompaktowe sprzęgło sieciowe |
| Interoperable Telephone | Telefone Interoperável | Интероперабельный телефон | Téléphone interopérable | Teléfono interoperable | Interoperables Telefon | Telefon interoperacyjny |
| Radio Telephone | Radiotelefone | Радиотелефон | Radiotéléphone | Radioteléfono | Funktelefon | Radiotelefon |
| Radio Telephone Exchange | Central Telefônica de Rádio | Радиотелефонный коммутатор | Central radiotéléphonique | Central Telefónica de Radio | Funktelefon-Vermittlung | Radiotelefoniczna centrala |
| Utility Pole | Poste de Energia | Столб ЛЭП | Poteau électrique | Poste eléctrico | Strommast | Słup energetyczny |
| junction box / cross-arm | caixa de junção / cruzeta | распределительная коробка / траверса | boîtier de jonction / traverse | caja de conexiones / cruceta | Verteilerkasten / Traverse | skrzynka przyłączowa / poprzecznik |
| Tap (phone pin) | Derivação | Ответвление | Prise | Toma | Abgriff | Odczep |
| Call Feed / Call Breaker | Saída de Chamada / Disjuntor de Chamada | Выход вызова / Выключатель вызова | Sortie d'appel / Disjoncteur d'appel | Salida de llamada / Interruptor de llamada | Anrufausgang / Anrufschalter | Zasilanie połączenia / Wyłącznik połączenia |
| Auto-answer | Atendimento Automático | Автоответ | Réponse automatique | Respuesta automática | Automatische Annahme | Autoodbieranie |
| Keep chunk loaded | Manter chunk carregado | Держать чанк загруженным | Garder le chunk chargé | Mantener chunk cargado | Chunk geladen halten | Utrzymuj chunk wczytany |
| Peripheral Cable | Cabo de Periférico | периферийный кабель | câble de périphérique | cable de periférico | Peripheriekabel | kabel peryferyjny |
| pin / wire / node | pino / fio / nó | контакт / провод / узел | broche / fil / nœud | pin / cable / nodo | Pin / Draht / Knoten | pin / przewód / węzeł |
| Power Kit (item names) | Kit de Energia | энергокомплект | Kit d'alimentation | Kit de energía | Strom-Kit | zestaw zasilający |
| Streetlight | Luminária Pública | Уличный фонарь | Lampadaire | Luminaria pública | Straßenlaterne | Latarnia uliczna |
| Steam Hearth / Steam Outlet | Lareira a Vapor / Saída de Vapor | Паровой очаг / Паровой выпуск | Foyer à vapeur / Sortie de vapeur | Hogar de vapor / Salida de vapor | Dampfherd / Dampfauslass | Palenisko parowe / Wylot pary |
| Aircon Venter | Difusor | Воздуховод | Diffuseur | Difusor | Klimaanlagenauslass | Nawiew klimatyzacji |
| Reversing Valve / HVAC Unit | Válvula Reversora / Unidade HVAC | Четырёхходовой клапан / ОВК-установка | Vanne d'inversion / Unité CVC | Válvula inversora / Unidad HVAC | Umkehrventil / HLK-Anlage | Zawór czterodrogowy / jednostka HVAC |
| Duct Heater | Aquecedor de Duto | Канальный нагреватель | Batterie électrique de gaine | Calentador de ducto | Kanalheizregister | Nagrzewnica kanałowa |
| Inverter / Rectifier | Inversor / Retificador | Инвертор / Выпрямитель | Onduleur / Redresseur | Inversor / Rectificador | Wechselrichter / Gleichrichter | Falownik / Prostownik |
| 3-Phase Transformer | Transformador Trifásico | Трёхфазный трансформатор | Transformateur triphasé | Transformador Trifásico | Drehstromtransformator | Transformator trójfazowy |
| Traffic Light / Train Signal | Semáforo / Sinal ferroviário | Светофор / Ж/д светофор | Feu de circulation / Signal ferroviaire | Semáforo / Señal ferroviaria | Ampel / Zugsignal | Sygnalizator drogowy / Semafor kolejowy |
| goggles | óculos | очки | lunettes | gafas | Brille | gogle |
| right-click / sneak | clique direito / agachado | ПКМ / присесть | clic droit / accroupi | clic derecho / agachado | Rechtsklick / schleichen | prawy przycisk / skradanie |
| wrench | chave inglesa | ключ | clé | llave | Schraubenschlüssel | klucz |

## When the screen itself must change

New note kind: add to `NoteKind`, a builder in `ManualPages`, a `case` in `ManualScreen.layout()`
and a `Block` subclass (measure: set `w`, `h`; draw: `CreateStyle.paper(...)` then content; optional
`click` / `tooltip`). Keep `allKeys()` in step so the test covers its keys. Screen conventions are
in `cio-create-style-ui`.
