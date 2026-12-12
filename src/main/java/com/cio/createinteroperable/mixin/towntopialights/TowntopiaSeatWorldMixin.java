package com.cio.createinteroperable.mixin.towntopialights;

import com.cio.createinteroperable.compat.TowntopiaSeats;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A Refurbished chair or sofa is no floor for TownTopia's nav graph, like its own chairs. */
@Mixin(targets = "com.alex.test.village.NavGraph", remap = false)
public abstract class TowntopiaSeatWorldMixin {

    @Inject(method = "isSolidSurface(Lnet/minecraft/world/level/Level;III)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$seatIsNoFloor(Level level, int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaSeats.isSeat(level.getBlockState(new BlockPos(x, y, z)))) {
            cir.setReturnValue(false);
        }
    }
}
