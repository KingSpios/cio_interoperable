package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.client.VillagerTheme;
import com.cio.createinteroperable.towntopia.client.VillageLookClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Tells the set lookup which skin is being resolved, so a village's own skin changes apply to it. */
@Mixin(targets = "com.alex.test.client.VillagerTheme$Skin", remap = false)
public abstract class TowntopiaLookSkinMixin {

    @Shadow
    @Final
    private String key;

    @WrapOperation(method = "get", at = @At(value = "INVOKE",
            target = "Lcom/alex/test/client/VillagerTheme;drawnFrom([Lcom/alex/test/client/VillagerTheme;)Lcom/alex/test/client/VillagerTheme;"),
            require = 0)
    private VillagerTheme cio$skinKey(VillagerTheme[] from, Operation<VillagerTheme> original) {
        String previous = VillageLookClient.swapSkinKey(this.key);
        try {
            return original.call((Object) from);
        } finally {
            VillageLookClient.swapSkinKey(previous);
        }
    }
}
