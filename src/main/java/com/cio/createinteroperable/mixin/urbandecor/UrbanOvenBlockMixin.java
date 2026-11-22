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
 * Puts Urban Decor's oven under power: the furnace ticker the smoker blocks
 * return is wrapped so the block entity ({@link UrbanOven}) can keep a powered
 * oven lit without fuel and stop an unpowered one before it burns any.
 * Name-targeted and non-required; the microwave shares this block class and its
 * block entity, and is left alone ({@code UrbanOvenNodeMixin} says it is no oven).
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.abstracts.AbstractSmokerDecorBlock")
public abstract class UrbanOvenBlockMixin {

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
