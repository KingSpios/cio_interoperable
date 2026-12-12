package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.letsdo.PipeFluidBuffer;
import com.cio.createinteroperable.urbandecor.UrbanBathtubBlockEntity;
import com.cio.createinteroperable.urbandecor.UrbanFixtures;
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
 * Takes over Urban Decor's bathtub: both halves become {@link EntityBlock}s
 * ({@link UrbanBathtubBlockEntity}) so Create's pipes can fill the assembled tub,
 * buckets and bottles work on it, the plug can be pulled (sneak + empty hand) and
 * sitting in a filled tub washes harmful effects off. Name-targeted and
 * non-required; a no-op without Urban Decor.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.appliances.BathtubBlock")
public abstract class UrbanBathtubBlockMixin implements EntityBlock {

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new UrbanBathtubBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != CIOBlockEntities.URBAN_BATHTUB.get()) {
            return null;
        }
        return level.isClientSide
                ? (l, pos, s, be) -> UrbanBathtubBlockEntity.clientTick(l, pos, s, (UrbanBathtubBlockEntity) be)
                : (l, pos, s, be) -> UrbanBathtubBlockEntity.serverTick(l, pos, s, (UrbanBathtubBlockEntity) be);
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$bailTub(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                             InteractionHand hand, BlockHitResult hit,
                             CallbackInfoReturnable<ItemInteractionResult> cir) {
        if (stack.isEmpty() || !UrbanFixtures.isWaterContainer(stack)
                || !(level.getBlockEntity(pos) instanceof UrbanBathtubBlockEntity tub)) {
            return;
        }
        PipeFluidBuffer tank = tub.tank();
        if (tank == null) {
            return; // not assembled: nothing to pour into
        }
        if (level.isClientSide || UrbanFixtures.useWaterContainer(level, tub.head().getBlockPos(), tank, player, hand) != null) {
            cir.setReturnValue(ItemInteractionResult.SUCCESS);
        }
    }

    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$useTub(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit,
                            CallbackInfoReturnable<InteractionResult> cir) {
        if (!player.getMainHandItem().isEmpty() || !(level.getBlockEntity(pos) instanceof UrbanBathtubBlockEntity tub)) {
            return;
        }
        UrbanBathtubBlockEntity head = tub.head();
        if (head == null) {
            return;
        }
        if (player.isShiftKeyDown()) {
            // Pull the plug.
            if (head.ratio() > 0) {
                if (!level.isClientSide) {
                    head.toggleDraining();
                }
                cir.setReturnValue(InteractionResult.sidedSuccess(level.isClientSide));
            }
            return;
        }
        // Getting in: Urban Decor seats the player; the water does the rest.
        if (!level.isClientSide && CIOConfig.UD_BATH_CLEANSES.get() && head.ratio() >= UrbanBathtubBlockEntity.BATH_LEVEL) {
            head.cleanse(player);
        }
    }
}
