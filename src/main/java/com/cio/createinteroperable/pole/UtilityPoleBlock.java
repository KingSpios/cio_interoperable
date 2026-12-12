package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.pole.client.StreetSignClient;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Utility Pole: one item that builds a whole wooden pole column, assembled
 * from the part models in {@code models/block/utility_pole/} by
 * {@code pole.client.UtilityPoleModel}. The grid-neutral half; a subclass per
 * grid (Electro Energetics, Power Grid) supplies the connector item and the
 * block entity ({@link UtilityPoleFittings}), and registers the pins as wire
 * nodes. A block is wired for one grid only and refuses the other's connector,
 * but one column can mix them: either grid's pole stacks on either's.
 *
 * <p><b>A real fence post.</b> It extends {@link FenceBlock}, because Electro
 * Energetics finds poles by {@code instanceof FenceBlock} (catenary holders,
 * pole mounts, warning signs attach to it), and it keeps the fence's 1.5-block
 * collision so mobs can't jump it. It never joins neighbouring fences, and it
 * is not in {@code #minecraft:fences} (which would let fences join it and leads
 * tie to it), so it stays a lone post.</p>
 *
 * <p><b>Segments</b> ({@link #SEGMENT}, see {@link #segmentAt}): placed on
 * anything but a pole it is the {@link UtilityPoleSegment#BASE}, whose junction
 * box (left and right wire nubs) faces the player. Placed on a pole it is the
 * {@link UtilityPoleSegment#TOP}; a pole on a TOP turns it into a
 * {@link UtilityPoleSegment#MID}. Right-clicking a TOP with a Utility Pole
 * (of either grid) stacks the new one on top from any face.</p>
 *
 * <p><b>Fittings</b>, all on the four side faces, all stored in the
 * block entity's {@link UtilityPoleLayout} and never reaching
 * outside the block:</p>
 * <ul>
 *   <li>MID + connector: a connector mount on that side (the bands go on with
 *   the first mount on any side) with a pin in the slot at the height clicked
 *   (the nearest free one if that's taken), up to {@link UtilityPoleLayout#MAX_CONNECTOR_PINS};
 *   a wrench takes off the pin nearest the height clicked.</li>
 *   <li>MID or TOP + any sign: a street sign on that side ({@link StreetSign}); a
 *   screen asks what it says (the same sign, or an empty hand, on it again edits
 *   it), a dye paints its face, a wrench takes it off. A side holds a sign or
 *   connectors / a pole mount / a device, not both.</li>
 *   <li>MID + Electro Energetics' Hanging Glass Insulator: a hanging point
 *   (a wire node on the post's face, no model) on that side, which the
 *   insulator string then hangs from; a wrench takes it off again.</li>
 *   <li>MID + sneak-click with Electro Energetics' own Connector: CEE's
 *   Connector block, placed against that side, sits flush on the post
 *   ({@link PoleInsulators}); that side then takes no connector rack.</li>
 *   <li>MID or TOP + a device ({@link UtilityPoleMounts}) placed against a
 *   side: that side shows the bracket the device hangs on &mdash; a block
 *   mount (MID only), a fixture mount or a factory light mount. A side holds
 *   connectors (or a pole mount) or a device, not both.</li>
 *   <li>TOP + connector: a pole mount (short cross-arm with one pin) on that
 *   side. The first one fixes the axis: after an east or west one, only east
 *   and west react, and likewise north and south.</li>
 *   <li>MID or TOP + Iron Bars on a free side: a metal arm ({@link UtilityPoleMetalArmBlock}),
 *   its own block in the next space over, whose flat top takes connectors and devices;
 *   Iron Bars again lengthen it to two blocks.</li>
 *   <li>TOP + wooden fence on a pole mount: an extended arm, its own block
 *   ({@link UtilityPoleArmBlock}) in the next space over, where more connectors
 *   add its pins: four on the whole arm.</li>
 * </ul>
 * <p>Every fitting consumes its item (survival) and gives it back when a wrench
 * takes it off (last one first) or the pole is broken. A wrench on a BASE turns
 * its junction box.</p>
 *
 * <p><b>The BASE's junction box</b> is the pole's hollow: behind a door
 * ({@link #OPEN}, an empty-hand click opens and shuts it) sit eight nubs, a
 * fuse and the power lever ({@link #LEVER}, on until an empty hand clicks it).
 * On each side, left and right, the lever joins the nub below the fuse to the
 * one above it (terminals 2 and 3, counting from the bottom): on, energy goes
 * through; off, it's cut. Terminals 1 are free nodes of their own; terminals 4
 * (the top pair) are the streetlighting pins: while they carry a lamp's
 * voltage, every Streetlight hung on the column runs off them
 * ({@link PoleLighting}). Every nub is a wire node of the pole's grid.</p>
 *
 * <p><b>Wood.</b> Right-clicking any pole block with an item in
 * {@link #WOODS} (every log and stripped log, via {@code #minecraft:logs}) makes
 * the whole column, cross-arms and extended arms included, wear that block's
 * bark; the item isn't used up. A pole added to a column takes the column's wood.
 * Any concrete ({@link #CONCRETES}) puts it in the artist's concrete texture, whatever its colour.
 * A Create casing in {@link #CASINGS} works the same way, the pole then framed
 * in the casing's metal edges.</p>
 */
public abstract class UtilityPoleBlock<T extends BlockEntity & UtilityPoleFittings> extends FenceBlock implements IBE<T>, IWrenchable {
    public static final EnumProperty<UtilityPoleSegment> SEGMENT = EnumProperty.create("segment", UtilityPoleSegment.class);
    /** The BASE's junction box faces this way. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** The BASE's junction box door. */
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    /** The BASE's power lever: on (the fuse's lines closed) by default. */
    public static final BooleanProperty LEVER = BooleanProperty.create("lever");
    /**
     * Blocks whose bark a pole can wear; {@code #minecraft:logs} plus anything added to the tag. With Create Industrial
     * Architecture installed that includes its Metal Pillars (and the slightly rusted / rusted ones): like a log, a pillar's
     * side wraps the pole and its top caps the ends, where its Metal Plate Blocks (in {@link #CASINGS}) frame it instead.
     */
    public static final TagKey<Item> WOODS = TagKey.create(Registries.ITEM, CreateInteroperable.rl("utility_pole_woods"));
    /** Create casings a pole can wear instead, framed in their metal (see the model); Andesite Casing, and, with Create
     * Industrial Architecture installed, its Metal Plate Block and the slightly rusted / rusted variants. */
    public static final TagKey<Item> CASINGS = TagKey.create(Registries.ITEM, CreateInteroperable.rl("utility_pole_casings"));
    /** Concrete blocks: any of them puts the pole's wooden parts in the artist's concrete texture ({@code concrete_pole}). */
    public static final TagKey<Item> CONCRETES = TagKey.create(Registries.ITEM, CreateInteroperable.rl("utility_pole_concretes"));
    /** Every grid's pole, so one can tell the other grid's connector from any other item. */
    private static final List<UtilityPoleBlock<?>> KINDS = new CopyOnWriteArrayList<>();

    protected UtilityPoleBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SEGMENT, UtilityPoleSegment.BASE).setValue(FACING, Direction.SOUTH)
                .setValue(OPEN, false).setValue(LEVER, true));
        KINDS.add(this);
    }

    /** Whether {@code stack} is the connector of some pole, this one's or another grid's. */
    static boolean isAnyConnector(ItemStack stack) {
        for (UtilityPoleBlock<?> kind : KINDS) {
            if (kind.isConnector(stack)) {
                return true;
            }
        }
        return false;
    }

    /** Another grid's connector on this pole: said in the action bar, so it isn't placed as a block against the pole either. */
    ItemInteractionResult wrongConnector(Level level, BlockPos pos, Player player) {
        return deny(level, pos, player, Lang.component("utility_pole.wrong_connector", connectorItem().getHoverName()));
    }

    // --- Grid hooks ---------------------------------------------------

    /** The grid's connector item, the one that adds a pin. */
    protected abstract boolean isConnector(ItemStack stack);

    /** What one pin gives back. */
    protected abstract ItemStack connectorItem();

    /**
     * The grid's hanging insulator, which hangs from an existing wire node near the click
     * (Electro Energetics' Hanging Glass Insulator). Used on a MID's side it first gets a
     * hanging point there. None by default.
     */
    protected boolean isHanger(ItemStack stack) {
        return false;
    }

    /** Whether a Hopper puts a built-in wire riser section on this pole's sides ({@link UtilityPoleRisers}). None by default. */
    protected boolean takesRisers() {
        return false;
    }

    /** The block a fence extends a pole mount into. */
    protected abstract UtilityPoleArmBlock extendedArm();

    /** Re-registers this block's pins as the grid's wire attach points (server). */
    protected abstract void syncNodes(ServerLevel level, BlockPos pos, BlockState state);

    // --- State --------------------------------------------------------

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SEGMENT, FACING, OPEN, LEVER);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        return defaultBlockState()
                .setValue(WATERLOGGED, level.getFluidState(pos).getType() == Fluids.WATER)
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(SEGMENT, segmentAt(level, pos));
    }

    /** Joins the column's wood: the pole below's, or the one above's when placed underneath. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        T pole = getBlockEntity(level, pos);
        if (!level.isClientSide && pole != null) {
            Block below = woodAt(level, pos.below()), above = woodAt(level, pos.above());
            pole.setWood(below != null ? below : above);
        }
    }

    @Nullable
    private static Block woodAt(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof UtilityPoleFittings pole ? pole.wood() : null;
    }

    /**
     * BASE with no pole below, MID with poles above and below, TOP otherwise &mdash;
     * except that a fitted block keeps the segment it was fitted as (a MID with
     * connector mounts, a TOP with pole mounts) until its fittings come off, so
     * breaking a neighbouring pole never drops anybody's wires.
     */
    public static UtilityPoleSegment segmentAt(BlockGetter level, BlockPos pos) {
        UtilityPoleLayout layout = layoutAt(level, pos);
        if (layout.hasConnectorMounts() || layout.hasHangers()) {
            return UtilityPoleSegment.MID;
        }
        if (layout.hasPoleMounts()) {
            return UtilityPoleSegment.TOP;
        }
        if (!(level.getBlockState(pos.below()).getBlock() instanceof UtilityPoleBlock)) {
            return UtilityPoleSegment.BASE;
        }
        return level.getBlockState(pos.above()).getBlock() instanceof UtilityPoleBlock
                ? UtilityPoleSegment.MID : UtilityPoleSegment.TOP;
    }

    /**
     * Never joins its neighbours by itself like a fence would; only the poles above and below
     * matter. The one exception is a BASE's fence rails ({@link #hasFenceRails}), which only a
     * wrench puts on. They come off by themselves when the fence beside them goes, or when the
     * block stops being a BASE.
     */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        if (direction.getAxis().isVertical() && layoutAt(level, pos).hasRisers() && !level.isClientSide()) {
            // The riser's sections come from the poles above and below: its pins may have changed.
            level.scheduleTick(pos, this, 1);
        }
        if (direction.getAxis().isHorizontal()) {
            return hasFenceRails(state, direction) && !fenceRailsFit(state, direction, neighborState)
                    ? state.setValue(PROPERTY_BY_DIRECTION.get(direction), false) : state;
        }
        BlockState next = state.setValue(SEGMENT, segmentAt(level, pos));
        return next.getValue(SEGMENT) == UtilityPoleSegment.BASE ? next : withoutFenceRails(next);
    }

    // --- Fence rails (BASE) -------------------------------------------

    /**
     * Whether the BASE shows fence rails on {@code side}: vanilla's fence arm, cut to the
     * pole's own space and wearing the fence's texture, with the fence beside it reaching
     * back. Kept in the fence states the pole inherits from {@link FenceBlock}, which it
     * otherwise never sets, so the fence's own {@code connectsTo} can see them
     * ({@code mixin/FenceRailsMixin}) and the fence collision follows.
     */
    public static boolean hasFenceRails(BlockState state, Direction side) {
        return side.getAxis().isHorizontal() && state.getValue(PROPERTY_BY_DIRECTION.get(side));
    }

    /**
     * Whether a BASE can put rails on {@code side} toward {@code neighbour}: any block in
     * {@code #minecraft:fences} built on {@link FenceBlock} (but not another pole), and not on
     * the junction box's side, where the door swings out.
     */
    public static boolean fenceRailsFit(BlockState pole, Direction side, BlockState neighbour) {
        return pole.getValue(SEGMENT) == UtilityPoleSegment.BASE && side.getAxis().isHorizontal() && side != pole.getValue(FACING)
                && neighbour.getBlock() instanceof FenceBlock && !(neighbour.getBlock() instanceof UtilityPoleBlock<?>)
                && neighbour.is(BlockTags.FENCES);
    }

    private static BlockState withoutFenceRails(BlockState state) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            state = state.setValue(PROPERTY_BY_DIRECTION.get(side), false);
        }
        return state;
    }

    /** The junction box's next side clockwise without fence rails; null when every other side has them. */
    @Nullable
    private static Direction nextBoxSide(BlockState state) {
        Direction side = state.getValue(FACING);
        for (int i = 0; i < 3; i++) {
            side = side.getClockWise();
            if (!hasFenceRails(state, side)) {
                return side;
            }
        }
        return null;
    }

    /** Any state change (a new segment, a turned junction box) re-checks the fittings and the wire nodes next tick. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide) {
            PoleChanges.bump();
            if (!level.getBlockTicks().hasScheduledTick(pos, this)) {
                level.scheduleTick(pos, this, 1);
            }
        }
    }

    /** A removed pole changes its neighbours' risers: the CEE pole devices re-read the world ({@link PoleChanges}). */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide) {
            PoleChanges.bump();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /**
     * Syncs the wire nodes. Also drops whatever the segment can't carry, which
     * {@link #segmentAt} never produces itself: it only tidies up after a world
     * edit or an old save.
     */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        T pole = getBlockEntity(level, pos);
        if (pole != null) {
            UtilityPoleLayout layout = pole.layout();
            UtilityPoleLayout kept = layout.keptBy(state.getValue(SEGMENT));
            int dropped = layout.connectorCount() - kept.connectorCount();
            if (dropped > 0) {
                popResource(level, pos, connectorItem().copyWithCount(dropped));
                pole.setLayout(kept);
            }
            if (state.getValue(SEGMENT) == UtilityPoleSegment.BASE && !pole.signs().isEmpty()) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    StreetSign sign = pole.signs().at(side);
                    if (sign != null) {
                        popResource(level, pos, sign.itemStack());
                    }
                }
                pole.setSigns(UtilityPoleSigns.EMPTY);
            }
        }
        syncNodes(level, pos, state);
        // The wire nodes may have changed: the CEE pole devices re-read ({@link PoleChanges}).
        PoleChanges.bump();
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return super.rotate(state, rotation).setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return super.mirror(state, mirror).setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    // --- Shape --------------------------------------------------------

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        UtilityPoleLayout layout = layoutAt(level, pos);
        return UtilityPoleShapes.pole(state, layout, visibleMounts(level, pos, state, layout), signsAt(level, pos).sides(),
                UtilityPoleRisers.packed(level, pos, layout));
    }

    public static UtilityPoleLayout layoutAt(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof UtilityPoleFittings pole ? pole.layout() : UtilityPoleLayout.EMPTY;
    }

    public static UtilityPoleSigns signsAt(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof UtilityPoleFittings pole ? pole.signs() : UtilityPoleSigns.EMPTY;
    }

    /** Any sign, standing or hanging, makes a street sign. */
    static boolean isStreetSign(ItemStack stack) {
        return stack.is(ItemTags.SIGNS) || stack.is(ItemTags.HANGING_SIGNS);
    }

    /**
     * The side a click belongs to for street signs: the side of the sign whose
     * hinge or plate (the part inside this block, drawn south) it landed on, else
     * the clicked face when that's a side.
     */
    @Nullable
    static Direction signSide(BlockPos pos, UtilityPoleSigns signs, Vec3 location, Direction face) {
        Vec3 local = location.subtract(Vec3.atLowerCornerOf(pos));
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (signs.at(side) != null) {
                Vec3 at = UtilityPoleNodes.turn(local, side, Direction.SOUTH).scale(16);
                if (at.x >= 7.25 && at.x <= 8.75 && at.y >= 0.25 && at.y <= 4.75 && at.z >= 10.25 && at.z <= 16.1) {
                    return side;
                }
            }
        }
        return face.getAxis().isHorizontal() ? face : null;
    }

    /**
     * The brackets showing on this pole block, packed as {@link UtilityPoleMounts#bit}:
     * a device hangs against the side, the side is free (no connectors on a MID,
     * no pole mount on a TOP), and the segment carries that kind (a BASE none, a
     * TOP no block or transformer mount).
     */
    public static long visibleMounts(BlockGetter level, BlockPos pos, BlockState state, UtilityPoleLayout layout) {
        UtilityPoleSegment segment = state.getValue(SEGMENT);
        if (segment == UtilityPoleSegment.BASE) {
            return 0;
        }
        int taken = (segment == UtilityPoleSegment.MID ? layout.connectorMountSides() : layout.poleMounts())
                | signsAt(level, pos).sides() | layout.risers();
        long mounts = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if ((taken & UtilityPoleLayout.bit(side)) != 0) {
                continue;
            }
            BlockPos devicePos = pos.relative(side);
            BlockState device = level.getBlockState(devicePos);
            UtilityPoleMounts.Kind kind = UtilityPoleMounts.kindAt(device, side);
            // A stack of the same device (Electro Energetics' Voltage Regulators stack) stands on
            // one shelf: only the bottom one gets the transformer bracket.
            if (kind == UtilityPoleMounts.Kind.TRANSFORMER && level.getBlockState(devicePos.below()).is(device.getBlock())) {
                continue;
            }
            // A device standing on a metal arm, or hung under one, is held by the arm: no second bracket from the pole beside it.
            if (kind != null && UtilityPoleMetalArmBlock.onArm(level, devicePos)) {
                continue;
            }
            if (kind != null && (!kind.midOnly() || segment == UtilityPoleSegment.MID)) {
                mounts |= UtilityPoleMounts.packed(kind, side, device);
            }
        }
        return mounts;
    }

    private static boolean holdsDevice(Level level, BlockPos pos, BlockState state, UtilityPoleLayout layout, Direction side) {
        return (UtilityPoleMounts.anySides(visibleMounts(level, pos, state, layout)) & UtilityPoleLayout.bit(side)) != 0;
    }

    // --- Fitting things -----------------------------------------------

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        UtilityPoleSegment segment = state.getValue(SEGMENT);
        if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof UtilityPoleBlock) {
            return segment == UtilityPoleSegment.TOP ? raise(stack, level, pos, player, hand)
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if ((stack.is(WOODS) || stack.is(CASINGS) || stack.is(CONCRETES)) && stack.getItem() instanceof BlockItem log) {
            return reclothe(log, level, pos);
        }
        if (segment != UtilityPoleSegment.BASE && (isStreetSign(stack) || stack.getItem() instanceof DyeItem)) {
            ItemInteractionResult signed = useOnStreetSign(stack, state, level, pos, player, hit);
            if (signed != null) {
                return signed;
            }
        }
        Direction side = hit.getDirection();
        T pole = getBlockEntity(level, pos);
        if (side.getAxis().isVertical() || pole == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (UtilityPolePinLadders.isLadderItem(stack)) {
            return addPinLadder(stack, state, level, pos, player, side, pole);
        }
        if (pole.layout().pinLadderOn(side) && (stack.is(Items.HOPPER) || isHanger(stack) || isConnector(stack)
                || UtilityPoleMetalArmBlock.isArmItem(stack) || stack.is(ItemTags.WOODEN_FENCES) || UtilityPoleMounts.isDevice(stack))) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_pin_ladder"));
        }
        if (stack.is(Items.HOPPER) && takesRisers()) {
            return addRiser(stack, state, level, pos, player, side, pole);
        }
        if (segment == UtilityPoleSegment.MID && isHanger(stack)) {
            return addHanger(level, pos, side, pole);
        }
        if (isConnector(stack)) {
            return switch (segment) {
                case MID -> addConnectorPin(stack, state, level, pos, player, side, pole, hit.getLocation().y - pos.getY());
                case TOP -> addPoleMount(stack, state, level, pos, player, side, pole);
                case BASE -> ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            };
        }
        if (segment != UtilityPoleSegment.BASE && isAnyConnector(stack)) {
            return wrongConnector(level, pos, player);
        }
        if (segment == UtilityPoleSegment.TOP && stack.is(ItemTags.WOODEN_FENCES) && pole.layout().hasPoleMount(side)) {
            return extendArm(stack, level, pos, player, side);
        }
        if (segment != UtilityPoleSegment.BASE && UtilityPoleMetalArmBlock.isArmItem(stack)) {
            return metalArm(stack, state, level, pos, player, side, pole);
        }
        if (UtilityPoleMounts.isDevice(stack)) {
            if (pole.signs().at(side) != null) {
                return deny(level, pos, player, Lang.component("utility_pole.side_holds_sign"));
            }
            if (segment == UtilityPoleSegment.MID && pole.layout().hasConnectorMount(side)) {
                return deny(level, pos, player, Lang.component("utility_pole.side_has_connectors"));
            }
            if (segment == UtilityPoleSegment.TOP && pole.layout().hasPoleMount(side)) {
                return deny(level, pos, player, Lang.component("utility_pole.side_has_pole_mount"));
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /**
     * A sign or a dye on a MID or TOP: a sign puts up a street sign on a free side
     * (and asks what it says) or edits the one there; a dye paints one. Null when
     * the click is none of these, so the usual handling goes on.
     */
    @Nullable
    private ItemInteractionResult useOnStreetSign(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                  BlockHitResult hit) {
        T pole = getBlockEntity(level, pos);
        if (pole == null) {
            return null;
        }
        UtilityPoleSigns signs = pole.signs();
        Direction side = signSide(pos, signs, hit.getLocation(), hit.getDirection());
        if (side == null) {
            return null;
        }
        StreetSign sign = signs.at(side);
        if (stack.getItem() instanceof DyeItem dye) {
            if (sign == null) {
                return null;
            }
            if (!level.isClientSide && sign.color() != dye.getDyeColor()) {
                pole.setSigns(signs.with(side, sign.withColor(dye.getDyeColor())));
                level.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 1f, 1f);
                stack.consume(1, player);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (sign != null) {
            if (level.isClientSide) {
                StreetSignClient.openEditor(pos, side, sign.text());
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        UtilityPoleLayout layout = pole.layout();
        if (layout.hasConnectorMount(side) || layout.hasPoleMount(side) || holdsDevice(level, pos, state, layout, side)
                || hasMetalArm(level, pos, side) || layout.hasRiser(side) || layout.pinLadderOn(side)) {
            return deny(level, pos, player, Lang.component("utility_pole.side_taken_for_sign"));
        }
        if (level.isClientSide) {
            StreetSignClient.openEditor(pos, side, "");
        } else {
            pole.setSigns(signs.with(side, new StreetSign("", null, BuiltInRegistries.ITEM.getKey(stack.getItem()))));
            fitted(stack, level, pos, player);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The whole column, BASE to TOP, takes {@code log}'s bark. The log stays in hand. */
    private static ItemInteractionResult reclothe(BlockItem log, Level level, BlockPos pos) {
        if (!level.isClientSide) {
            Block wood = log.getBlock();
            BlockPos bottom = pos;
            while (level.getBlockState(bottom.below()).getBlock() instanceof UtilityPoleBlock) {
                bottom = bottom.below();
            }
            boolean changed = false;
            for (BlockPos at = bottom; level.getBlockState(at).getBlock() instanceof UtilityPoleBlock; at = at.above()) {
                if (level.getBlockEntity(at) instanceof UtilityPoleFittings pole && pole.wood() != wood) {
                    pole.setWood(wood);
                    changed = true;
                }
            }
            if (changed) {
                SoundType sound = wood.defaultBlockState().getSoundType();
                level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8f);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A Utility Pole on a TOP goes on top of it, whichever face was clicked; the TOP becomes a MID. */
    private ItemInteractionResult raise(ItemStack stack, Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (layoutAt(level, pos).hasPoleMounts()) {
            return deny(level, pos, player, Lang.component("utility_pole.remove_pole_mounts_first"));
        }
        if (!(stack.getItem() instanceof BlockItem item)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        BlockHitResult onTop = new BlockHitResult(Vec3.upFromBottomCenterOf(pos, 1), Direction.UP, pos, false);
        InteractionResult placed = item.place(new BlockPlaceContext(player, hand, stack, onTop));
        return placed.consumesAction() ? ItemInteractionResult.sidedSuccess(level.isClientSide)
                : deny(level, pos, player, Lang.component("utility_pole.no_room_above"));
    }

    /** A connector pin in the slot at {@code clickY} (0..1 up the block), or the nearest free slot to it. */
    private ItemInteractionResult addConnectorPin(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                  Direction side, T pole, double clickY) {
        UtilityPoleLayout layout = pole.layout();
        int pins = layout.connectorPinMask(side);
        if (pins == 0 && pole.signs().at(side) != null) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_sign"));
        }
        if (pins == 0 && (holdsDevice(level, pos, state, layout, side) || PoleInsulators.hangsOn(level, pos, side))) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_device"));
        }
        if (pins == 0 && layout.hasRiser(side)) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_riser"));
        }
        if (pins == 0 && hasMetalArm(level, pos, side)) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_metal_arm"));
        }
        int slot = UtilityPoleNodes.connectorSlotAt(clickY, ~pins & ((1 << UtilityPoleLayout.MAX_CONNECTOR_PINS) - 1));
        if (slot < 0) {
            return deny(level, pos, player, Lang.component("utility_pole.connector_mount_full"));
        }
        if (!level.isClientSide) {
            fitted(stack, level, pos, player);
            pole.setLayout(layout.withConnectorPin(side, slot, true));
            syncNodes((ServerLevel) level, pos, state);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * Gives a MID side without connector pins a hanging point and passes the click on, so
     * the held hanging insulator then hangs from it (the item looks for a node near the
     * click). A side with pins already has nodes of its own for it.
     */
    private ItemInteractionResult addHanger(Level level, BlockPos pos, Direction side, T pole) {
        UtilityPoleLayout layout = pole.layout();
        if (!level.isClientSide && !layout.hasConnectorMount(side) && !layout.hasHanger(side)) {
            pole.setLayout(layout.withHanger(side, true));
            syncNodes((ServerLevel) level, pos, level.getBlockState(pos));
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    private ItemInteractionResult addPoleMount(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                               Direction side, T pole) {
        UtilityPoleLayout layout = pole.layout();
        Direction.Axis axis = layout.poleMountAxis();
        if (axis != null && axis != side.getAxis()) {
            return deny(level, pos, player, Lang.component("utility_pole.pole_mount_axis",
                    Lang.component(axis == Direction.Axis.X ? "utility_pole.axis.x" : "utility_pole.axis.z")));
        }
        if (layout.hasPoleMount(side)) {
            BlockPos armPos = pos.relative(side);
            BlockState arm = level.getBlockState(armPos);
            if (arm.getBlock() instanceof UtilityPoleArmBlock armBlock && UtilityPoleArmBlock.extendsFrom(arm, side)) {
                return armBlock.addPin(stack, arm, level, armPos, player);
            }
            return deny(level, pos, player, Lang.component("utility_pole.pole_mount_needs_fence"));
        }
        if (holdsDevice(level, pos, state, layout, side)) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_device"));
        }
        if (hasMetalArm(level, pos, side)) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_metal_arm"));
        }
        if (layout.hasRiser(side)) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_riser"));
        }
        if (pole.signs().at(side) != null) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_sign"));
        }
        if (!level.isClientSide) {
            fitted(stack, level, pos, player);
            pole.setLayout(layout.withPoleMount(side, true));
            syncNodes((ServerLevel) level, pos, level.getBlockState(pos));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * A Hopper on a side: a wire riser section there ({@link UtilityPoleRisers}). It joins the
     * sections on the same side above and below into one riser, so their pins change too.
     * The side must hold nothing else; on a BASE not the junction box's side.
     */
    private ItemInteractionResult addRiser(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                           Direction side, T pole) {
        UtilityPoleLayout layout = pole.layout();
        if (layout.hasRiser(side)) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_riser"));
        }
        boolean taken = layout.hasConnectorMount(side) || layout.hasPoleMount(side) || layout.hasHanger(side)
                || pole.signs().at(side) != null || hasMetalArm(level, pos, side) || holdsDevice(level, pos, state, layout, side)
                || PoleInsulators.hangsOn(level, pos, side) || layout.pinLadderOn(side) || hasFenceRails(state, side)
                || (state.getValue(SEGMENT) == UtilityPoleSegment.BASE && state.getValue(FACING) == side);
        if (taken) {
            return deny(level, pos, player, Lang.component("utility_pole.side_taken_for_riser"));
        }
        if (!level.isClientSide) {
            fitted(stack, level, pos, player);
            pole.setLayout(layout.withRiser(side, true));
            risersChanged((ServerLevel) level, pos, state);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * Scaffolding on a side: a pin ladder on this block ({@link UtilityPolePinLadders}), its pins
     * across the clicked face (north or south clicked: pins east-west). Both pin sides must be free;
     * on a BASE neither may be the junction box's side.
     */
    private ItemInteractionResult addPinLadder(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                               Direction clicked, T pole) {
        UtilityPoleLayout layout = pole.layout();
        if (layout.pinLadder() != 0) {
            return deny(level, pos, player, Lang.component("utility_pole.has_pin_ladder"));
        }
        Direction.Axis axis = UtilityPolePinLadders.axisFor(clicked);
        for (Direction side : new Direction[]{Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE),
                Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE)}) {
            boolean taken = layout.hasConnectorMount(side) || layout.hasPoleMount(side) || layout.hasHanger(side)
                    || layout.hasRiser(side) || pole.signs().at(side) != null || hasMetalArm(level, pos, side)
                    || holdsDevice(level, pos, state, layout, side) || PoleInsulators.hangsOn(level, pos, side)
                    || hasFenceRails(state, side)
                    || (state.getValue(SEGMENT) == UtilityPoleSegment.BASE && state.getValue(FACING) == side);
            if (taken) {
                return deny(level, pos, player, Lang.component("utility_pole.side_taken_for_pin_ladder"));
            }
        }
        if (!level.isClientSide) {
            int item = UtilityPolePinLadders.itemNumber(stack);
            fitted(stack, level, pos, player);
            pole.setLayout(layout.withPinLadder(axis, item));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A riser section went on or off: this block's pins and its neighbours' (their sections change) sync again. */
    private void risersChanged(ServerLevel level, BlockPos pos, BlockState state) {
        syncNodes(level, pos, state);
        PoleChanges.bump();
        for (BlockPos at : new BlockPos[]{pos.above(), pos.below()}) {
            BlockState there = level.getBlockState(at);
            if (there.getBlock() instanceof UtilityPoleBlock<?> other) {
                level.scheduleTick(at, other, 1);
            }
        }
    }

    /** Whether a metal arm stands out from this pole's {@code side}. */
    static boolean hasMetalArm(BlockGetter level, BlockPos pos, Direction side) {
        return UtilityPoleMetalArmBlock.standsOut(level.getBlockState(pos.relative(side)), side);
    }

    /**
     * Iron Bars on a MID or TOP side: a metal arm there, or the arm already there lengthened.
     * The side must hold nothing else (no connectors, cross-arm or street sign; a device there
     * leaves no room anyway).
     */
    private ItemInteractionResult metalArm(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                           Direction side, T pole) {
        BlockPos armPos = pos.relative(side);
        BlockState arm = level.getBlockState(armPos);
        if (UtilityPoleMetalArmBlock.standsOut(arm, side)) {
            return ((UtilityPoleMetalArmBlock) arm.getBlock()).lengthen(stack, arm, level, armPos, player);
        }
        UtilityPoleLayout layout = pole.layout();
        if (pole.signs().at(side) != null) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_sign"));
        }
        if (layout.hasConnectorMount(side)) {
            return deny(level, pos, player, Lang.component("utility_pole.side_has_connectors"));
        }
        if (layout.hasPoleMount(side)) {
            return deny(level, pos, player, Lang.component("utility_pole.side_has_pole_mount"));
        }
        if (layout.hasRiser(side)) {
            return deny(level, pos, player, Lang.component("utility_pole.side_holds_riser"));
        }
        return UtilityPoleMetalArmBlock.putUp(stack, level, pos, player, side);
    }

    private ItemInteractionResult extendArm(ItemStack stack, Level level, BlockPos pos, Player player, Direction side) {
        BlockPos armPos = pos.relative(side);
        BlockState there = level.getBlockState(armPos);
        if (there.getBlock() instanceof UtilityPoleArmBlock) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!there.canBeReplaced()) {
            return deny(level, pos, player, Lang.component("utility_pole.no_room_for_arm"));
        }
        if (!level.isClientSide) {
            fitted(stack, level, pos, player);
            level.setBlockAndUpdate(armPos, extendedArm().defaultBlockState().setValue(UtilityPoleArmBlock.FACING, side));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * An empty hand works the BASE's junction box: the closed door opens, the
     * lever behind it flips, anything else on the open box shuts the door. No
     * leads: the pole isn't in {@code #minecraft:fences}, so a knot tied to it
     * would just fall off.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (state.getValue(SEGMENT) != UtilityPoleSegment.BASE && player.getMainHandItem().isEmpty()) {
            UtilityPoleSigns signs = signsAt(level, pos);
            Direction side = signs.isEmpty() ? null : signSide(pos, signs, hitResult.getLocation(), hitResult.getDirection());
            StreetSign sign = side == null ? null : signs.at(side);
            if (sign == null) {
                return InteractionResult.PASS;
            }
            if (level.isClientSide) {
                StreetSignClient.openEditor(pos, side, sign.text());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (state.getValue(SEGMENT) != UtilityPoleSegment.BASE || !player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (flipLever(level, pos, state, hitResult.getLocation())) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        // The click in the frame the box is drawn in, opening south, in pixels.
        Vec3 at = boxFrame(pos, state, hitResult.getLocation());
        boolean open = state.getValue(OPEN);
        boolean onBox = at.y >= 1.5 && at.y <= 15.5 && (open
                ? at.z >= 9.5 && at.x >= 5.5 && at.x <= 12.5
                : at.z >= 9.5 && at.x >= 5.5 && at.x <= 10.5);
        if (!onBox) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            level.setBlockAndUpdate(pos, state.setValue(OPEN, !open));
            level.playSound(null, pos, open ? SoundEvents.IRON_TRAPDOOR_CLOSE : SoundEvents.IRON_TRAPDOOR_OPEN,
                    SoundSource.BLOCKS, 0.5f, 1.4f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** {@code location} in the frame the BASE's box is drawn in (opening south), in pixels. */
    private static Vec3 boxFrame(BlockPos pos, BlockState state, Vec3 location) {
        return UtilityPoleNodes.turn(location.subtract(Vec3.atLowerCornerOf(pos)), state.getValue(FACING), Direction.SOUTH).scale(16);
    }

    /**
     * Flips the power lever if {@code location} (an empty-hand click) lands
     * anywhere on the open box's middle: the lever, the fuse, the four nubs
     * round them and the casing in front &mdash; the lever itself is only 2 px,
     * and an empty hand has nothing else to do there (wiring a nub takes a wire
     * in hand). Wires hung on those nubs cover the lever, so a click on one of
     * them comes here too ({@code mixin/powergrid/WireEntityLeverMixin}). True
     * if it flipped (on both sides; the server does the work).
     */
    public static boolean flipLever(Level level, BlockPos pos, BlockState state, Vec3 location) {
        if (!(state.getBlock() instanceof UtilityPoleBlock<?>) || state.getValue(SEGMENT) != UtilityPoleSegment.BASE
                || !state.getValue(OPEN)) {
            return false;
        }
        Vec3 at = boxFrame(pos, state, location);
        if (at.x < 5.8 || at.x > 10.2 || at.y < 5.5 || at.y > 10.8 || at.z < 7.5 || at.z > 11.6) {
            return false;
        }
        if (!level.isClientSide) {
            boolean on = !state.getValue(LEVER);
            level.setBlockAndUpdate(pos, state.setValue(LEVER, on));
            level.playSound(null, pos, on ? SoundEvents.STONE_BUTTON_CLICK_ON : SoundEvents.STONE_BUTTON_CLICK_OFF,
                    SoundSource.BLOCKS, 0.4f, on ? 0.7f : 0.6f);
        }
        return true;
    }

    // --- Taking things off --------------------------------------------

    /** The last fitting on the clicked side comes off; on a BASE the junction box turns. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        Direction side = context.getClickedFace();
        UtilityPoleSegment segment = state.getValue(SEGMENT);
        T riserPole = getBlockEntity(level, pos);
        if (side.getAxis().isHorizontal() && riserPole != null && riserPole.layout().hasRiser(side)) {
            if (!level.isClientSide) {
                riserPole.setLayout(riserPole.layout().withRiser(side, false));
                takenOff(new ItemStack(Items.HOPPER), level, pos, player);
                risersChanged((ServerLevel) level, pos, state);
            }
            return InteractionResult.SUCCESS;
        }
        if (side.getAxis().isHorizontal() && riserPole != null && riserPole.layout().pinLadderOn(side)) {
            if (!level.isClientSide) {
                ItemStack back = UtilityPolePinLadders.itemBack(riserPole.layout());
                riserPole.setLayout(riserPole.layout().withPinLadder(null, 0));
                takenOff(back, level, pos, player);
            }
            return InteractionResult.SUCCESS;
        }
        if (segment == UtilityPoleSegment.BASE) {
            // A fence beside the clicked side: the wrench joins the pole to it, or parts them again.
            if (fenceRailsFit(state, side, level.getBlockState(pos.relative(side)))) {
                if (!level.isClientSide) {
                    boolean on = !hasFenceRails(state, side);
                    level.setBlockAndUpdate(pos, state.setValue(PROPERTY_BY_DIRECTION.get(side), on));
                    if (on) {
                        IWrenchable.playRotateSound(level, pos);
                    } else {
                        IWrenchable.playRemoveSound(level, pos);
                    }
                }
                return InteractionResult.SUCCESS;
            }
            // Otherwise the junction box turns, skipping sides joined to a fence.
            Direction next = nextBoxSide(state);
            if (next == null) {
                if (!level.isClientSide && player != null) {
                    player.displayClientMessage(Lang.component("utility_pole.box_fenced_in"), true);
                    AllSoundEvents.DENY.playOnServer(level, pos);
                }
                return InteractionResult.SUCCESS;
            }
            if (!level.isClientSide) {
                level.setBlockAndUpdate(pos, state.setValue(FACING, next));
                IWrenchable.playRotateSound(level, pos);
            }
            return InteractionResult.SUCCESS;
        }
        T pole = getBlockEntity(level, pos);
        if (pole != null && !pole.signs().isEmpty()) {
            UtilityPoleSigns signs = pole.signs();
            Direction signSide = signSide(pos, signs, context.getClickLocation(), side);
            StreetSign sign = signSide == null ? null : signs.at(signSide);
            if (sign != null) {
                if (!level.isClientSide) {
                    pole.setSigns(signs.with(signSide, null));
                    takenOff(sign.itemStack(), level, pos, player);
                }
                return InteractionResult.SUCCESS;
            }
        }
        if (side.getAxis().isVertical() || pole == null) {
            return InteractionResult.PASS;
        }
        UtilityPoleLayout layout = pole.layout();
        if (segment == UtilityPoleSegment.MID && !layout.hasConnectorMount(side) && layout.hasHanger(side)) {
            if (!level.isClientSide) {
                pole.setLayout(layout.withHanger(side, false));
                IWrenchable.playRemoveSound(level, pos);
                syncNodes((ServerLevel) level, pos, state);
                resettle(state, level, pos);
            }
            return InteractionResult.SUCCESS;
        }
        if (segment == UtilityPoleSegment.MID && layout.hasConnectorMount(side)) {
            if (!level.isClientSide) {
                // The pin nearest the height clicked.
                int slot = UtilityPoleNodes.connectorSlotAt(context.getClickLocation().y - pos.getY(), layout.connectorPinMask(side));
                pole.setLayout(layout.withConnectorPin(side, slot, false));
                takenOff(connectorItem(), level, pos, player);
                syncNodes((ServerLevel) level, pos, state);
                resettle(state, level, pos);
            }
            return InteractionResult.SUCCESS;
        }
        if (segment == UtilityPoleSegment.TOP && layout.hasPoleMount(side)) {
            BlockPos armPos = pos.relative(side);
            BlockState arm = level.getBlockState(armPos);
            if (arm.getBlock() instanceof UtilityPoleArmBlock armBlock && UtilityPoleArmBlock.extendsFrom(arm, side)) {
                return armBlock.takeOffLast(arm, level, armPos, player);
            }
            if (!level.isClientSide) {
                pole.setLayout(layout.withPoleMount(side, false));
                takenOff(connectorItem(), level, pos, player);
                syncNodes((ServerLevel) level, pos, state);
                resettle(state, level, pos);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    /** With its last fitting off, a block takes whatever segment its neighbours give it (see {@link #segmentAt}). */
    static void resettle(BlockState state, Level level, BlockPos pos) {
        level.setBlockAndUpdate(pos, state.setValue(SEGMENT, segmentAt(level, pos)));
    }

    /** The pole drops itself plus every connector fitted to it. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof UtilityPoleFittings pole) {
            if (pole.layout().connectorCount() > 0) {
                drops.add(connectorItem().copyWithCount(pole.layout().connectorCount()));
            }
            if (pole.layout().hasRisers()) {
                drops.add(new ItemStack(Items.HOPPER, Integer.bitCount(pole.layout().risers())));
            }
            if (pole.layout().pinLadder() != 0) {
                drops.add(UtilityPolePinLadders.itemBack(pole.layout()));
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                StreetSign sign = pole.signs().at(side);
                if (sign != null) {
                    drops.add(sign.itemStack());
                }
            }
        }
        return drops;
    }

    // --- Shared with the extended arm ---------------------------------

    /** A fitting went on: uses up the item (survival) and plays its own placing sound. */
    static void fitted(ItemStack stack, Level level, BlockPos pos, Player player) {
        SoundType sound = stack.getItem() instanceof BlockItem item ? item.getBlock().defaultBlockState().getSoundType() : SoundType.WOOD;
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8f);
        stack.consume(1, player);
    }

    /** A fitting came off: its item goes back to the player (survival). */
    static void takenOff(ItemStack item, Level level, BlockPos pos, Player player) {
        if (player != null && !player.isCreative()) {
            player.getInventory().placeItemBackInInventory(item);
        }
        IWrenchable.playRemoveSound(level, pos);
    }

    /**
     * A click that does nothing, said in the action bar. Consumes the click, so
     * the held connector or device isn't placed as a block instead (sneak-click
     * still places it).
     */
    static ItemInteractionResult deny(Level level, BlockPos pos, Player player, Component reason) {
        if (!level.isClientSide) {
            player.displayClientMessage(reason, true);
            AllSoundEvents.DENY.playOnServer(level, pos);
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.summary(tooltip, Component.translatable("block.createinteroperable.utility_pole.tooltip.summary"));
        Component connector = connectorItem().getHoverName();
        List<Component> lines = new ArrayList<>(List.of(
                Component.translatable("block.createinteroperable.utility_pole.tooltip"),
                Component.translatable("block.createinteroperable.utility_pole.tooltip.mid", connector),
                Component.translatable("block.createinteroperable.utility_pole.tooltip.top", connector),
                Component.translatable("block.createinteroperable.utility_pole.tooltip.sign"),
                Component.translatable("block.createinteroperable.utility_pole.tooltip.metal_arm")));
        if (takesRisers()) {
            lines.add(Component.translatable("block.createinteroperable.utility_pole.tooltip.riser"));
        }
        lines.add(Component.translatable("block.createinteroperable.utility_pole.tooltip.pin_ladder"));
        lines.add(Component.translatable("block.createinteroperable.utility_pole.tooltip.fence_rails"));
        lines.add(Component.translatable("block.createinteroperable.utility_pole.tooltip.wood"));
        lines.add(Component.translatable("block.createinteroperable.utility_pole.tooltip.wrench"));
        CIOTooltips.details(tooltip, lines.toArray(Component[]::new));
    }
}
