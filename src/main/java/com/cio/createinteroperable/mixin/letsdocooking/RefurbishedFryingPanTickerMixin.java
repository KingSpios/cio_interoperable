package com.cio.createinteroperable.mixin.letsdocooking;

import com.cio.createinteroperable.cooking.RefurbishedCooking;
import com.mrcrayfish.furniture.refurbished.block.FryingPanBlock;
import com.mrcrayfish.furniture.refurbished.blockentity.FryingPanBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Refurbished Furniture's frying pan has only a client ticker (javap, RF 1.0.22: {@code getTicker}
 * returns null on the server; the RF stove drives the pan). This gives it a server ticker so a
 * Let's Do heat source can cook in it: {@link RefurbishedCooking#tickPan}, a no-op unless Let's Do
 * heat is under the pan.
 */
@Mixin(FryingPanBlock.class)
public abstract class RefurbishedFryingPanTickerMixin {

    @Inject(method = "getTicker", at = @At("RETURN"), cancellable = true)
    private <T extends BlockEntity> void createinteroperable$letsDoHeatTicker(Level level, BlockState state, BlockEntityType<T> type,
                                                                             CallbackInfoReturnable<BlockEntityTicker<T>> cir) {
        if (level.isClientSide() || cir.getReturnValue() != null) {
            return;
        }
        cir.setReturnValue((tickLevel, pos, tickState, blockEntity) -> {
            if (blockEntity instanceof FryingPanBlockEntity pan) {
                RefurbishedCooking.tickPan(tickLevel, pos, pan);
            }
        });
    }
}
