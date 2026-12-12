package com.cio.createinteroperable.mixin.letsdocooking;

import com.cio.createinteroperable.cooking.RefurbishedCooking;
import com.mrcrayfish.furniture.refurbished.blockentity.StoveBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A lit Refurbished Furniture stove fuels a Brewery Brew Oven touching it (above or beside):
 * {@link RefurbishedCooking#stokeBrewOvens}. Hooks the stove's static {@code serverTick}
 * (javap, RF 1.0.22); a no-op without Brewery, since it matches the oven by block id.
 */
@Mixin(StoveBlockEntity.class)
public abstract class RefurbishedStoveBrewOvenMixin {

    @Inject(method = "serverTick", at = @At("TAIL"))
    private static void createinteroperable$stokeBrewOvens(Level level, BlockPos pos, BlockState state, StoveBlockEntity stove, CallbackInfo ci) {
        RefurbishedCooking.stokeBrewOvens(level, pos, state);
    }
}
