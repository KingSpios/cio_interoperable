package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.ui.VillagerMenu;
import com.cio.createinteroperable.towntopia.ThirstGaugePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The villager screen reads each gauge as {@code getStatValue(i)} / {@code getStatMaximum(i)} for i = 0..3, backed by
 * a data array of 8. A fifth gauge, index 4, is thirst: its value is the last one sent ({@link ThirstGaugePacket}), its
 * maximum 100. The array is not touched.
 */
@Mixin(targets = "com.alex.test.ui.VillagerMenu", remap = false)
public abstract class TowntopiaVillagerMenuThirstMixin {

    @Inject(method = "getStatValue(I)I", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$thirstValue(int stat, CallbackInfoReturnable<Integer> cir) {
        if (stat == 4) {
            cir.setReturnValue(ThirstGaugePacket.VALUES.getOrDefault(((VillagerMenu) (Object) this).getVillagerId(), 100));
        }
    }

    @Inject(method = "getStatMaximum(I)I", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$thirstMax(int stat, CallbackInfoReturnable<Integer> cir) {
        if (stat == 4) {
            cir.setReturnValue(100);
        }
    }
}
