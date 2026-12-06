package com.cio.createinteroperable.thermal.climate;

import com.simibubi.create.content.decoration.copycat.CopycatBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocks that seal a room's cell completely, whatever their collision shape (see {@link RoomScan#blocks}):
 * <ul>
 *   <li>Closed openings: any door, trapdoor or fence gate, and every Dramatic Doors block (its tall and short doors
 *   are plain blocks with their own {@code open} property), while {@code open=false}. A closed trapdoor seals its
 *   cell sideways too, not just across its own slab. Open, they fall back to the shape test, so an open doorway
 *   joins the rooms on both sides.</li>
 *   <li>Mythrais roofs: every {@code mythrais:} block whose id contains {@code roof} (sloped pieces, infills, glass
 *   roofs, bargeboards). Their sloped shapes never cover a whole face, so a roof used to leak.</li>
 *   <li>Iden's Decor: its doors (own sliding ones too) while closed, and every window, which is a fixed pane.</li>
 *   <li>Advanced Chimneys chimneys: every {@code adchimneys:*_chimney}. A chimney is hollow; its flue runs to the
 *   sky, so it used to be a leak.</li>
 *   <li>CIO's Simple Window 2x3 and Simple Door 3x4: shut, every cell seals; open, the opening cells (window: two lower
 *   rows; door: the middle column) are an opening like a door.</li>
 *   <li>Every copycat, of any mod (see {@link #isCopycatWall}).</li>
 * </ul>
 * None of these mods is compiled against: blocks are recognised by registry id (and vanilla block classes).
 */
public final class ClimatePlugs {
    private enum Kind { NONE, ALWAYS, WHEN_CLOSED }

    private static final Map<Block, Kind> KINDS = new ConcurrentHashMap<>();
    private static final Map<Block, Property<?>> OPEN = new ConcurrentHashMap<>();

    /**
     * {@code createinteroperable:climate_openings}: blocks that seal like a door when their {@code open} property is
     * false (Texel Utopia's windows and doors fill it). Read when a block is first classified, so a datapack change
     * applies after a restart.
     */
    public static final net.minecraft.tags.TagKey<Block> CLIMATE_OPENINGS = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(com.cio.createinteroperable.CreateInteroperable.ID, "climate_openings"));

    private ClimatePlugs() {
    }

    /** Whether {@code state} seals its cell against air in every direction. */
    public static boolean seals(BlockState state) {
        Block block = state.getBlock();
        Kind kind = KINDS.computeIfAbsent(block, ClimatePlugs::classify);
        return switch (kind) {
            case NONE -> false;
            case ALWAYS -> true;
            case WHEN_CLOSED -> isClosed(state, block);
        };
    }

    /** Whether {@code state} is a door, trapdoor or gate that can open (a room watches these on its edge). */
    public static boolean isOpenable(BlockState state) {
        return KINDS.computeIfAbsent(state.getBlock(), ClimatePlugs::classify) == Kind.WHEN_CLOSED;
    }

    /** Whether {@code block} is an Advanced Chimneys chimney (steam piped into one comes out as white smoke). */
    public static boolean isAdvancedChimney(Block block) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        return "adchimneys".equals(id.getNamespace()) && id.getPath().endsWith("_chimney");
    }

    private static Kind classify(Block block) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        String namespace = id.getNamespace();
        String path = id.getPath();
        if ("mythrais".equals(namespace) && path.contains("roof")) {
            return Kind.ALWAYS;
        }
        if ("iden_decor".equals(namespace) && path.contains("window")) {
            return Kind.ALWAYS;
        }
        if (isAdvancedChimney(block)) {
            return Kind.ALWAYS;
        }
        boolean opening = block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock
                || "dramaticdoors".equals(namespace)
                // Blocks other mods tag as openings (Texel Utopia's Simple Window / Simple Door cells): they open like a door
                || block.builtInRegistryHolder().is(CLIMATE_OPENINGS)
                || ("iden_decor".equals(namespace) && path.contains("door"))
                // Other mods' doors, trapdoors, hatches and shutters that aren't vanilla subclasses (they still need
                // an "open" property below, so a "doormat" or an "outdoor_lamp" stays out).
                || path.contains("door") || path.contains("hatch") || path.contains("shutter") || path.endsWith("gate");
        if (opening && openProperty(block) != null) {
            return Kind.WHEN_CLOSED;
        }
        if (isCopycatWall(block, namespace, path)) {
            return Kind.ALWAYS;
        }
        return Kind.NONE;
    }

    /**
     * Every copycat is a wall of its cell, whatever it copies and whatever its shape: Create's copycats, the add-ons
     * built on them (Copycats+, Copycats+ Additions, Advanced Copycats) and any other block whose id says copycat
     * (CIO's Copycat Pipe Casing, the embedded wall boxes). A copycat door, trapdoor or gate is caught earlier as a
     * door, which is a wall too.
     */
    private static boolean isCopycatWall(Block block, String namespace, String path) {
        return block instanceof CopycatBlock || block instanceof com.cio.createinteroperable.copycat.FlooringCopycatBlock
                || "copycats".equals(namespace) || "copycatplusadditions".equals(namespace)
                || "copycatsplus".equals(namespace) || namespace.contains("copycat") || path.contains("copycat");
    }

    private static boolean isClosed(BlockState state, Block block) {
        Property<?> open = openProperty(block);
        return open instanceof BooleanProperty bool && state.hasProperty(bool) && !state.getValue(bool);
    }

    /** The block's {@code open} boolean property (vanilla's, or a mod's own of the same name), or null. */
    @Nullable
    private static Property<?> openProperty(Block block) {
        Property<?> cached = OPEN.get(block);
        if (cached != null) {
            return cached;
        }
        for (Property<?> property : block.getStateDefinition().getProperties()) {
            if (property instanceof BooleanProperty && "open".equals(property.getName())) {
                OPEN.put(block, property);
                return property;
            }
        }
        return null;
    }
}
