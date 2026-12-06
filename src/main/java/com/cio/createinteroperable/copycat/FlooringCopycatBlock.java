package com.cio.createinteroperable.copycat;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CIOItems;
import com.cio.createinteroperable.copycat.FlooringCopycatBlockEntity.Half;
import com.simibubi.create.api.schematic.requirement.SpecialBlockItemRequirement;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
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
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Flooring Copycat: a full-block copycat whose two halves (y 0..8 px and
 * 8..16 px, the artist's {@code flooring_cat.json}) each copy their own block,
 * so a floor can show one block on top and another as the ceiling below.
 *
 * <ul>
 *     <li>Use a block on a half to dress that half in it (consumed, as for a
 *     Create copycat); the top face and the upper half of a side pick the top,
 *     the bottom face and the lower half pick the bottom. The same block again
 *     turns it (a log's grain).</li>
 *     <li>Wrench: takes the clicked half's block back off.</li>
 *     <li>Sneak-wrench: picks the whole thing up, with both blocks.</li>
 * </ul>
 * <p>Drawn by {@code copycat/client/FlooringCopycatModel}.</p>
 */
public class FlooringCopycatBlock extends Block implements EntityBlock, IWrenchable, SpecialBlockItemRequirement {
    public FlooringCopycatBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FlooringCopycatBlockEntity(CIOBlockEntities.FLOORING_COPYCAT.get(), pos, state);
    }

    /**
     * The block is registered {@code noOcclusion}, so blocks beside it always draw
     * their faces: nothing behind it can show through a half that is see-through
     * or doesn't fill its cube. Light is still stopped completely, like a solid floor.
     */
    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return 15;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    /** The half a click at {@code location} lands on. */
    public static Half halfAt(BlockPos pos, Vec3 location) {
        return Half.at(location.y - pos.getY());
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        BlockState chosen = CopycatPipeBlocks.acceptedMaterial(level, pos, stack, hit.getDirection());
        if (chosen == null || !(level.getBlockEntity(pos) instanceof FlooringCopycatBlockEntity floor)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        Half half = halfAt(pos, hit.getLocation());
        if (floor.material(half).is(chosen.getBlock())) {
            if (level.isClientSide) {
                return ItemInteractionResult.SUCCESS;
            }
            if (!floor.cycleMaterial(half)) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, .75f, .95f);
            return ItemInteractionResult.SUCCESS;
        }
        if (floor.hasCustomMaterial(half)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        floor.setMaterial(half, chosen, stack);
        level.playSound(null, pos, chosen.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1, .75f);
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        return ItemInteractionResult.SUCCESS;
    }

    /** Takes the clicked half's block back off and returns it. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Half half = halfAt(pos, context.getClickLocation());
        if (!(level.getBlockEntity(pos) instanceof FlooringCopycatBlockEntity floor) || !floor.hasCustomMaterial(half)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(floor.material(half)));
        ItemStack item = floor.clearMaterial(half);
        Player player = context.getPlayer();
        if (player != null && !player.isCreative() && !item.isEmpty()) {
            player.getInventory().placeItemBackInInventory(item);
        }
        return InteractionResult.SUCCESS;
    }

    /** The block itself (loot table) plus both halves' blocks. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof FlooringCopycatBlockEntity floor) {
            for (Half half : Half.values()) {
                if (!floor.consumedItem(half).isEmpty()) {
                    drops.add(floor.consumedItem(half).copy());
                }
            }
        }
        return drops;
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state, @Nullable BlockEntity be) {
        ItemRequirement required = new ItemRequirement(ItemUseType.CONSUME, new ItemStack(CIOItems.FLOORING_COPYCAT.get()));
        if (be instanceof FlooringCopycatBlockEntity floor) {
            for (Half half : Half.values()) {
                if (!floor.consumedItem(half).isEmpty()) {
                    required = required.union(new ItemRequirement(ItemUseType.CONSUME, floor.consumedItem(half)));
                }
            }
        }
        return required;
    }

    // --- Feel like the blocks it copies: the top for footsteps, the harder half for mining. ---

    private static BlockState materialAt(BlockGetter level, BlockPos pos, Half half) {
        return level.getBlockEntity(pos) instanceof FlooringCopycatBlockEntity floor
                ? floor.material(half) : CopycatPipeBlocks.copycatBase();
    }

    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        return materialAt(level, pos, Half.TOP).getSoundType();
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return Math.min(materialAt(level, pos, Half.TOP).getDestroyProgress(player, level, pos),
                materialAt(level, pos, Half.BOTTOM).getDestroyProgress(player, level, pos));
    }

    @Override
    public boolean canHarvestBlock(BlockState state, BlockGetter level, BlockPos pos, Player player) {
        return materialAt(level, pos, Half.TOP).canHarvestBlock(level, pos, player)
                && materialAt(level, pos, Half.BOTTOM).canHarvestBlock(level, pos, player);
    }

    @Override
    public boolean addLandingEffects(BlockState state, ServerLevel level, BlockPos pos, BlockState state2,
                                     LivingEntity entity, int particles) {
        return materialAt(level, pos, Half.TOP).addLandingEffects(level, pos, state2, entity, particles);
    }

    @Override
    public boolean addRunningEffects(BlockState state, Level level, BlockPos pos, Entity entity) {
        return materialAt(level, pos, Half.TOP).addRunningEffects(level, pos, entity);
    }
}
