package com.cio.createinteroperable.streetlight.cpg;

import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.modules.PowerGridModule;
import com.cio.createinteroperable.streetlight.Streetlight;
import com.cio.createinteroperable.streetlight.StreetlightCore;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.patryk3211.powergrid.collections.ModdedTags;
import org.patryk3211.powergrid.electricity.base.ElectricBlock;
import org.patryk3211.powergrid.electricity.base.IElectric;
import org.patryk3211.powergrid.electricity.base.ITerminalPlacement;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Power Grid Streetlight: the same lamp head as the CEE one
 * ({@link Streetlight}, same models, same 98 / 115 / 331 V behaviour), its two
 * pins Power Grid terminals instead (see {@link CpgStreetlightBlockEntity} for
 * the lamp). The pins' places follow the facing and style, both in the block
 * state, so this block itself says where they are. A wrench cycles the style;
 * a Power Grid Light Bulb replaces a burnt-out bulb.
 */
public class CpgStreetlightBlock extends Block implements IElectric, IBE<CpgStreetlightBlockEntity> {
    /** Power Grid's Light Bulb; by id, as Power Grid's entries need Registrate on the compile classpath. */
    private static final ResourceLocation PG_BULB = ResourceLocation.fromNamespaceAndPath("powergrid", "light_bulb");
    /** A pin's terminal: its own 1 px cube, wherever the state puts it. */
    private static final Map<BlockState, TerminalBoundingBox[]> TERMINALS = new ConcurrentHashMap<>();

    public CpgStreetlightBlock(Properties properties) {
        super(properties.lightLevel(state -> state.getValue(Streetlight.LIGHT)));
        registerDefaultState(Streetlight.defaults(defaultBlockState()));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(Streetlight.FACING, Streetlight.STYLE, Streetlight.BULB, Streetlight.LIGHT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return Streetlight.placement(defaultBlockState(), context);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Streetlight.shape(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(Streetlight.FACING, rotation.rotate(state.getValue(Streetlight.FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(Streetlight.FACING, mirror.mirror(state.getValue(Streetlight.FACING)));
    }

    /** The wrench cycles the style, as on the CEE one; the wires follow the pins. Sneak-wrench still picks it up. */
    @Override
    public BlockState getRotatedBlockState(BlockState originalState, Direction targetedFace) {
        return originalState.cycle(Streetlight.STYLE);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        InteractionResult result = IElectric.super.onWrenched(state, context);
        if (result == InteractionResult.SUCCESS && !context.getLevel().isClientSide) {
            ElectricBlock.refreshConnectionEntities(context.getLevel(), context.getClickedPos());
        }
        return result;
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean moving) {
        super.neighborChanged(state, level, pos, block, fromPos, moving);
        StreetlightCore.onNeighborChanged(level, pos, fromPos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            StreetlightCore.clearProjection(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** Replacing a burnt-out bulb: a Power Grid Light Bulb, consumed. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (state.getValue(Streetlight.BULB) != Streetlight.Bulb.BROKEN || !BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(PG_BULB)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            CpgStreetlightBlockEntity lamp = getBlockEntity(level, pos);
            if (lamp != null) {
                lamp.repair();
            }
            level.setBlockAndUpdate(pos, state.setValue(Streetlight.BULB, Streetlight.Bulb.OFF).setValue(Streetlight.LIGHT, 0));
            AllSoundEvents.WRENCH_ROTATE.playOnServer(level, pos);
            if (!player.isCreative()) {
                stack.shrink(1);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.summary(tooltip, Component.translatable("block.createinteroperable.cpg_streetlight.tooltip"));
        CIOTooltips.details(tooltip,
                Component.translatable("block.createinteroperable.cpg_streetlight.tooltip.rating",
                        Math.round(com.cio.createinteroperable.streetlight.Streetlight.RATED_VOLTAGE), Math.round(com.cio.createinteroperable.streetlight.Streetlight.STRIKE_VOLTAGE),
                        Math.round(com.cio.createinteroperable.streetlight.Streetlight.FULL_VOLTAGE), Math.round(com.cio.createinteroperable.streetlight.Streetlight.MAX_VOLTAGE)),
                Component.translatable("block.createinteroperable.cpg_streetlight.tooltip.wrench"));
    }

    // --- Power Grid ---------------------------------------------------

    @Override
    public int terminalCount() {
        return 2;
    }

    @Nullable
    @Override
    public ITerminalPlacement terminal(BlockState state, int index) {
        if (index < 0 || index > 1 || !state.hasProperty(Streetlight.STYLE)) {
            return null;
        }
        return TERMINALS.computeIfAbsent(state, CpgStreetlightBlock::terminalsFor)[index];
    }

    private static TerminalBoundingBox[] terminalsFor(BlockState state) {
        TerminalBoundingBox[] boxes = new TerminalBoundingBox[2];
        for (int pin = 0; pin < 2; pin++) {
            Vec3 at = Streetlight.orient(state, Streetlight.PINS[pin]).scale(16);
            boxes[pin] = new TerminalBoundingBox(Lang.component(pin == 0 ? "streetlight.node.left" : "streetlight.node.right"),
                    at.x - 0.5, at.y - 0.5, at.z - 0.5, at.x + 0.5, at.y + 0.5, at.z + 0.5);
        }
        return boxes;
    }

    /** Every Power Grid wire, like the poles it hangs on. */
    @Override
    public boolean accepts(ItemStack wireStack) {
        return wireStack.is(ModdedTags.Item.WIRES.tag);
    }

    // --- Create IBE ---------------------------------------------------

    @Override
    public Class<CpgStreetlightBlockEntity> getBlockEntityClass() {
        return CpgStreetlightBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CpgStreetlightBlockEntity> getBlockEntityType() {
        return PowerGridModule.CPG_STREETLIGHT_BE.get();
    }
}
