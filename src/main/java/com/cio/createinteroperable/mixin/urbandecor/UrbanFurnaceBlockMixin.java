package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.urbandecor.UrbanOven;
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
 * Puts Urban Decor's microwave and stove under the power gate: the
 * furnace ticker the furnace-decor blocks return is wrapped so the block entity
 * ({@link UrbanOven}) can keep a powered microwave lit without fuel and stop an unpowered one.
 * Name-targeted and non-required.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.abstracts.AbstractFurnaceDecorBlock")
public abstract class UrbanFurnaceBlockMixin {

    @Inject(method = "getTicker", at = @At("RETURN"), cancellable = true, require = 0)
    private <T extends BlockEntity> void cio$powerGate(Level level, BlockState state, BlockEntityType<T> type,
                                                        CallbackInfoReturnable<BlockEntityTicker<T>> cir) {
        BlockEntityTicker<T> furnace = cir.getReturnValue();
        if (furnace == null || level.isClientSide) {
            return;
        }
        cir.setReturnValue((l, pos, s, be) -> {
            if (!(be instanceof UrbanOven oven) || oven.cio$ovenTick(l, pos, s)) {
                furnace.tick(l, pos, s, be);
            }
        });
    }
}
