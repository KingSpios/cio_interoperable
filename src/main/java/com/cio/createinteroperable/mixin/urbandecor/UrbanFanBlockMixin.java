package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.urbandecor.UrbanFanBlockEntity;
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
 * Makes Urban Decor's desk fan a powered Create fan: an {@link EntityBlock}
 * carrying a {@link UrbanFanBlockEntity}, whose switch replaces Urban Decor's own
 * click (which flipped {@code on} straight away). Name-targeted and non-required.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.appliances.DeskFanBlock")
public abstract class UrbanFanBlockMixin implements EntityBlock {
    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new UrbanFanBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != CIOBlockEntities.URBAN_FAN.get()) {
            return null;
        }
        return (l, pos, s, be) -> UrbanFanBlockEntity.tick(l, pos, s, (UrbanFanBlockEntity) be);
    }

    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$switch(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit,
                            CallbackInfoReturnable<InteractionResult> cir) {
        if (!(level.getBlockEntity(pos) instanceof UrbanFanBlockEntity fan)) {
            return;
        }
        if (!level.isClientSide) {
            fan.toggle(player);
        }
        cir.setReturnValue(InteractionResult.sidedSuccess(level.isClientSide));
    }
}
