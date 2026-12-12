# 02 · Add a CEE lamp with an emissive face and god rays

**Goal:** a **CEE Wall Lamp** (`cee_wall_lamp`) that hangs on a wall and has two Electro Energetics wire pins. It's a 120 V / 40 W load. Its brightness follows the voltage, it emits real block light, its glass glows at full brightness even in the dark, and soft light rays fan out in front of it.

**Explained elsewhere:** the parts every block has (item model, lang, loot table, mineable tag, recipe) are only listed here, each with a link to the section of [01 · Add a simple block](01-add-a-simple-block.md) that explains it.

**Copied from:** CIO's CEE Streetlight (`streetlight/` package). When this guide leaves something out, that's the full-featured original to read.

---

## The big picture

A powered lamp is four Java classes and three "glow" models on top of an ordinary block:

```
                     ┌──────────────────────────── server ───────────────────────────┐
  CEE wire ──► pins ─┤ WallLampBlock        nodes 0 and 1, blockstate FACING + LIGHT │
                     │ WallLampDevice       a 360 Ω resistor in CEE's circuit; reads  │
                     │                      the volts each tick, sets LIGHT 0-15      │
                     │ WallLampBlockEntity  exists only so a renderer can attach      │
                     └───────────────────────────────────────────────────────────────┘
                     ┌──────────────────────────── client ───────────────────────────┐
                     │ block model          the lamp body, lit by the world as usual  │
                     │ WallLampRenderer     draws "lit glass" at full brightness and  │
                     │                      the god rays with additive blending       │
                     └───────────────────────────────────────────────────────────────┘
```

**Why so many pieces?**

- **The Block** is what you place. It tells CEE where the wire pins are.
- **The Device** is the electrical side. CEE doesn't simulate blocks, it simulates *devices*: objects it creates for each electrical block and asks, every tick, "what do you look like in the circuit?" (`preTick`) and "here's what the circuit did" (`postTick`).
- **The Block Entity** stores nothing here. Minecraft only lets you attach a custom *renderer* to blocks that have a block entity.
- **The Renderer** exists because the chunk renderer can't make a face ignore darkness reliably, and it can't do additive "light" blending at all (more on this in Step 7).

**Where the code goes.** Everything needs Electro Energetics, so it lives in a `cee` package and is registered by the CEE module, never by the core registries. Make the package `com.cio.createinteroperable.walllamp.cee`. If you later make a Power Grid twin, the shared, grid-neutral bits go in `walllamp/` and the PG classes in `walllamp/cpg/`.

### Files

| Kind | File |
|---|---|
| Java (new) | `walllamp/cee/WallLampBlock.java`, `WallLampDevice.java`, `WallLampBlockEntity.java`, `WallLampRenderer.java` |
| Java (edit) | `CIODevices.java` (device type), `modules/ElectroEnergeticsModule.java` (block, BE, item, tab), `modules/client/ElectroEnergeticsModuleClient.java` (renderer) |
| Blockstate | `blockstates/cee_wall_lamp.json` |
| Models | `models/block/cee_wall_lamp.json` (body), `models/block/cee_wall_lamp_lit.json` (glass, drawn bright), `models/block/cee_wall_lamp_glow.json` (rays), `models/item/cee_wall_lamp.json` |
| Textures | `textures/block/cee_wall_lamp.png`, `cee_wall_lamp_lit.png`, `cee_wall_lamp_glow.png` |
| Data | loot table ([01 §10](01-add-a-simple-block.md#step-10-the-loot-table)), `mineable/pickaxe.json` entry ([01 §9](01-add-a-simple-block.md#step-9-make-it-mineable)), recipe ([01 §11](01-add-a-simple-block.md#step-11-a-recipe-optional)) |
| Lang | name, tooltip, two pin labels, in all eight files ([01 §8](01-add-a-simple-block.md#step-8-the-name-in-eight-languages)) |

---

## Step 1: Draw the model first

Do the art before the code, because the code needs coordinates from it: where the pins are, where the glass is.

In Blockbench, draw the lamp **facing north**, meaning its back plate is against the **south** side (z 14–16) and the glass points toward z = 0. Minecraft's blockstate rotations assume north is the default.

Make three separate models from it:

1. **`cee_wall_lamp`**: the body (back plate, housing, *unlit* glass, two tiny 1×1 px pin nubs on top of the housing). This is the normal block model. Keep everything inside 0–16.
2. **`cee_wall_lamp_lit`**: *only* the glass faces, using a bright "lamp on" texture (`cee_wall_lamp_lit.png`). Make these boxes 0.01 px bigger than the glass in the body model, so they sit on top of it without flickering (z-fighting).
3. **`cee_wall_lamp_glow`**: the god rays. Flat planes (boxes with zero thickness on one axis, e.g. `"from": [4, 2, -8], "to": [4, 10, 0]`) that fan out from the glass. Give each plane one or two faces using `cee_wall_lamp_glow.png`.

Note down the pin positions in pixels. In this guide they are **(6.5, 12.5, 13)** and **(9.5, 12.5, 13)**.

> **God rays may leave the block.** House rule 3 says geometry stays inside the block's space, but it explicitly allows purely decorative parts with no collision and no pins to bleed out. Rays are exactly that. The streetlight's rays hang 8 px into the block below. Pins and the outline shape must stay inside.

**The glow texture is the trick.** Paint it on a **black, fully opaque** background, where black means "no light here". Paint soft gradients in grey-to-white: brighter means more light. Leave it uncoloured; the renderer tints it warm white in code. Black pixels add nothing to the scene once drawn additively, so the hard edges of the planes become invisible and only a soft haze remains.

## Step 2: The Device (the electrical brain)

`walllamp/cee/WallLampDevice.java`:

```java
package com.cio.createinteroperable.walllamp.cee;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** CEE side of the Wall Lamp: a 120 V / 40 W resistor between pin 0 and pin 1. */
public class WallLampDevice extends SimpleElectricalDevice {
    static final double RATED_VOLTS = 120.0;
    static final double RATED_WATTS = 40.0;
    /** R = V² / P = 360 Ω: at 120 V it draws exactly 40 W. */
    static final double RESISTANCE = RATED_VOLTS * RATED_VOLTS / RATED_WATTS;
    /** Below this it stays dark (a filament needs some voltage to glow visibly). */
    static final double MIN_VOLTS = 60.0;

    public WallLampDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    /** Every tick, before CEE solves the circuit: "between my nodes 0 and 1 there is a 360 Ω resistor". */
    @Override
    public void preTick(BridgeCollector bridges) {
        bridges.builder(pos).resistor(0, 1, RESISTANCE);
    }

    /** Every tick, after the solve: read the volts across the lamp and turn them into a light level. */
    @Override
    public void postTick(SimulationResults results) {
        double volts = Math.abs(results.getVoltageAt(pos, 0, 1));
        int light = volts < MIN_VOLTS ? 0 : (int) Math.min(15, Math.round(15 * volts / RATED_VOLTS));

        if (!level.isLoaded(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.hasProperty(WallLampBlock.LIGHT) && state.getValue(WallLampBlock.LIGHT) != light) {
            level.setBlock(pos, state.setValue(WallLampBlock.LIGHT, light), Block.UPDATE_ALL);
        }
    }
}
```

**Key ideas:**

- **Nodes are numbers.** The device talks about "node 0" and "node 1". The block (Step 3) says *where* those nodes are. Every node id you use here **must** exist in the block's `getNodePositions`, or CEE has nowhere to attach the wire.
- **`preTick` then `postTick`.** Both run on the main server thread, so calling `level.setBlock` in `postTick` is safe. Between them CEE solves the circuit in the background, so what you build in `preTick` affects *this* tick's solve, and `postTick` reads it.
- **AC works too.** For the streetlight, `getVoltageAt` was verified to return the RMS value over CEE's micro-ticks, so an AC supply reads as its effective voltage.
- **Only set the block when something changed.** `setBlock` triggers a light update and a network packet. Doing it every tick for every lamp would hurt the server.
- **A real lamp would do more.** The streetlight adds a brown-out band, a 10-tick debounce (so flickering supplies don't strobe), a burn-out above 331 V with a spark and a sound, and a 1 MΩ "sense" resistor while switched off so goggles still read the voltage. See `streetlight/StreetlightLamp.java` and `cee/CeeStreetlightDevice.java`.

## Step 3: The Block

`walllamp/cee/WallLampBlock.java`:

```java
package com.cio.createinteroperable.walllamp.cee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.modules.ElectroEnergeticsModule;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Map;

public class WallLampBlock extends SimpleElectricalDeviceBlock<WallLampDevice> implements IBE<WallLampBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);

    /** The two pin nubs on top of the housing, in block units (pixels / 16), for the NORTH-facing model. */
    private static final Vec3[] PINS = {
            new Vec3(6.5 / 16, 12.5 / 16, 13 / 16.0),
            new Vec3(9.5 / 16, 12.5 / 16, 13 / 16.0)};

    public WallLampBlock(Properties properties) {
        // The block emits whatever light level the device last set. This is real block light: it lights the room.
        super(properties.lightLevel(state -> state.getValue(LIGHT)));
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIGHT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, LIGHT);
    }

    /** Clicked on a wall: face away from it. Clicked on a floor/ceiling: face the player. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        Direction facing = face.getAxis().isHorizontal() ? face : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, facing);
    }

    // --- CEE wire nodes ---------------------------------------------

    @Override
    public SimulatedDeviceType<WallLampDevice> getDevice() {
        return CIODevices.WALL_LAMP.get();
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return Map.of(0, getNodePosition(level, pos, state, 0), 1, getNodePosition(level, pos, state, 1));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        if (id != 0 && id != 1) {
            return null;
        }
        return rotate(PINS[id], state.getValue(FACING));
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return Component.translatable(id == 0
                ? "createinteroperable.wall_lamp.node.left"
                : "createinteroperable.wall_lamp.node.right");
    }

    /** Small pins: a 1 px pick box each, so clicking one never grabs the other. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 0.0625F;
    }

    /** Turns a point of the north-facing model to the lamp's facing, about the block's centre (like blockstate "y"). */
    static Vec3 rotate(Vec3 p, Direction facing) {
        return switch (facing) {
            case EAST -> new Vec3(1 - p.z, p.y, p.x);
            case SOUTH -> new Vec3(1 - p.x, p.y, 1 - p.z);
            case WEST -> new Vec3(p.z, p.y, 1 - p.x);
            default -> p;
        };
    }

    // --- Shape, tooltip -----------------------------------------------

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.box(0.25, 0.25, 0.5, 0.75, 0.8125, 1.0); // north-facing; rotate per facing in a real block
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.summary(tooltip, Component.translatable("block.createinteroperable.cee_wall_lamp.tooltip"));
        CIOTooltips.details(tooltip, Component.translatable("block.createinteroperable.cee_wall_lamp.tooltip.rating"));
    }

    // --- Create IBE: which block entity this block has ------------------

    @Override
    public Class<WallLampBlockEntity> getBlockEntityClass() {
        return WallLampBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends WallLampBlockEntity> getBlockEntityType() {
        return ElectroEnergeticsModule.CEE_WALL_LAMP_BE.get();
    }
}
```

**Key ideas:**

- **`SimpleElectricalDeviceBlock<WallLampDevice>`** is CEE's base class for "a block with one device". It hooks the block into CEE's wire tool and simulation. You fill in four things: which device type (`getDevice`), where the nodes are, what they're called, and how big their click box is.
- **Node positions are block-local**, from 0 to 1 (pixels ÷ 16), *not* world coordinates. CEE adds the block position itself. They must follow the model's rotation, which is what `rotate` does: it's the same turn the blockstate's `"y"` applies to the model.
- **Keep node pick boxes small and inside the block** (house rule 3). CEE picks the node nearest to where you clicked; large boxes on close pins steal each other's clicks.
- **`lightLevel(state -> ...)`** is how a block emits light. Because `LIGHT` is part of the blockstate, changing it from the device updates the world's lighting automatically.
- **Rotate the shape too.** The `getShape` above is for north only, to keep the example short. A real block builds the box for each facing; `ShapeRotation` in the root package and `Streetlight.shape` show how CIO does it.
- **The tooltip** follows house rule 4: one short sentence always, details only while Shift is held. `CIOTooltips` handles the "Hold Shift" line.

## Step 4: The Block Entity

`walllamp/cee/WallLampBlockEntity.java`:

```java
package com.cio.createinteroperable.walllamp.cee;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Holds no data: it exists so WallLampRenderer has something to attach to. */
public class WallLampBlockEntity extends SmartBlockEntity {
    public WallLampBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }
}
```

`SmartBlockEntity` is Create's block entity base class. It's where you would later add Create "behaviours" such as a scroll-value slider, or goggle information (`implements IHaveGoggleInformation`, as `CeeStreetlightBlockEntity` does).

## Step 5: The Renderer (emissive glass + god rays)

`walllamp/cee/WallLampRenderer.java`:

```java
package com.cio.createinteroperable.walllamp.cee;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.streetlight.client.StreetlightRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public class WallLampRenderer extends SafeBlockEntityRenderer<WallLampBlockEntity> {
    public static final PartialModel LIT = PartialModel.of(CreateInteroperable.rl("block/cee_wall_lamp_lit"));
    public static final PartialModel GLOW = PartialModel.of(CreateInteroperable.rl("block/cee_wall_lamp_glow"));
    private static final int[] TINT = {255, 228, 170}; // warm white

    /** Call from client setup: loading this class registers the PartialModels before Flywheel bakes them. */
    public static void init() {
    }

    public WallLampRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    protected void renderSafe(WallLampBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                              int light, int overlay) {
        BlockState state = be.getBlockState();
        int level = state.getValue(WallLampBlock.LIGHT);
        if (level == 0) {
            return; // dark lamp: the block model alone is enough
        }
        float strength = level / 15f;
        // Blockstate "y" for north/east/south/west is 0/90/180/270; Direction.toYRot() is 180/270/0/90.
        float yaw = -((state.getValue(WallLampBlock.FACING).toYRot() + 180) % 360);

        // 1. Emissive glass: full brightness, no directional shading.
        int lit = (int) (255 * (0.55f + 0.45f * strength));
        CachedBuffers.partial(LIT, state)
                .rotateYCenteredDegrees(yaw)
                .disableDiffuse()
                .light(LightTexture.FULL_BRIGHT)
                .color(lit, lit, lit, 255)
                .renderInto(ms, buffer.getBuffer(RenderType.translucent()));

        // 2. God rays: additive, tinted, scaled by brightness.
        CachedBuffers.partial(GLOW, state)
                .rotateYCenteredDegrees(yaw)
                .disableDiffuse()
                .light(LightTexture.FULL_BRIGHT)
                .color((int) (TINT[0] * strength), (int) (TINT[1] * strength), (int) (TINT[2] * strength), 255)
                .renderInto(ms, buffer.getBuffer(StreetlightRenderer.ADDITIVE));
    }

    /** The rays reach outside the block; keep drawing them while only the rays are on screen. */
    @Override
    public AABB getRenderBoundingBox(WallLampBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(1);
    }
}
```

**Key ideas:**

- **A `PartialModel`** is a model that is *not* attached to a blockstate. Create's renderers draw it on demand. `PartialModel.of(...)` must run before the game bakes models, which is why `init()` exists: calling it during client setup loads the class, and loading the class creates the static fields.
- **"Emissive" = `light(FULL_BRIGHT)` + `disableDiffuse()`.** Normally a face's brightness comes from the light around it (the *lightmap*) and from Minecraft's fixed shading (a downward face is drawn at half brightness). `FULL_BRIGHT` replaces the lightmap value with "maximum", and `disableDiffuse` switches off the shading. Together they make the glass look self-lit in a pitch-dark cave.
- **God rays = additive blending.** Normal translucent drawing *mixes* the colour with what's behind it, like tinted glass. Additive drawing *adds* the colour to what's behind it, which is what light does: black adds nothing, white brightens. `StreetlightRenderer.ADDITIVE` is CIO's additive `RenderType` (copied from Power Grid's factory light rays, but colour-only writes so overlapping rays add up instead of hiding each other). Reuse it; don't make a second one.
- **Brightness via vertex colour.** `.color(r, g, b, 255)` multiplies the texture. Scaling it by `strength` makes the rays fade with the voltage, at no cost.
- **Why not just use the block model?** Two reasons. First, the chunk renderer only knows solid, cutout and translucent, so there's no additive blending there. Second, the "simple" way to make a face emissive in a block model is NeoForge's per-face `"neoforge_data": { "block_light": 15, "sky_light": 15 }`, but **Sodium's chunk renderer doesn't reliably honour it**, and CIO's test instances run Sodium + Iris. So CIO draws emissive faces in the renderer. You will see `neoforge_data` in some *other* mod's models in the repo (Iden's Decor's fluorescent light); don't copy it for CIO's own blocks.
- **`getRenderBoundingBox`.** Minecraft skips a block entity renderer when its box is off screen. The default box is the block itself, so rays sticking out would vanish when you look only at them. Grow the box to cover them.
- **Cost.** This renderer only runs for lamps that are on screen, and it returns at once when the lamp is dark. A few hundred lamps are fine; a few thousand all lit in view would deserve a Flywheel instance instead. That's outside this guide.

## Step 6: Register everything

**Device type**, in `CIODevices.java`, next to `STREETLIGHT`:

```java
/** Electro Energetics side of the CEE Wall Lamp (120 V / 40 W). */
public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<WallLampDevice>> WALL_LAMP =
        DEVICES.register("wall_lamp", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("wall_lamp"),
                ((type, level, pos, sd) -> new WallLampDevice(level, pos, sd, type))));
```

This tells CEE "there is a kind of device called `createinteroperable:wall_lamp`, and here is how to make one". CEE saves devices with the world under that id, so **never rename it** once worlds use it.

**Block, block entity, item and tab** (what each registration means: [01 §1–3](01-add-a-simple-block.md#step-1-register-the-block-java)), in `modules/ElectroEnergeticsModule.java`, each next to its `CEE_STREETLIGHT` counterpart (the module has its own `BLOCKS`, `BLOCK_ENTITIES` and `ITEMS` registers, so the whole lamp disappears cleanly when Electro Energetics isn't installed):

```java
public static final DeferredBlock<WallLampBlock> CEE_WALL_LAMP = BLOCKS.register("cee_wall_lamp",
        () -> new WallLampBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL).strength(1.5f, 6f).sound(SoundType.LANTERN)
                .requiresCorrectToolForDrops().noOcclusion()));

public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WallLampBlockEntity>> CEE_WALL_LAMP_BE =
        BLOCK_ENTITIES.register("cee_wall_lamp", () -> BlockEntityType.Builder.of(
                (pos, state) -> new WallLampBlockEntity(ElectroEnergeticsModule.CEE_WALL_LAMP_BE.get(), pos, state),
                ElectroEnergeticsModule.CEE_WALL_LAMP.get()).build(null));

public static final DeferredItem<BlockItem> CEE_WALL_LAMP_ITEM = ITEMS.registerSimpleBlockItem(
        "cee_wall_lamp", ElectroEnergeticsModule.CEE_WALL_LAMP);
```

and, where the module adds its items to the tab:

```java
CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_WALL_LAMP_ITEM);
```

`noOcclusion()` is required: the lamp is not a full cube.

**Renderer**, in `modules/client/ElectroEnergeticsModuleClient.java`, inside `registerRenderers`, next to the streetlight's two lines:

```java
WallLampRenderer.init();
event.registerBlockEntityRenderer(ElectroEnergeticsModule.CEE_WALL_LAMP_BE.get(), WallLampRenderer::new);
```

## Step 7: Resources

**Blockstate** (basics: [01 §4](01-add-a-simple-block.md#step-4-the-blockstate)), `blockstates/cee_wall_lamp.json`:

```json
{
  "variants": {
    "facing=north": { "model": "createinteroperable:block/cee_wall_lamp" },
    "facing=east":  { "model": "createinteroperable:block/cee_wall_lamp", "y": 90 },
    "facing=south": { "model": "createinteroperable:block/cee_wall_lamp", "y": 180 },
    "facing=west":  { "model": "createinteroperable:block/cee_wall_lamp", "y": 270 }
  }
}
```

The block also has `light=0..15`, but you don't have to list it: a variant key that leaves a property out matches every value of it. (The streetlight does the same with its `light` property.) Only the body model is listed here; `_lit` and `_glow` are partial models, drawn by the renderer.

**Models.**

- The body model needs `"render_type": "minecraft:cutout"` if the glass texture has fully transparent pixels.
- The `_lit` and `_glow` models need no `render_type`, because the renderer picks one.
- Give each model a `"particle"` texture. Otherwise breaking the block shows purple-black particles.
- Item model ([01 §6](01-add-a-simple-block.md#step-6-the-item-model)): `{ "parent": "createinteroperable:block/cee_wall_lamp" }`, plus a `display.gui` block if it looks wrong in the inventory (copy the streetlight's).

**Textures:** `cee_wall_lamp.png` (body + unlit glass), `cee_wall_lamp_lit.png` (glass, lit: bright, near white in the middle), `cee_wall_lamp_glow.png` (rays on black, see Step 1). All are 16×16 unless the model's UVs need more.

**Lang**, in all eight files (key format and pitfalls: [01 §8](01-add-a-simple-block.md#step-8-the-name-in-eight-languages)):

```json
"block.createinteroperable.cee_wall_lamp": "CEE Wall Lamp",
"block.createinteroperable.cee_wall_lamp.tooltip": "A wall lamp. Wire the two pins on top of the housing.",
"block.createinteroperable.cee_wall_lamp.tooltip.rating": "120 V, 40 W. Brightness follows the voltage; dark below 60 V.",
"createinteroperable.wall_lamp.node.left": "Wall Lamp (left pin)",
"createinteroperable.wall_lamp.node.right": "Wall Lamp (right pin)",
```

**Data:**

- Loot table: [01 §10](01-add-a-simple-block.md#step-10-the-loot-table). Mineable tag: [01 §9](01-add-a-simple-block.md#step-9-make-it-mineable). Recipe: [01 §11](01-add-a-simple-block.md#step-11-a-recipe-optional).
- Because the lamp only exists when Electro Energetics is installed, its recipe should also carry a mod-loaded condition. Copy the `neoforge:conditions` block from the streetlight's recipe in `data/createinteroperable/recipe/crafting/`.
- Add the recipe to `recipes.md`.

**Manual page (optional):** every creative-tab item is supposed to have a page in the in-game Interoperable Manual. That has its own guide-to-be; for now, see `.claude/skills/cio-manual/SKILL.md`.

## Step 8: Build and test

Build: see [README › Building](README.md#before-you-start). `LoadSafetyTest` will fail the build if a class outside a `cee` package touches an Electro Energetics class; if it does, the message names the class, so move that class into `walllamp/cee/`.

In game, with Electro Energetics installed:

- [ ] The lamp is in the Electro Energetics section of the tab and places facing away from the wall you click.
- [ ] Wrench-hovering with a CEE wire shows two pins on top of the housing, labelled left and right, in all four facings.
- [ ] Wired to a 120 V supply, the room lights up (light level 15) and the glass glows. Turn the supply down: the light and the rays dim, and below 60 V it goes dark.
- [ ] In a pitch-dark cave, the glass is still fully bright.
- [ ] The rays look like a soft haze, with no visible black rectangles. Seeing black means the glow model is not going through the additive render type.
- [ ] The rays stay visible when you look only at them and the lamp itself is just off screen.
- [ ] Engineer's Goggles / CEE's multimeter show about 40 W at 120 V.
- [ ] Without Electro Energetics installed, the game still starts and the lamp simply doesn't exist.

## When it goes wrong

| You see | Cause |
|---|---|
| Crash at startup naming `PartialModel` | `WallLampRenderer.init()` isn't called in `registerRenderers`, or is called too late |
| The wire tool can't attach | Node position outside 0–1, or `getNodePositions` doesn't list an id the device uses |
| Pins in the wrong place after rotating | `rotate()` doesn't match the blockstate's `"y"` direction; compare with east = `"y": 90` |
| Renderer parts face a different way than the body | Wrong sign of `yaw`; blockstate `"y": 90` is `-90°` about +Y in the renderer |
| Black rectangles around the rays | Rays drawn with `translucent()` instead of `StreetlightRenderer.ADDITIVE`, or the glow texture background isn't pure black |
| Lamp lights but the room stays dark | `lightLevel(...)` missing in the constructor |
| Light flickers on a weak supply | Expected with this simple device. Add the streetlight's debounce (`StreetlightLamp`) |
| Server lag with many lamps | `setBlock` called every tick; only call it when `LIGHT` actually changes |
