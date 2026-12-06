package com.cio.createinteroperable.mixin.letsdocooking;

import com.cio.createinteroperable.cooking.RefurbishedCooking;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Farmer's Delight's cooking pot and skillet heat on a powered, switched-on Refurbished Furniture
 * stove. Both ask {@code HeatableBlockEntity.isHeated(Level, BlockPos)} (an interface default:
 * {@code #farmersdelight:heat_sources} below, lit if it can be, or through a heat conductor;
 * javap, Farmer's Delight 1.21.1-1.3.4). Its callers in both block entities: the static
 * {@code cookingTick} / {@code animationTick} (level and pos are their arguments) and the
 * instance {@code isHeated()} / skillet {@code addItemToCook} (level and pos are the block
 * entity's). Each call is widened with "or a lit RF stove directly below".
 */
@Mixin(targets = {
        "vectorwing.farmersdelight.common.block.entity.CookingPotBlockEntity",
        "vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity"
}, remap = false)
public abstract class FarmersDelightVesselStoveHeatMixin {

    @ModifyExpressionValue(
            method = {"cookingTick", "animationTick"},
            at = @At(value = "INVOKE",
                    target = "isHeated(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z"),
            require = 0)
    private static boolean createinteroperable$stoveHeatsTick(boolean heated,
                                                             @Local(argsOnly = true) Level level,
                                                             @Local(argsOnly = true) BlockPos pos) {
        return heated || RefurbishedCooking.isLitStove(level.getBlockState(pos.below()));
    }

    @ModifyExpressionValue(
            method = {"isHeated()Z", "addItemToCook"},
            at = @At(value = "INVOKE",
                    target = "isHeated(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z"),
            require = 0)
    private boolean createinteroperable$stoveHeats(boolean heated) {
        if (heated) {
            return true;
        }
        BlockEntity self = (BlockEntity) (Object) this;
        Level level = self.getLevel();
        return level != null && RefurbishedCooking.isLitStove(level.getBlockState(self.getBlockPos().below()));
    }
}
