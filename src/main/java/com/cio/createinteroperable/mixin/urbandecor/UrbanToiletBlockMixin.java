package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.urbandecor.UrbanFixtures;
import com.cio.createinteroperable.urbandecor.UrbanToiletBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives Urban Decor's toilet a cistern ({@link UrbanToiletBlockEntity}): it becomes
 * an {@link EntityBlock} (Create pipes need a block entity to connect to), takes
 * buckets and bottles, flushes items off the bowl when the cistern has water, and
 * cures poison when the player sits down.
 * Name-targeted and non-required; a no-op without Urban Decor.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.appliances.ToiletBlock")
public abstract class UrbanToiletBlockMixin implements EntityBlock {

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new UrbanToiletBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != CIOBlockEntities.URBAN_TOILET.get()) {
            return null;
        }
        return level.isClientSide
                ? (l, pos, s, be) -> UrbanToiletBlockEntity.clientTick(l, pos, s, (UrbanToiletBlockEntity) be)
                : (l, pos, s, be) -> UrbanToiletBlockEntity.serverTick(l, pos, s, (UrbanToiletBlockEntity) be);
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$cisternItems(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                  InteractionHand hand, BlockHitResult hit,
                                  CallbackInfoReturnable<ItemInteractionResult> cir) {
        if (stack.isEmpty() || !(level.getBlockEntity(pos) instanceof UrbanToiletBlockEntity toilet)) {
            return;
        }
        if (level.isClientSide) {
            if (UrbanFixtures.isWaterContainer(stack)) {
                cir.setReturnValue(ItemInteractionResult.SUCCESS);
            }
        } else if (UrbanFixtures.useWaterContainer(level, pos, toilet.tank(), player, hand, true) != null) {
            cir.setReturnValue(ItemInteractionResult.SUCCESS);
        }
    }

    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$flush(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit,
                           CallbackInfoReturnable<InteractionResult> cir) {
        if (player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()
                || !(level.getBlockEntity(pos) instanceof UrbanToiletBlockEntity toilet)) {
            return;
        }
        double hitY = hit.getLocation().y - pos.getY();
        if (level.isClientSide) {
            if (toilet.hasItemsToFlush(hitY)) {
                cir.setReturnValue(InteractionResult.SUCCESS);
            }
            return;
        }
        InteractionResult result = toilet.useEmptyHand(player, hitY);
        if (result != null) {
            cir.setReturnValue(result);
        } else {
            UrbanToiletBlockEntity.cure(player); // sitting down; Urban Decor seats the player
        }
    }
}
