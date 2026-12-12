package com.cio.createinteroperable.pole.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.pole.UtilityPoleArmBlock;
import com.cio.createinteroperable.pole.UtilityPoleBlock;
import com.cio.createinteroperable.pole.UtilityPoleFittings;
import com.cio.createinteroperable.pole.UtilityPoleLayout;
import com.cio.createinteroperable.pole.UtilityPoleMetalArmBlock;
import com.cio.createinteroperable.pole.UtilityPoleMounts;
import com.cio.createinteroperable.pole.UtilityPoleNodes;
import com.cio.createinteroperable.pole.UtilityPoleRisers;
import com.cio.createinteroperable.pole.UtilityPoleSegment;
import com.simibubi.create.foundation.model.BakedQuadHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A Utility Pole block, or one of its extended arms, put together from the
 * part models: the segment's pole plus whatever its {@link UtilityPoleLayout}
 * and its neighbours call for, each part turned to its side. MID parts are
 * drawn on the south face, the TOP's pole mount and the extended arm point
 * east, and the BASE's junction box faces south; see {@link UtilityPoleBlock}
 * for what goes where. The layout and wood come straight from the block entity
 * (an arm reads the TOP it hangs from) when the chunk is meshed; a synced
 * change re-meshes. Assembled quad lists are cached by what they're made of.
 *
 * <p><b>Wood.</b> Every quad on the pole's own wood texture is moved onto the
 * chosen log's textures: the bark (its north face) on faces across the grain,
 * the rings (its top face) on faces looking along it &mdash; the pole's top and
 * bottom, the arms' ends.</p>
 *
 * <p><b>Casing.</b> A Create casing ({@link UtilityPoleBlock#CASINGS}) is a
 * metal frame round a panel, so its texture can't just be laid over the pole
 * like bark: a face along the grain is cut into a metal edge strip on each side
 * and the casing's own centre between them (a face too narrow for a centre is
 * all metal), the ends are metal caps, and the hollow BASE, whose walls are
 * thin strips round the junction box, is metal all over. The metal comes from
 * the casing's edge band, clear of its corners, so stacked poles run on
 * without a seam.</p>
 *
 * <p><b>The BASE's door</b> hangs on a hinge at its east edge (drawn south) and
 * opens past square, {@link #DOOR_OPEN_DEGREES}: an angle no model element
 * can take, so the open door is the closed one's quads swung round the hinge
 * here, then turned to the box's side.</p>
 *
 * <p><b>Grid.</b> Both grids' poles use the same parts; a model may swap some
 * of their textures for others ({@code "retexture"} in its loader JSON), as
 * the Power Grid pole does for its dark insulators.</p>
 */
public final class UtilityPoleModel implements IDynamicBakedModel {
    /** The part models in {@code models/block/utility_pole/}, each in the frame it's drawn in, with the axis its wood grain runs along. */
    public enum Part {
        BASE("base_hollow", Direction.SOUTH, Direction.Axis.Y),
        BASE_LEVER_ON("base_lever_on", Direction.SOUTH, Direction.Axis.Y),
        BASE_LEVER_OFF("base_lever_off", Direction.SOUTH, Direction.Axis.Y),
        BASE_DOOR("base_door", Direction.SOUTH, Direction.Axis.Y),
        /** The door's two hinge knuckles (the Embedded Connector's), on its hinge line: they stay put as it swings. */
        BASE_DOOR_HINGES("base_door_hinges", Direction.SOUTH, Direction.Axis.Y),
        MID("mid", Direction.SOUTH, Direction.Axis.Y),
        TOP("top", Direction.SOUTH, Direction.Axis.Y),
        MID_BANDS("mid_bands", Direction.SOUTH, Direction.Axis.Y),
        MID_CONNECTOR_MOUNT("mid_connector_mount", Direction.SOUTH, Direction.Axis.Y),
        MID_CONNECTOR_PIN_1("mid_connector_pin_1", Direction.SOUTH, Direction.Axis.Y),
        MID_CONNECTOR_PIN_2("mid_connector_pin_2", Direction.SOUTH, Direction.Axis.Y),
        MID_CONNECTOR_PIN_3("mid_connector_pin_3", Direction.SOUTH, Direction.Axis.Y),
        MID_CONNECTOR_PIN_4("mid_connector_pin_4", Direction.SOUTH, Direction.Axis.Y),
        MID_CONNECTOR_PIN_5("mid_connector_pin_5", Direction.SOUTH, Direction.Axis.Y),
        MID_BLOCK_MOUNT("mid_block_mount", Direction.SOUTH, Direction.Axis.Y),
        FIXTURE_MOUNT("fixture_mount", Direction.SOUTH, Direction.Axis.Y),
        FIXTURE_BANDS("fixture_bands", Direction.SOUTH, Direction.Axis.Y),
        FACTORY_LIGHT_MOUNT("factory_light_mount", Direction.SOUTH, Direction.Axis.Y),
        FACTORY_LIGHT_BANDS("factory_light_bands", Direction.SOUTH, Direction.Axis.Y),
        /** Generated by build.gradle from utility_pole_transformer_mount.json; the shelf reaches under the device (drawn only). */
        TRANSFORMER_MOUNT("transformer_mount", Direction.SOUTH, Direction.Axis.Y),
        TRANSFORMER_BANDS("transformer_bands", Direction.SOUTH, Direction.Axis.Y),
        /** The transformer bracket for the Compact Transformer: the same uprights, a 6 x 6 shelf under its foot. */
        COMPACT_TRANSFORMER_MOUNT("compact_transformer_mount", Direction.SOUTH, Direction.Axis.Y),
        /** Generated by build.gradle from utility_pole_street_sign.json: the plate (reaching into the next space) and its hinge. */
        STREET_SIGN("street_sign", Direction.SOUTH, Direction.Axis.Y),
        /** The bands above and below a pole-style Streetlight's arms (y 0.9-1.9). */
        STREETLIGHT_BANDS("streetlight_bands", Direction.SOUTH, Direction.Axis.Y),
        /** The band the sign's hinge hangs from (y 3-4), and the one below it (y 1-2) unless the MID's own bands are on. */
        STREET_SIGN_BAND("street_sign_band", Direction.SOUTH, Direction.Axis.Y),
        STREET_SIGN_LOW_BAND("street_sign_low_band", Direction.SOUTH, Direction.Axis.Y),
        /** A component stand-off's collar (y 7-9), drawn once with the first stand-off. */
        COMPONENT_BANDS("component_bands", Direction.SOUTH, Direction.Axis.Y),
        /** The stand-off's arm from the collar to its plate. */
        COMPONENT_ARM("component_arm", Direction.SOUTH, Direction.Axis.Y),
        /** The plates, one per {@link UtilityPoleMounts.ComponentPlate}, each cut to its element's body. */
        COMPONENT_PLATE_UPRIGHT_4X8("component_plate_upright_4x8", Direction.SOUTH, Direction.Axis.Y),
        COMPONENT_PLATE_ACROSS_8X4("component_plate_across_8x4", Direction.SOUTH, Direction.Axis.Y),
        COMPONENT_PLATE_ACROSS_10X4("component_plate_across_10x4", Direction.SOUTH, Direction.Axis.Y),
        COMPONENT_PLATE_UPRIGHT_4X10("component_plate_upright_4x10", Direction.SOUTH, Direction.Axis.Y),
        COMPONENT_PLATE_SQUARE_8("component_plate_square_8", Direction.SOUTH, Direction.Axis.Y),
        COMPONENT_PLATE_SQUARE_10("component_plate_square_10", Direction.SOUTH, Direction.Axis.Y),
        /**
         * A metal arm's clamp, bolts and brace foot on the pole's side (the arm itself is
         * {@link UtilityPoleMetalArmBlock}, next door); cut from the artist's
         * utility_pole_metal_arms_45/22.json, the arm reaching west.
         */
        METAL_ARM_45("metal_arm_45_pole", Direction.WEST, Direction.Axis.X),
        METAL_ARM_22("metal_arm_22_pole", Direction.WEST, Direction.Axis.X),
        /** The same for an arm with its rails underneath, braced upwards (utility_pole_with_arms_45/22_inv.json). */
        METAL_ARM_45_INV("metal_arm_45_inv_pole", Direction.WEST, Direction.Axis.X),
        METAL_ARM_22_INV("metal_arm_22_inv_pole", Direction.WEST, Direction.Axis.X),
        /**
         * The built-in wire riser ({@link UtilityPoleRisers}), cut from the artist's
         * new_utility_pole_riser_part_*.json: the foot pins and bottom cap (a base; the pins reach
         * 0.3 px below the block on purpose), the full tube (a base or middle), the shortened
         * tube with its cap and head pins (a top).
         */
        /** The pin ladder ({@link com.cio.createinteroperable.pole.UtilityPolePinLadders}): two step pins staggered 8 px, drawn east-west. */
        PIN_LADDER("pin_ladder", Direction.EAST, Direction.Axis.Y),
        RISER_FOOT("riser_foot", Direction.SOUTH, Direction.Axis.Y),
        RISER_TUBE("riser_tube", Direction.SOUTH, Direction.Axis.Y),
        RISER_HEAD("riser_head", Direction.SOUTH, Direction.Axis.Y),
        TOP_POLE_MOUNT("top_pole_mount", Direction.EAST, Direction.Axis.X),
        EXTENDED_ARM("extended_arm", Direction.EAST, Direction.Axis.X),
        EXTENDED_ARM_PIN_1("extended_arm_pin_1", Direction.EAST, Direction.Axis.X),
        EXTENDED_ARM_PIN_2("extended_arm_pin_2", Direction.EAST, Direction.Axis.X),
        EXTENDED_ARM_PIN_3("extended_arm_pin_3", Direction.EAST, Direction.Axis.X);

        final ResourceLocation location;
        final Direction drawn;
        final Direction.Axis grain;

        Part(String name, Direction drawn, Direction.Axis grain) {
            this.location = CreateInteroperable.rl("block/utility_pole/" + name);
            this.drawn = drawn;
            this.grain = grain;
        }
    }

    /** The pole's own wood texture: the quads that take on a chosen log's. */
    public static final ResourceLocation WOOD_TEXTURE = CreateInteroperable.rl("block/utility_pole/oak_tree16");
    /**
     * The concrete pole's own texture (the artist's), worn for any concrete ({@link UtilityPoleBlock#CONCRETES}):
     * a 32 x 32 sheet whose top-left 16 x 16 is the side ({@link #CONCRETE_SIDE}) and the 4 x 4 at (16, 0) the end cap
     * ({@link #CONCRETE_END}), as fractions of the sheet.
     */
    public static final ResourceLocation CONCRETE_TEXTURE = CreateInteroperable.rl("block/concrete_pole");
    private static final float[] CONCRETE_SIDE = {0, 0, 0.5f, 0.5f};
    private static final float[] CONCRETE_END = {0.5f, 0, 0.625f, 0.125f};
    /** How far the BASE's open door stands from shut. */
    public static final double DOOR_OPEN_DEGREES = 120;
    /** The door's hinge line, drawn south, in block units. */
    private static final double HINGE_X = 10 / 16.0, HINGE_Z = 11.1 / 16.0;

    private static final Part[] CONNECTOR_PINS = {Part.MID_CONNECTOR_PIN_1, Part.MID_CONNECTOR_PIN_2,
            Part.MID_CONNECTOR_PIN_3, Part.MID_CONNECTOR_PIN_4, Part.MID_CONNECTOR_PIN_5};
    private static final Part[] EXTENDED_ARM_PINS = {Part.EXTENDED_ARM_PIN_1, Part.EXTENDED_ARM_PIN_2, Part.EXTENDED_ARM_PIN_3};
    private static final Part[] COMPONENT_PLATES = {Part.COMPONENT_PLATE_UPRIGHT_4X8, Part.COMPONENT_PLATE_ACROSS_8X4,
            Part.COMPONENT_PLATE_ACROSS_10X4, Part.COMPONENT_PLATE_UPRIGHT_4X10, Part.COMPONENT_PLATE_SQUARE_8,
            Part.COMPONENT_PLATE_SQUARE_10};
    private static final ModelProperty<Assembly> ASSEMBLY = new ModelProperty<>();

    /** Everything a pole block's look depends on besides its block state; {@code mounts} as {@link UtilityPoleMounts#bit}. */
    private record Assembly(UtilityPoleLayout layout, long mounts, int signs, int metalArms, int risers, @Nullable Block wood,
                            @Nullable FenceRailsModel.Sprites rails) {
    }

    /** {@code mounts} kept apart from {@code parts}: packed brackets take 36 bits on their own (6 kinds). */
    private record Key(long parts, long mounts, int risers, int metalArms, @Nullable Block wood, @Nullable FenceRailsModel.Sprites rails) {
    }

    /** A log's bark and rings; for a casing, its face and whether it's one. */
    private record Wood(TextureAtlasSprite bark, TextureAtlasSprite rings, boolean casing, boolean concrete) {
    }

    /** A casing texture's metal edge, in pixels, and where its centre panel lies. */
    private static final float FRAME = 2, PANEL_MIN = 2, PANEL_MAX = 14;

    private final BakedModel[][] parts;
    private final TextureAtlasSprite particle;
    /** Part textures this model wears others in place of, by the part texture's name. */
    private final Map<ResourceLocation, TextureAtlasSprite> swaps;
    private final Map<Key, List<BakedQuad>> cache = new ConcurrentHashMap<>();
    private final Map<Block, Wood> woods = new ConcurrentHashMap<>();

    UtilityPoleModel(BakedModel[][] parts, TextureAtlasSprite particle, Map<ResourceLocation, TextureAtlasSprite> swaps) {
        this.parts = parts;
        this.particle = particle;
        this.swaps = swaps;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        if (state.getBlock() instanceof UtilityPoleArmBlock) {
            BlockPos pole = pos.relative(state.getValue(UtilityPoleArmBlock.FACING).getOpposite());
            return modelData.derive().with(ASSEMBLY, new Assembly(UtilityPoleLayout.EMPTY, 0, 0, 0, 0, woodAt(level, pole), null)).build();
        }
        if (!state.hasProperty(UtilityPoleBlock.SEGMENT)) {
            return modelData;
        }
        UtilityPoleLayout layout = UtilityPoleBlock.layoutAt(level, pos);
        long mounts = UtilityPoleBlock.visibleMounts(level, pos, state, layout);
        int signs = UtilityPoleBlock.signsAt(level, pos).sides();
        int metalArms = UtilityPoleMetalArmBlock.armsAt(level, pos);
        int risers = UtilityPoleRisers.packed(level, pos, layout);
        FenceRailsModel.Sprites rails = state.getValue(UtilityPoleBlock.SEGMENT) == UtilityPoleSegment.BASE
                ? FenceRailsModel.of(level, pos, state) : null;
        return modelData.derive().with(ASSEMBLY, new Assembly(layout, mounts, signs, metalArms, risers, woodAt(level, pos), rails)).build();
    }

    @Nullable
    private static Block woodAt(BlockAndTintGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof UtilityPoleFittings pole ? pole.wood() : null;
    }

    /** @param cull the face being culled ({@code null} for the unculled quads, which is all the parts have today) */
    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction cull, RandomSource rand,
                                    ModelData data, @Nullable RenderType renderType) {
        Assembly assembly = data.get(ASSEMBLY);
        Block wood = assembly == null ? null : assembly.wood();
        long cullBits = cull == null ? 0 : cull.ordinal() + 1;
        if (state != null && state.getBlock() instanceof UtilityPoleArmBlock) {
            Direction facing = state.getValue(UtilityPoleArmBlock.FACING);
            int pins = state.getValue(UtilityPoleArmBlock.PINS);
            Key key = new Key(cullBits | 1 << 3 | facing.get2DDataValue() << 6 | pins << 8, 0, 0, 0, wood, null);
            return cache.computeIfAbsent(key, k -> assembleArm(facing, pins, wood, cull, rand));
        }
        if (state == null || !state.hasProperty(UtilityPoleBlock.SEGMENT)) {
            return quads(Part.BASE, Direction.SOUTH, null, cull, rand);
        }
        boolean open = state.getValue(UtilityPoleBlock.OPEN), lever = state.getValue(UtilityPoleBlock.LEVER);
        UtilityPoleLayout layout = assembly == null ? UtilityPoleLayout.EMPTY : assembly.layout();
        long mounts = assembly == null ? 0 : assembly.mounts();
        int signs = assembly == null ? 0 : assembly.signs();
        int metalArms = assembly == null ? 0 : assembly.metalArms();
        int risers = assembly == null ? 0 : assembly.risers();
        // Rails only in the unculled pass: their faces carry no cull direction.
        FenceRailsModel.Sprites rails = assembly == null || cull != null ? null : assembly.rails();
        UtilityPoleSegment segment = state.getValue(UtilityPoleBlock.SEGMENT);
        Direction facing = state.getValue(UtilityPoleBlock.FACING);
        Key key = new Key(cullBits | (segment.ordinal() + 2) << 3 | facing.get2DDataValue() << 6
                | layout.poleMounts() << 8 | (long) layout.connectorPins() << 12
                | (open ? 1L : 0) << 44 | (lever ? 1L : 0) << 45 | (long) signs << 46 | (long) (layout.pinLadder() & 3) << 50,
                mounts, risers, metalArms, wood, rails);
        return cache.computeIfAbsent(key, k -> assemble(segment, facing, layout, mounts, signs, metalArms, risers, open, lever, wood, rails, cull, rand));
    }

    private List<BakedQuad> assemble(UtilityPoleSegment segment, Direction facing, UtilityPoleLayout layout, long mounts, int signs,
                                     int metalArms, int risers, boolean open, boolean lever, @Nullable Block wood,
                                     @Nullable FenceRailsModel.Sprites rails, @Nullable Direction cull, RandomSource rand) {
        List<BakedQuad> quads = new ArrayList<>();
        switch (segment) {
            case BASE -> {
                quads.addAll(quads(Part.BASE, facing, wood, cull, rand));
                quads.addAll(quads(lever ? Part.BASE_LEVER_ON : Part.BASE_LEVER_OFF, facing, wood, cull, rand));
                quads.addAll(open ? openDoor(facing, cull, rand) : quads(Part.BASE_DOOR, facing, wood, cull, rand));
                quads.addAll(quads(Part.BASE_DOOR_HINGES, facing, wood, cull, rand));
                if (rails != null) {
                    quads.addAll(FenceRailsModel.quads(rails));
                }
            }
            case MID -> {
                quads.addAll(quads(Part.MID, Direction.SOUTH, wood, cull, rand));
                // The bands go on once, with the first connector, block or transformer mount on any side.
                int transformers = UtilityPoleMounts.sides(mounts, UtilityPoleMounts.Kind.TRANSFORMER);
                boolean midBands = layout.hasConnectorMounts() || UtilityPoleMounts.sides(mounts, UtilityPoleMounts.Kind.BLOCK) != 0 || transformers != 0;
                if (midBands) {
                    quads.addAll(quads(Part.MID_BANDS, Direction.SOUTH, wood, cull, rand));
                }
                streetSigns(quads, signs, midBands, wood, cull, rand);
                if (transformers != 0) {
                    quads.addAll(quads(Part.TRANSFORMER_BANDS, Direction.SOUTH, wood, cull, rand));
                }
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (layout.hasConnectorMount(side)) {
                        quads.addAll(quads(Part.MID_CONNECTOR_MOUNT, side, wood, cull, rand));
                        for (int pin = 0; pin < UtilityPoleLayout.MAX_CONNECTOR_PINS; pin++) {
                            if (layout.hasConnectorPin(side, pin)) {
                                quads.addAll(quads(CONNECTOR_PINS[pin], side, wood, cull, rand));
                            }
                        }
                    } else if (UtilityPoleMounts.has(mounts, UtilityPoleMounts.Kind.BLOCK, side)) {
                        quads.addAll(quads(Part.MID_BLOCK_MOUNT, side, wood, cull, rand));
                    } else if (UtilityPoleMounts.has(mounts, UtilityPoleMounts.Kind.TRANSFORMER, side)) {
                        quads.addAll(quads(UtilityPoleMounts.shelf(mounts, side) == UtilityPoleMounts.TransformerShelf.COMPACT
                                ? Part.COMPACT_TRANSFORMER_MOUNT : Part.TRANSFORMER_MOUNT, side, wood, cull, rand));
                    }
                }
                hangers(quads, mounts, wood, cull, rand);
            }
            case TOP -> {
                quads.addAll(quads(Part.TOP, Direction.SOUTH, wood, cull, rand));
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (layout.hasPoleMount(side)) {
                        quads.addAll(quads(Part.TOP_POLE_MOUNT, side, wood, cull, rand));
                    }
                }
                streetSigns(quads, signs, false, wood, cull, rand);
                hangers(quads, mounts, wood, cull, rand);
            }
        }
        Direction.Axis ladder = layout.pinLadderAxis();
        if (ladder != null) {
            quads.addAll(quads(Part.PIN_LADDER, ladder == Direction.Axis.X ? Direction.EAST : Direction.SOUTH, wood, cull, rand));
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int arm = UtilityPoleMetalArmBlock.armOn(metalArms, side);
            int armKind = arm & 3;
            if (armKind != 0) {
                boolean short45 = armKind == UtilityPoleMetalArmBlock.ARM_45;
                if ((arm & UtilityPoleMetalArmBlock.ON_TOP) != 0) {
                    quads.addAll(quads(short45 ? Part.METAL_ARM_45 : Part.METAL_ARM_22, side, wood, cull, rand));
                }
                if ((arm & UtilityPoleMetalArmBlock.UNDERNEATH) != 0) {
                    quads.addAll(quads(short45 ? Part.METAL_ARM_45_INV : Part.METAL_ARM_22_INV, side, wood, cull, rand));
                }
            }
            UtilityPoleRisers.Section riser = UtilityPoleRisers.unpack(risers, side);
            if (riser != null) {
                if (riser.foot) {
                    quads.addAll(quads(Part.RISER_FOOT, side, wood, cull, rand));
                }
                quads.addAll(quads(riser.head ? Part.RISER_HEAD : Part.RISER_TUBE, side, wood, cull, rand));
            }
        }
        return List.copyOf(quads);
    }

    /** The street signs (MID and TOP) and their bands, once; the low band only where the MID's own bands aren't on already. */
    private void streetSigns(List<BakedQuad> quads, int signs, boolean midBands, @Nullable Block wood,
                             @Nullable Direction cull, RandomSource rand) {
        if (signs == 0) {
            return;
        }
        quads.addAll(quads(Part.STREET_SIGN_BAND, Direction.SOUTH, wood, cull, rand));
        if (!midBands) {
            quads.addAll(quads(Part.STREET_SIGN_LOW_BAND, Direction.SOUTH, wood, cull, rand));
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if ((signs & UtilityPoleLayout.bit(side)) != 0) {
                quads.addAll(quads(Part.STREET_SIGN, side, wood, cull, rand));
            }
        }
    }

    /**
     * The fixture and factory light brackets, the component stand-offs and the streetlight
     * bands (MID and TOP), each kind's own bands going on once.
     */
    private void hangers(List<BakedQuad> quads, long mounts, @Nullable Block wood, @Nullable Direction cull, RandomSource rand) {
        int fixtures = UtilityPoleMounts.sides(mounts, UtilityPoleMounts.Kind.FIXTURE);
        int lights = UtilityPoleMounts.sides(mounts, UtilityPoleMounts.Kind.FACTORY_LIGHT);
        if (fixtures != 0) {
            quads.addAll(quads(Part.FIXTURE_BANDS, Direction.SOUTH, wood, cull, rand));
        }
        if (UtilityPoleMounts.sides(mounts, UtilityPoleMounts.Kind.STREETLIGHT) != 0) {
            quads.addAll(quads(Part.STREETLIGHT_BANDS, Direction.SOUTH, wood, cull, rand));
        }
        if (lights != 0) {
            quads.addAll(quads(Part.FACTORY_LIGHT_BANDS, Direction.SOUTH, wood, cull, rand));
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if ((fixtures & UtilityPoleLayout.bit(side)) != 0) {
                quads.addAll(quads(Part.FIXTURE_MOUNT, side, wood, cull, rand));
            }
            if ((lights & UtilityPoleLayout.bit(side)) != 0) {
                quads.addAll(quads(Part.FACTORY_LIGHT_MOUNT, side, wood, cull, rand));
            }
        }
        boolean collar = false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            UtilityPoleMounts.ComponentPlate plate = UtilityPoleMounts.plate(mounts, side);
            if (plate == null || !UtilityPoleMounts.has(mounts, UtilityPoleMounts.Kind.COMPONENT, side)) {
                continue;
            }
            if (!collar) {
                quads.addAll(quads(Part.COMPONENT_BANDS, Direction.SOUTH, wood, cull, rand));
                collar = true;
            }
            quads.addAll(quads(Part.COMPONENT_ARM, side, wood, cull, rand));
            quads.addAll(quads(COMPONENT_PLATES[plate.ordinal()], side, wood, cull, rand));
        }
    }

    private List<BakedQuad> assembleArm(Direction facing, int pins, @Nullable Block wood, @Nullable Direction cull, RandomSource rand) {
        List<BakedQuad> quads = new ArrayList<>(quads(Part.EXTENDED_ARM, facing, wood, cull, rand));
        for (int pin = 0; pin < pins; pin++) {
            quads.addAll(quads(EXTENDED_ARM_PINS[pin], facing, wood, cull, rand));
        }
        return List.copyOf(quads);
    }

    /**
     * The open door: the shut door's quads as drawn (south), swung outward by
     * {@link #DOOR_OPEN_DEGREES} round the hinge, then turned to {@code target}
     * like a blockstate rotation would. Its faces no longer line up with a block
     * face, so it has no culled quads.
     */
    private List<BakedQuad> openDoor(Direction target, @Nullable Direction cull, RandomSource rand) {
        if (cull != null) {
            return List.of();
        }
        BakedModel model = parts[Part.BASE_DOOR.ordinal()][0];
        if (model == null) {
            return List.of();
        }
        double angle = Math.toRadians(DOOR_OPEN_DEGREES), cos = Math.cos(angle), sin = Math.sin(angle);
        List<BakedQuad> swung = new ArrayList<>();
        for (BakedQuad quad : model.getQuads(null, null, rand, ModelData.EMPTY, null)) {
            int[] vertices = quad.getVertices().clone();
            Vec3 normal = Vec3.ZERO;
            for (int vertex = 0; vertex < 4; vertex++) {
                Vec3 p = BakedQuadHelper.getXYZ(vertices, vertex);
                double dx = p.x - HINGE_X, dz = p.z - HINGE_Z;
                Vec3 moved = new Vec3(HINGE_X + dx * cos + dz * sin, p.y, HINGE_Z - dx * sin + dz * cos);
                BakedQuadHelper.setXYZ(vertices, vertex, UtilityPoleNodes.turn(moved, Direction.SOUTH, target));
                Vec3 n = BakedQuadHelper.getNormalXYZ(vertices, vertex);
                Vec3 turned = UtilityPoleNodes.turn(new Vec3(n.x * cos + n.z * sin, n.y, -n.x * sin + n.z * cos)
                        .add(0.5, 0, 0.5), Direction.SOUTH, target).subtract(0.5, 0, 0.5);
                BakedQuadHelper.setNormalXYZ(vertices, vertex, turned);
                normal = turned;
            }
            Direction facing = Direction.getNearest(normal.x, normal.y, normal.z);
            swung.add(new BakedQuad(vertices, quad.getTintIndex(), facing, quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion()));
        }
        return swung;
    }

    /** {@code part}'s quads turned from the side it's drawn on to {@code target}, in {@code wood} if one is set. */
    private List<BakedQuad> quads(Part part, Direction target, @Nullable Block wood, @Nullable Direction cull, RandomSource rand) {
        int turn = UtilityPoleNodes.degrees(part.drawn, target) / 90;
        BakedModel model = parts[part.ordinal()][turn];
        List<BakedQuad> quads = model == null ? List.of() : model.getQuads(null, cull, rand, ModelData.EMPTY, null);
        if (wood == null && swaps.isEmpty()) {
            return quads;
        }
        Wood textures = wood == null ? null : woods.computeIfAbsent(wood, UtilityPoleModel::texturesOf);
        Direction.Axis grain = part.grain == Direction.Axis.Y || turn % 2 == 0 ? part.grain
                : part.grain == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
        List<BakedQuad> clothed = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            ResourceLocation texture = quad.getSprite().contents().name();
            TextureAtlasSprite swap = swaps.get(texture);
            if (swap != null) {
                clothed.add(retexture(quad, swap, false));
            } else if (textures != null && textures.casing() && texture.equals(WOOD_TEXTURE)) {
                clothed.addAll(frame(quad, textures.bark(), grain, part == Part.BASE));
            } else if (textures != null && texture.equals(WOOD_TEXTURE)) {
                boolean endGrain = quad.getDirection().getAxis() == grain;
                clothed.add(textures.concrete() ? concrete(quad, textures.bark(), endGrain)
                        : retexture(quad, endGrain ? textures.rings() : textures.bark(), endGrain));
            } else {
                clothed.add(quad);
            }
        }
        return clothed;
    }

    /**
     * Moves a quad from its sprite onto {@code sprite}, at the same place within
     * it &mdash; or, for an end-grain face, centred on it, so the rings' heart sits
     * in the middle of the pole's (or arm's) end.
     */
    private static BakedQuad retexture(BakedQuad quad, TextureAtlasSprite sprite, boolean centred) {
        TextureAtlasSprite from = quad.getSprite();
        int[] vertices = quad.getVertices().clone();
        float[] u = new float[4], v = new float[4];
        for (int vertex = 0; vertex < 4; vertex++) {
            u[vertex] = from.getUOffset(BakedQuadHelper.getU(vertices, vertex));
            v[vertex] = from.getVOffset(BakedQuadHelper.getV(vertices, vertex));
        }
        float du = 0, dv = 0;
        if (centred) {
            du = 0.5f - (Math.min(Math.min(u[0], u[1]), Math.min(u[2], u[3])) + Math.max(Math.max(u[0], u[1]), Math.max(u[2], u[3]))) / 2;
            dv = 0.5f - (Math.min(Math.min(v[0], v[1]), Math.min(v[2], v[3])) + Math.max(Math.max(v[0], v[1]), Math.max(v[2], v[3]))) / 2;
        }
        for (int vertex = 0; vertex < 4; vertex++) {
            BakedQuadHelper.setU(vertices, vertex, sprite.getU(u[vertex] + du));
            BakedQuadHelper.setV(vertices, vertex, sprite.getV(v[vertex] + dv));
        }
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), sprite, quad.isShade(), quad.hasAmbientOcclusion());
    }

    /**
     * {@code quad} on the concrete sheet: a side face at the same place within the sheet's 16 x 16 side
     * (the pole's wood texture is 16 x 16), an end face stretched over the 4 x 4 end cap.
     */
    private static BakedQuad concrete(BakedQuad quad, TextureAtlasSprite sprite, boolean endGrain) {
        TextureAtlasSprite from = quad.getSprite();
        int[] vertices = quad.getVertices().clone();
        float[] u = new float[4], v = new float[4];
        float uMin = 1, uMax = 0, vMin = 1, vMax = 0;
        for (int vertex = 0; vertex < 4; vertex++) {
            u[vertex] = from.getUOffset(BakedQuadHelper.getU(vertices, vertex));
            v[vertex] = from.getVOffset(BakedQuadHelper.getV(vertices, vertex));
            uMin = Math.min(uMin, u[vertex]);
            uMax = Math.max(uMax, u[vertex]);
            vMin = Math.min(vMin, v[vertex]);
            vMax = Math.max(vMax, v[vertex]);
        }
        float[] rect = endGrain ? CONCRETE_END : CONCRETE_SIDE;
        for (int vertex = 0; vertex < 4; vertex++) {
            float fu = endGrain ? (uMax > uMin ? (u[vertex] - uMin) / (uMax - uMin) : 0.5f) : u[vertex];
            float fv = endGrain ? (vMax > vMin ? (v[vertex] - vMin) / (vMax - vMin) : 0.5f) : v[vertex];
            BakedQuadHelper.setU(vertices, vertex, sprite.getU(rect[0] + fu * (rect[2] - rect[0])));
            BakedQuadHelper.setV(vertices, vertex, sprite.getV(rect[1] + fv * (rect[3] - rect[1])));
        }
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), sprite, quad.isShade(), quad.hasAmbientOcclusion());
    }

    /** A block's bark (its north face) and rings (its top face), as its own model draws them. */
    private static Wood texturesOf(Block block) {
        if (new ItemStack(block).is(UtilityPoleBlock.CONCRETES)) {
            TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(CONCRETE_TEXTURE);
            return new Wood(sprite, sprite, false, true);
        }
        BlockState state = block.defaultBlockState();
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        TextureAtlasSprite fallback = model.getParticleIcon(ModelData.EMPTY);
        return new Wood(faceSprite(model, state, Direction.NORTH, fallback), faceSprite(model, state, Direction.UP, fallback),
                new ItemStack(block).is(UtilityPoleBlock.CASINGS), false);
    }

    /**
     * {@code quad} in a casing's {@code sprite}: an end-grain face as a metal
     * cap; a face along the grain cut across its width into metal edge strips
     * (left band, right band) with the casing's centre between them, or all
     * metal when {@code allMetal} or too narrow for a centre.
     */
    private static List<BakedQuad> frame(BakedQuad quad, TextureAtlasSprite sprite, Direction.Axis grain, boolean allMetal) {
        int[] vertices = quad.getVertices();
        Vec3 p0 = BakedQuadHelper.getXYZ(vertices, 0);
        Vec3 a = BakedQuadHelper.getXYZ(vertices, 1).subtract(p0), b = BakedQuadHelper.getXYZ(vertices, 3).subtract(p0);
        if (quad.getDirection().getAxis() == grain) {
            return List.of(slice(quad, sprite, p0, a, b, true, 0, 1, 0, FRAME, 6, 8));
        }
        boolean crossIsA = Math.abs(component(a, grain)) < Math.abs(component(b, grain));
        float width = (float) ((crossIsA ? a : b).length() * 16);
        List<BakedQuad> out = new ArrayList<>(3);
        if (width < 2 * FRAME) {
            out.add(slice(quad, sprite, p0, a, b, crossIsA, 0, 1, 0, FRAME, PANEL_MIN, PANEL_MAX));
            return out;
        }
        float edge = FRAME / width;
        out.add(slice(quad, sprite, p0, a, b, crossIsA, 0, edge, 0, FRAME, PANEL_MIN, PANEL_MAX));
        if (width > 2 * FRAME) {
            float middle = width - 2 * FRAME;
            float u0 = allMetal ? 0 : Math.max(PANEL_MIN, 8 - middle / 2), u1 = allMetal ? FRAME : Math.min(PANEL_MAX, 8 + middle / 2);
            out.add(slice(quad, sprite, p0, a, b, crossIsA, edge, 1 - edge, u0, u1, PANEL_MIN, PANEL_MAX));
        }
        out.add(slice(quad, sprite, p0, a, b, crossIsA, 1 - edge, 1, 16 - FRAME, 16, PANEL_MIN, PANEL_MAX));
        return out;
    }

    private static double component(Vec3 v, Direction.Axis axis) {
        return axis.choose(v.x, v.y, v.z);
    }

    /**
     * The part of {@code quad} from {@code c0} to {@code c1} across it (fractions,
     * across edge {@code a} when {@code crossIsA}, else {@code b}), textured with
     * {@code sprite}'s pixels {@code u0..u1} across and {@code v0..v1} along.
     */
    private static BakedQuad slice(BakedQuad quad, TextureAtlasSprite sprite, Vec3 p0, Vec3 a, Vec3 b, boolean crossIsA,
                                   float c0, float c1, float u0, float u1, float v0, float v1) {
        int[] vertices = quad.getVertices().clone();
        // The four corners in (across, along), in the quad's own winding: v0 (0,0), v1 along a, v2, v3 along b.
        float[][] corners = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int vertex = 0; vertex < 4; vertex++) {
            float s = corners[vertex][0], t = corners[vertex][1];
            float across = crossIsA ? s : t, along = crossIsA ? t : s;
            float at = c0 + (c1 - c0) * across;
            Vec3 position = crossIsA ? p0.add(a.scale(at)).add(b.scale(along)) : p0.add(a.scale(along)).add(b.scale(at));
            BakedQuadHelper.setXYZ(vertices, vertex, position);
            BakedQuadHelper.setU(vertices, vertex, sprite.getU((u0 + (u1 - u0) * across) / 16));
            BakedQuadHelper.setV(vertices, vertex, sprite.getV((v0 + (v1 - v0) * along) / 16));
        }
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), sprite, quad.isShade(), quad.hasAmbientOcclusion());
    }

    private static TextureAtlasSprite faceSprite(BakedModel model, BlockState state, Direction face, TextureAtlasSprite fallback) {
        List<BakedQuad> quads = model.getQuads(state, face, RandomSource.create(42), ModelData.EMPTY, null);
        return quads.isEmpty() ? fallback : quads.get(0).getSprite();
    }

    @Override
    public boolean useAmbientOcclusion() {
        return true;
    }

    @Override
    public boolean isGui3d() {
        return true;
    }

    @Override
    public boolean usesBlockLight() {
        return true;
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return particle;
    }

    @Override
    public ItemTransforms getTransforms() {
        return ItemTransforms.NO_TRANSFORMS;
    }

    @Override
    public ItemOverrides getOverrides() {
        return ItemOverrides.EMPTY;
    }
}
