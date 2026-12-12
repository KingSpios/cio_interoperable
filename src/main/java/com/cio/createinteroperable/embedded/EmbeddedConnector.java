package com.cio.createinteroperable.embedded;

import com.cio.createinteroperable.copycat.CopycatPipeBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the CEE and CPG Embedded Connectors and Large Embedded Panels share: a hollow block with
 * pins inside, set into a wall like a junction box. Its walls copy a block
 * (polished andesite until another is used on it, see {@link EmbeddedCasing});
 * an empty hand swings its lid open or shut.
 *
 * <p>Geometry ({@link EmbeddedLayout}) comes from the artist's models, drawn with the
 * opening facing south; {@link #FACING} is the way the opening faces, and
 * the blockstates turn the model with the rotations in {@link #rotate}. The
 * open lid swings out past the block's face: decoration only, kept out of the shape.</p>
 */
public final class EmbeddedConnector {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;

    private EmbeddedConnector() {
    }

    /** Opening toward the player. */
    public static BlockState placed(BlockState state, BlockPlaceContext context) {
        return state.setValue(FACING, context.getNearestLookingDirection().getOpposite()).setValue(OPEN, false);
    }

    /**
     * {@code px} (model pixels) turned the way the blockstate turns the model for
     * {@code facing}: x first, then y, as vanilla's {@code BlockModelRotation} does
     * (south: none; west y90; north y180; east y270; up x90; down x270).
     */
    public static Vec3 rotate(Vec3 px, Direction facing) {
        double x = px.x - 8, y = px.y - 8, z = px.z - 8, t;
        switch (facing) {
            case UP -> { t = y; y = z; z = -t; }
            case DOWN -> { t = y; y = -z; z = t; }
            default -> { }
        }
        switch (facing) {
            case WEST -> { t = x; x = -z; z = t; }
            case NORTH -> { x = -x; z = -z; }
            case EAST -> { t = x; x = z; z = -t; }
            default -> { }
        }
        return new Vec3(x + 8, y + 8, z + 8);
    }

    static double[] rotate(double[] box, Direction facing) {
        Vec3 a = rotate(new Vec3(box[0], box[1], box[2]), facing);
        Vec3 b = rotate(new Vec3(box[3], box[4], box[5]), facing);
        return new double[] {Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z),
                Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z)};
    }

    // --- Interaction, shared by both grids' blocks ---

    /**
     * A block the walls can copy dresses them in it (the previous one comes
     * back; the same block again turns it, like a log's grain). Anything else,
     * an empty hand included, falls through to {@link #toggleLid}.
     */
    public static ItemInteractionResult useItemOn(ItemStack stack, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockState chosen = stack.isEmpty() ? null : CopycatPipeBlocks.acceptedMaterial(level, pos, stack, hit.getDirection());
        if (chosen == null || !(level.getBlockEntity(pos) instanceof EmbeddedCasing.Holder holder)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        EmbeddedCasing casing = holder.casing();
        if (casing.material().is(chosen.getBlock())) {
            if (level.isClientSide) {
                return ItemInteractionResult.SUCCESS;
            }
            if (!casing.cycle()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            holder.casingChanged();
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, .75f, .95f);
            return ItemInteractionResult.SUCCESS;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        casing.set(chosen, stack);
        holder.casingChanged();
        level.playSound(null, pos, chosen.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1, .75f);
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        return ItemInteractionResult.SUCCESS;
    }

    /** An empty hand opens or shuts the lid (a held wire, wrench or the like goes on to its own use). */
    public static InteractionResult toggleLid(BlockState state, Level level, BlockPos pos, Player player) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            boolean open = !state.getValue(OPEN);
            level.setBlock(pos, state.setValue(OPEN, open), Block.UPDATE_ALL);
            level.playSound(null, pos, open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                    SoundSource.BLOCKS, 1, 1.1f);
            level.gameEvent(player, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A wrench takes the copied block back off; null when the walls are still polished andesite. */
    public static InteractionResult removeMaterial(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof EmbeddedCasing.Holder holder) || !holder.casing().hasCustomMaterial()) {
            return null;
        }
        if (!level.isClientSide) {
            EmbeddedCasing casing = holder.casing();
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(casing.material()));
            casing.clear();
            holder.casingChanged();
        }
        return InteractionResult.SUCCESS;
    }

    public static BlockState materialAt(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof EmbeddedCasing.Holder holder
                ? holder.casing().material() : EmbeddedCasing.defaultMaterial();
    }

}
