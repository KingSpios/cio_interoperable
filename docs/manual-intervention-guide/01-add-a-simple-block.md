# 01 · Add a simple block

**Goal:** a plain, solid, decorative block called **Brass Tile** (`brass_tile`). It needs no power, has no block entity, and only Create has to be installed for it to work. You can mine it with a pickaxe, it drops itself, it can be crafted, and it shows up in CIO's creative tab.

---

## The big picture: what a "block" really is

In Minecraft a block is not one thing. It is several separate pieces that only agree with each other because they share the same **id** (`createinteroperable:brass_tile`):

| Piece | Where | What it does |
|---|---|---|
| 1. **Block** | Java, `CIOBlocks.java` | The block's behaviour in the world: hardness, sound, shape, logic |
| 2. **Item** | Java, `CIOItems.java` | The thing you hold in your hand and in inventories (a `BlockItem` places the block) |
| 3. **Creative tab entry** | Java, `CIOCreativeTab.java` | Lists the item in CIO's tab |
| 4. **Blockstate** | `assets/.../blockstates/brass_tile.json` | Picks which model to draw for each *state* of the block |
| 5. **Block model** | `assets/.../models/block/brass_tile.json` | The 3D shape + which textures go on which faces |
| 6. **Item model** | `assets/.../models/item/brass_tile.json` | How the item looks in inventories and in your hand |
| 7. **Texture** | `assets/.../textures/block/brass_tile.png` | The pixels |
| 8. **Lang** (×8 files) | `assets/.../lang/*.json` | The name players read |
| 9. **Loot table** | `data/.../loot_table/blocks/brass_tile.json` | What drops when it's broken |
| 10. **Mineable tag** | `data/minecraft/tags/block/mineable/pickaxe.json` | Which tool breaks it quickly |
| 11. **Recipe** | `data/.../recipe/crafting/brass_tile.json` | How to craft it (optional) |

That is **3 Java edits + 8 new files + 8 lang edits + 1 tag edit**.

> **The most common beginner mistake** is to get one id slightly wrong, e.g. `brass_tile` in Java and `brasstile` in a JSON file. Minecraft does not crash. You just get a purple-black checkerboard, an untranslated name like `block.createinteroperable.brass_tile`, or a block that drops nothing. When something looks wrong, check the spelling of the id in every file first.

`assets/...` below means `src/main/resources/assets/createinteroperable/`, and `data/...` means `src/main/resources/data/createinteroperable/`.

---

## Step 1: Register the block (Java)

Open `src/main/java/com/cio/createinteroperable/CIOBlocks.java`. This is the registry for **core** blocks, the ones that need no optional mod. Next to the existing entries (look at `STEAM_OUTLET`), add:

```java
public static final DeferredBlock<Block> BRASS_TILE = BLOCKS.register("brass_tile",
        () -> new Block(BlockBehaviour.Properties.of()
                .mapColor(MapColor.TERRACOTTA_YELLOW)   // colour on maps
                .strength(2.0f, 6.0f)                   // hardness, blast resistance (stone is 1.5, 6)
                .sound(SoundType.COPPER)                // footstep/break sounds
                .requiresCorrectToolForDrops()));       // drops only when mined with the right tool
```

Add any imports your editor says are missing: `net.minecraft.world.level.block.Block`, `...block.SoundType`, `...block.state.BlockBehaviour`, `...material.MapColor`, `net.neoforged.neoforge.registries.DeferredBlock`.

**What is going on here:**

- `BLOCKS` is a NeoForge `DeferredRegister`. You don't create the block right away; you hand over a *recipe for creating it* (the `() -> new Block(...)` lambda). NeoForge calls it later, at the moment the game is ready for blocks. That's why the field is a `DeferredBlock<Block>` and not a `Block`: call `BRASS_TILE.get()` when you need the real object.
- The string `"brass_tile"` is the id. It must be lower case, with underscores and no spaces.
- A plain `new Block(...)` is enough for a full cube with no behaviour. When you need behaviour (a facing direction, a click action), you write your own class, `class BrassTileBlock extends Block`, and use `new BrassTileBlock(...)` here instead.
- `requiresCorrectToolForDrops()` only makes sense together with the mineable tag in Step 9. Without the tag, *no* tool counts as correct and the block never drops anything.

You don't need to touch `CreateInteroperable.java`: it already calls `CIOBlocks.register(modEventBus)`, which registers everything in `BLOCKS`.

## Step 2: Register the item (Java)

Open `CIOItems.java` and add:

```java
public static final DeferredItem<BlockItem> BRASS_TILE = ITEMS.registerSimpleBlockItem(
        "brass_tile", CIOBlocks.BRASS_TILE);
```

`registerSimpleBlockItem` creates a `BlockItem`: an item which, when used, places that block. Block and item use **the same id**. Minecraft relies on this match to find the item's name and model.

## Step 3: Put it in the creative tab (Java)

CIO has exactly **one** creative tab, split into sections. Open `CIOCreativeTab.java`, find the `static` block that lists core items (around line 150: `add(Section.CLIMATE, CIOItems.STEAM_OUTLET);`), and add:

```java
add(Section.FURNITURE, CIOItems.BRASS_TILE);
```

The sections are `ELECTRO_ENERGETICS`, `COMPUTER_ENERGETICS`, `POWER_GRID`, `INTEROPERABLE`, `CLIMATE`, `FURNITURE` and a few more (see `enum Section`). Within a section, items appear in the order they were added.

Java is done. Everything from here on is resource files.

## Step 4: The blockstate

Create `assets/.../blockstates/brass_tile.json`:

```json
{
  "variants": {
    "": { "model": "createinteroperable:block/brass_tile" }
  }
}
```

A blockstate file maps *states* to *models*. Our block has no properties (no facing, no on/off), so it has exactly one state, written as the empty string `""`.

Look at `blockstates/steam_outlet.json` to see what a block with properties looks like: one entry per combination, e.g. `"facing=east,open=false": { "model": "...", "y": 90 }`, where `"y": 90` rotates the model 90° around the vertical axis. You don't need a separate model for each direction.

## Step 5: The block model

Create `assets/.../models/block/brass_tile.json`:

```json
{
  "parent": "minecraft:block/cube_all",
  "textures": {
    "all": "createinteroperable:block/brass_tile"
  }
}
```

`cube_all` is a vanilla template: a full cube with the same texture on all six faces. Other useful parents:

| Parent | Texture keys | Use for |
|---|---|---|
| `minecraft:block/cube_all` | `all` | Same texture everywhere |
| `minecraft:block/cube_column` | `end`, `side` | Logs and pillars |
| `minecraft:block/cube_bottom_top` | `top`, `bottom`, `side` | Different top and bottom |
| `minecraft:block/orientable` | `front`, `side`, `top` | A face that points somewhere |

**Shapes that are not full cubes** are modelled in [Blockbench](https://www.blockbench.net/) (File → New → Java Block/Item, then File → Export → Block/Item Model). That gives you a JSON with an `"elements"` list of boxes, each with `from`/`to` coordinates in pixels (0–16) and a texture per face. Most CIO models are made that way (open `models/block/steam_outlet.json` for an example). Three things to know:

- Keep every `from`/`to` between 0 and 16 (house rule 3).
- If the texture has transparent pixels (glass, grilles), add `"render_type": "minecraft:cutout"` (or `"minecraft:translucent"` for semi-transparent) at the top level of the model. Without it, transparent pixels draw black.
- A shape that isn't a full cube also needs `.noOcclusion()` in the Java properties. Otherwise the neighbouring blocks' faces are culled and you can see through the world. You'll also want to override `getShape` in your own block class so the outline and collision match the model.

## Step 6: The item model

Create `assets/.../models/item/brass_tile.json`:

```json
{
  "parent": "createinteroperable:block/brass_tile"
}
```

The item simply reuses the block model, and vanilla's block display settings make it look like a little 3D cube in the inventory. When a custom-shaped model looks too big, too small or badly angled in the inventory, add a `"display"` section: `models/item/steam_outlet.json` shows the `gui` rotation/translation/scale CIO uses.

## Step 7: The texture

Create `assets/.../textures/block/brass_tile.png`:

- **16×16 pixels**, PNG, RGBA. (Larger sizes such as 32×32 work but don't match Minecraft's style.)
- Draw it in anything: Aseprite, Paint.NET, Blockbench's paint mode, or Krita with the pixel brush.
- Fully transparent pixels need a `render_type` in the model (Step 5).
- **Animated textures:** stack the frames vertically (16×64 = 4 frames) and add `brass_tile.png.mcmeta` next to it containing `{"animation": {"frametime": 4}}`.

The path in the model, `createinteroperable:block/brass_tile`, is short for `assets/createinteroperable/textures/block/brass_tile.png`. The `textures/` prefix and the `.png` are implied.

## Step 8: The name, in eight languages

Open each file in `assets/.../lang/` (`en_us`, `de_de`, `es_es`, `es_mx`, `fr_fr`, `pl_pl`, `pt_br`, `ru_ru`) and add one line:

```json
"block.createinteroperable.brass_tile": "Brass Tile",
```

Use the translated name in each file (`"Brasilfliese"` in `de_de`, `"Ladrilho de Latão"` in `pt_br`, ...).

- The key format is always `block.<modid>.<id>`. Items that are not blocks use `item.<modid>.<id>`.
- Mind the JSON commas: every line except the last needs one. One stray comma breaks the whole file, and then *every* CIO name shows as a raw key. (The game log says which file failed to parse.)
- No test checks this. The `LangKeysTest` unit test checks only strings used through `Lang.component(...)` in Java, and only against `en_us`. If you forget a language, nothing fails and players of that language see `block.createinteroperable.brass_tile`.

## Step 9: Make it mineable

Open `src/main/resources/data/minecraft/tags/block/mineable/pickaxe.json` (use `axe.json` for wooden things) and add an entry to `"values"`:

```json
{ "id": "createinteroperable:brass_tile", "required": false }
```

This file lives under `data/minecraft/`, not `data/createinteroperable/`, because we are *adding to vanilla's* tag. `"replace": false` at the top keeps other mods' entries. `"required": false` means "don't fail if this block doesn't exist", which matters for blocks that only register when an optional mod is installed.

If the block should need at least a stone or iron pickaxe, also list it in `data/minecraft/tags/block/needs_stone_tool.json` (or `needs_iron_tool.json`). CIO doesn't have those files yet, so create one with the same layout as `pickaxe.json`.

## Step 10: The loot table

Create `data/.../loot_table/blocks/brass_tile.json`:

```json
{
  "type": "minecraft:block",
  "pools": [
    {
      "rolls": 1.0,
      "bonus_rolls": 0.0,
      "entries": [ { "type": "minecraft:item", "name": "createinteroperable:brass_tile" } ],
      "conditions": [ { "condition": "minecraft:survives_explosion" } ]
    }
  ],
  "random_sequence": "createinteroperable:blocks/brass_tile"
}
```

This means "drop one Brass Tile item, unless the block was destroyed by an explosion that rolled it away". **Without this file the block drops nothing**, and that failure is silent. In 1.21 the folder is `loot_table` (singular); older tutorials say `loot_tables`.

Some of CIO's existing loot tables carry an extra `neoforge:conditions` block that checks an optional mod is loaded. A core block doesn't need it.

## Step 11: A recipe (optional)

Create `data/.../recipe/crafting/brass_tile.json`. The `crafting/` subfolder is only CIO's way of keeping things tidy:

```json
{
  "type": "minecraft:crafting_shaped",
  "category": "building",
  "pattern": [
    "BB",
    "BB"
  ],
  "key": {
    "B": { "item": "create:brass_sheet" }
  },
  "result": { "id": "createinteroperable:brass_tile", "count": 4 }
}
```

- In 1.21 the folder is `recipe` (singular), and the result uses `"id"`, not `"item"`.
- Ingredients can name a tag instead of an item: `{ "tag": "c:plates/brass" }`.
- Add the recipe to `recipes.md` in the repo root too. It's the human-readable list of all of CIO's recipes.

## Step 12: Build and test

```bash
./gradlew build > build.log 2>&1; echo "EXIT=$?" >> build.log; tail -5 build.log
```

Copy `build/libs/createinteroperable-<version>-experimental.jar` into the test instance's `mods` folder, start the game, then check:

- [ ] The Furniture section of CIO's creative tab shows **Brass Tile**, with its texture and real name.
- [ ] It places as a full textured cube, and the faces next to it aren't missing.
- [ ] A pickaxe breaks it quickly and it drops itself; breaking it by hand drops nothing (`requiresCorrectToolForDrops`).
- [ ] Four brass sheets in a 2×2 grid craft four tiles.
- [ ] Switch the game language to one other language and check the name.

## When it goes wrong

| You see | Cause |
|---|---|
| Purple-black checkerboard **block** | The model can't find its texture: wrong path in `"textures"`, or the PNG is in the wrong folder |
| Purple-black checkerboard **cube in the inventory** | The item model is missing or misnamed (`models/item/<id>.json`) |
| Block is invisible, or the game log says `Unable to load model` | The blockstate file is missing, misnamed, or has a JSON error |
| Name shows as `block.createinteroperable.brass_tile` | The lang key is missing in that language, or the lang file has a JSON error |
| Breaks slowly, drops nothing | The mineable tag is missing (Step 9), combined with `requiresCorrectToolForDrops` |
| Breaks fine, drops nothing | The loot table is missing or misnamed (Step 10) |
| Not in the creative tab | You forgot Step 3 |
| You can see through the world around it | Not a full cube but no `.noOcclusion()` (Step 5) |

**Tip:** the game log (`logs/latest.log` in the instance) lists every missing model, texture and broken JSON at startup. Search it for `createinteroperable` before debugging anything by eye.

## Where to go next

- A block that **faces** the player: write your own block class with a `FACING` property (`createBlockStateDefinition` + `getStateForPlacement`), then rotate the model in the blockstate with `"y"`. `SteamOutletBlock` is a compact example.
- A block that **does something**: [02 · CEE lamp](02-cee-lamp-emissive-godrays.md) covers Electro Energetics power, a lit state and a renderer.
