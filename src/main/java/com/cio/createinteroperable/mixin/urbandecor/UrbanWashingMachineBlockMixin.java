package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.urbandecor.UrbanFixtures;
import com.cio.createinteroperable.urbandecor.UrbanWashingMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
 * Swaps the block entity of Urban Decor's washing machine (and its dark twin) for
 * CIO's {@link UrbanWashingMachineBlockEntity}: wearables only, piped water, Power
 * Kit power, a dial GUI. Urban Decor's own chest-style menu is replaced; its
 * sneak-click (opening the door) is untouched. Name-targeted and non-required; a
 * no-op without Urban Decor.
 *
 * <p>A machine placed before this existed keeps Urban Decor's old block entity (and
 * its chest menu) until it is broken and placed again.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.appliances.WashingMachineBlock")
public abstract class UrbanWashingMachineBlockMixin implements EntityBlock {
    @Inject(method = "newBlockEntity", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$washer(BlockPos pos, BlockState state, CallbackInfoReturnable<BlockEntity> cir) {
        cir.setReturnValue(new UrbanWashingMachineBlockEntity(pos, state));
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != CIOBlockEntities.URBAN_WASHER.get()) {
            return null;
        }
        return level.isClientSide
                ? (l, pos, s, be) -> UrbanWashingMachineBlockEntity.clientTick(l, pos, s, (UrbanWashingMachineBlockEntity) be)
                : (l, pos, s, be) -> UrbanWashingMachineBlockEntity.serverTick(l, pos, s, (UrbanWashingMachineBlockEntity) be);
    }

    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$openDrum(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit,
                              CallbackInfoReturnable<InteractionResult> cir) {
        if (player.isShiftKeyDown() || player.getMainHandItem().is(UrbanFixtures.TOOLBOXES)
                || !(level.getBlockEntity(pos) instanceof UrbanWashingMachineBlockEntity washer)) {
            return;
        }
        if (!level.isClientSide) {
            player.openMenu(washer);
        }
        cir.setReturnValue(InteractionResult.sidedSuccess(level.isClientSide));
    }
}
