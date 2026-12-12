package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.brain.Activity;
import com.cio.createinteroperable.compat.TowntopiaStoves;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The cook's "light the furnace" step flips the stove's own switch instead (vanilla blocks go on as before). */
@Mixin(targets = "com.alex.test.village.villagers.cook.behavior.CookActivity", remap = false)
public abstract class TowntopiaCookStoveMixin {

    @Shadow
    private BlockPos station;

    @Shadow
    private boolean furnaceLit;

    @Inject(method = "lightFurnace(Lcom/alex/test/village/brain/Activity$Context;Z)V", at = @At("HEAD"),
        cancellable = true, require = 0)
    private void cio$lightStove(Activity.Context ctx, boolean lit, CallbackInfo ci) {
        if (this.station != null && TowntopiaStoves.isStoveActive(ctx.level().getBlockState(this.station))) {
            TowntopiaStoves.setSwitch(ctx.level(), this.station, lit);
            this.furnaceLit = lit;
            ci.cancel();
        }
    }
}
