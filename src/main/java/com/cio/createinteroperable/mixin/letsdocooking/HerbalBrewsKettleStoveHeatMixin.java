package com.cio.createinteroperable.mixin.letsdocooking;

import com.cio.createinteroperable.cooking.RefurbishedCooking;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Herbal Brews' tea kettle heats on a powered, switched-on Refurbished Furniture stove.
 * Its {@code isBeingBurned()} looks the block below up in the {@code herbalbrews:allows_cooking}
 * holder set rather than calling {@code BlockState.is(TagKey)} (javap, Herbal Brews 1.1.3),
 * so the return value is widened here instead.
 */
@Mixin(targets = "net.satisfy.herbalbrews.core.blocks.entity.TeaKettleBlockEntity", remap = false)
public abstract class HerbalBrewsKettleStoveHeatMixin {

    @ModifyReturnValue(method = "isBeingBurned", at = @At("RETURN"), require = 0)
    private boolean createinteroperable$refurbishedStoveHeats(boolean burned) {
        if (burned) {
            return true;
        }
        BlockEntity self = (BlockEntity) (Object) this;
        Level level = self.getLevel();
        return level != null && RefurbishedCooking.isLitStove(level.getBlockState(self.getBlockPos().below()));
    }
}
