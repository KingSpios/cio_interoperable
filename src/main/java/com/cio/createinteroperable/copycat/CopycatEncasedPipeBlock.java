package com.cio.createinteroperable.copycat;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CIOItems;
import com.cio.createinteroperable.pipe.PipeKind;
import com.simibubi.create.content.fluids.pipes.EncasedPipeBlock;
import com.simibubi.create.content.fluids.pipes.FluidPipeBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.content.schematics.requirement.ItemRequirement.ItemUseType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A Fluid Pipe in a Copycat Pipe Casing: Create's copper-encased pipe, except
 * the casing takes on any block it's given, the way a Create copycat does. Made
 * by using a {@link CopycatPipeCasingItem} on a Fluid Pipe or Glass Fluid Pipe.
 *
 * <p>A real {@link EncasedPipeBlock} with Create's own pipe block entity under
 * it, so the pipe keeps its six connections and flow: Create's pipe code checks
 * {@code instanceof EncasedPipeBlock} for everything that matters (rims drawn by
 * neighbouring pipes, no bracket, straight-pipe detection). What changes is the
 * look and the item handling:</p>
 * <ul>
 *     <li>Use a block on it to dress the casing in that block (consumed, as for a
 *     copycat); use the same block again to turn it (a log's grain).</li>
 *     <li>Wrench: takes the block back off. On a bare casing, takes the casing
 *     off and leaves the pipe, like a wrench on Create's copper-encased pipe.</li>
 *     <li>Sneak-wrench: takes the casing off whatever it wears, returning the
 *     casing and the block.</li>
 * </ul>
 * <p>The model ({@code copycat/client/CopycatEncasedPipeModel}) draws the block's
 * faces with a pipe opening cut into each connected side, and the pipe itself
 * inside when the block can be seen through.</p>
 */
public class CopycatEncasedPipeBlock extends EncasedPipeBlock {
    public CopycatEncasedPipeBlock(Properties properties) {
        super(properties, () -> CopycatPipeBlocks.copycatBase().getBlock());
    }

    /**
     * Registered {@code noOcclusion} (neighbours always draw their faces, no x-ray), which on its own lets light
     * through (light block 1). A copycat stops light like the full block it is, whatever it copies. The pipe inside
     * stays lit: its faces are axis-aligned and the collision shape is whole, so each takes the light beside it.
     */
    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return 15;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        BlockState chosen = CopycatPipeBlocks.acceptedMaterial(level, pos, stack, hit.getDirection());
        if (chosen == null || !(level.getBlockEntity(pos) instanceof CopycatEncasedPipeBlockEntity casing)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (casing.material().is(chosen.getBlock())) {
            if (level.isClientSide) {
                return ItemInteractionResult.SUCCESS;
            }
            if (!casing.cycleMaterial()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, .75f, .95f);
            return ItemInteractionResult.SUCCESS;
        }
        if (casing.hasCustomMaterial()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        casing.setMaterial(chosen, stack);
        level.playSound(null, pos, chosen.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1, .75f);
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        return ItemInteractionResult.SUCCESS;
    }

    /** Takes the block back off; on a bare casing, takes the casing off the pipe. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof CopycatEncasedPipeBlockEntity casing) || !casing.hasCustomMaterial()) {
            return removeCasing(state, context);
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(casing.material()));
        casing.clearMaterial();
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        return removeCasing(state, context);
    }

    /** Back to a plain Fluid Pipe, handing over the casing and whatever block it wore. */
    private InteractionResult removeCasing(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        Player player = context.getPlayer();
        BlockPos pos = context.getClickedPos();
        PipeKind pipe = PipeKind.COPPER;
        if (level.getBlockEntity(pos) instanceof CopycatEncasedPipeBlockEntity casing) {
            pipe = casing.pipe();
        }
        giveBack(player, new ItemStack(CIOItems.COPYCAT_PIPE_CASING.get()));
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
        // Not Create's own un-encasing, which always gives a copper Fluid Pipe.
        pipe.unencase(level, pos, state);
        return InteractionResult.SUCCESS;
    }

    /** The casing (loot table) plus the pipe inside, whichever kind it is. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
        drops.add(new ItemStack(pipeAt(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY)).pipe()));
        return drops;
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return new ItemStack(pipeAt(level.getBlockEntity(pos)).pipe());
    }

    static PipeKind pipeAt(@Nullable BlockEntity be) {
        return be instanceof CopycatEncasedPipeBlockEntity casing ? casing.pipe() : PipeKind.COPPER;
    }

    private static void giveBack(Player player, ItemStack stack) {
        if (player != null && !player.isCreative() && !stack.isEmpty()) {
            player.getInventory().placeItemBackInInventory(stack.copy());
        }
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity be) {
        ItemRequirement required = new ItemRequirement(ItemUseType.CONSUME, new ItemStack(pipeAt(be).pipe()))
                .union(new ItemRequirement(ItemUseType.CONSUME, new ItemStack(CIOItems.COPYCAT_PIPE_CASING.get())));
        if (be instanceof CopycatEncasedPipeBlockEntity casing && !casing.consumedItem().isEmpty()) {
            required = required.union(new ItemRequirement(ItemUseType.CONSUME, casing.consumedItem()));
        }
        return required;
    }

    @Override
    public BlockEntityType<? extends FluidPipeBlockEntity> getBlockEntityType() {
        return CIOBlockEntities.COPYCAT_ENCASED_PIPE.get();
    }

    // --- Feel like the block it copies: sound, mining speed and tool. ---

    private static BlockState materialAt(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CopycatEncasedPipeBlockEntity casing
                ? casing.material() : CopycatPipeBlocks.copycatBase();
    }

    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, Entity entity) {
        return materialAt(level, pos).getSoundType();
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return materialAt(level, pos).getDestroyProgress(player, level, pos);
    }

    @Override
    public boolean canHarvestBlock(BlockState state, BlockGetter level, BlockPos pos, Player player) {
        return materialAt(level, pos).canHarvestBlock(level, pos, player);
    }

    @Override
    public boolean addLandingEffects(BlockState state, ServerLevel level, BlockPos pos, BlockState state2,
                                     LivingEntity entity, int particles) {
        return materialAt(level, pos).addLandingEffects(level, pos, state2, entity, particles);
    }

    @Override
    public boolean addRunningEffects(BlockState state, Level level, BlockPos pos, Entity entity) {
        return materialAt(level, pos).addRunningEffects(level, pos, entity);
    }
}
