# Manual Intervention Guide

Step-by-step lessons for making changes to Create: Interoperable (CIO) **by hand**: no AI, no generators, just you, an editor and Gradle.

Each guide covers one kind of change: the files you need, where they go, what each one does, and how to check the result. Guides stand alone, so read whichever one matches your change. Where a step is already explained in another guide, the guide links to that section instead of repeating it. The examples are real: every pattern is copied from code that already ships in this repo, and the guide names the file it came from so you can read the original.

## Guides

| # | Guide | Covers |
|---|---|---|
| 01 | [Add a simple block](01-add-a-simple-block.md) | Every piece a block needs: registration, creative tab, blockstate, models, texture, lang, mineable tag, loot table, recipe |
| 02 | [Add a CEE lamp with an emissive face and god rays](02-cee-lamp-emissive-godrays.md) | Electro Energetics wire nodes and devices, lit blockstates, block light, a block entity renderer, full-bright faces, additive god rays |

## Before you start

**Where things live**

```
src/main/java/com/cio/createinteroperable/      Java code (package com.cio.createinteroperable)
src/main/resources/assets/createinteroperable/  Client resources: blockstates, models, textures, lang, sounds
src/main/resources/data/createinteroperable/    Server data: loot tables, recipes, our own tags
src/main/resources/data/minecraft/tags/         Vanilla tags we add to (e.g. which tool mines a block)
```

- Mod id: `createinteroperable`. Every resource location you write starts with it, e.g. `createinteroperable:block/my_block`.
- Minecraft 1.21.1, NeoForge. Nothing is data-generated; every JSON file is written by hand.
- **One rule decides where Java code goes.** If your content needs only Minecraft + Create, it goes in the *core* registries (`CIOBlocks`, `CIOItems`, ...). If it needs an optional mod (Power Grid, Electro Energetics, Crayfish, ...), it goes in that mod's *module* (`modules/ElectroEnergeticsModule.java`, ...) and in a package named after the mod (`cee/`, `cpg/`, ...). CIO must load with only Create installed, and the `LoadSafetyTest` unit test fails the build if a core class touches an optional mod.

**Building**

Use Git Bash in `C:\JavaProjects\CIO`:

```bash
export JAVA_HOME="/c/Users/nunes/.jdks/corretto-17.0.5"
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew build > build.log 2>&1; echo "EXIT=$?" >> build.log
tail -5 build.log          # look for BUILD SUCCESSFUL, and EXIT=0
```

- Gradle downloads its own JDK 21 to compile with; JDK 17 only runs Gradle itself.
- `build` also runs the unit tests (`LoadSafetyTest`, `LangKeysTest`, ...).
- The jar lands in `build/libs/`. Copy the `-experimental` jar into the `mods` folders of the test instances.
- Don't pipe Gradle into `tail` without `set -o pipefail`: you'll see `tail`'s exit code and miss a failed build.

**House rules** (the project owner's, and they apply to hand-written changes too)

1. Every player-facing string goes into **all eight** lang files (`en_us`, `de_de`, `es_es`, `es_mx`, `fr_fr`, `pl_pl`, `pt_br`, `ru_ru`).
2. All of CIO's items share **one creative tab**; add yours to a section of it, never make a new tab.
3. A block's model parts and its wire nodes stay inside its own 1×1×1 space. Purely decorative glow or bleed with no collision and no pins may reach outside.
4. Item tooltips stay short, and details go behind Shift (`CIOTooltips`).
5. Work on the `experimental` branch.

## Writing a new guide

- Name it `NN-short-title.md` and add a row to the table above.
- List what needs to be done, step by step, with the real file paths. Leave out time and difficulty estimates.
- When a step is already explained in another guide, link to that section (`[01 §8](01-add-a-simple-block.md#step-8-the-name-in-eight-languages)`) instead of repeating it.
- Copy patterns from code that ships, name the source file, and compile-check any Java you show.
