package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.client.VillagerTheme;
import com.cio.createinteroperable.towntopia.client.VillageLookClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** The farmer's dirt-stage pictures follow the village look like the plain skins do (key {@code farmer_<skin>}). */
@Mixin(targets = "com.alex.test.client.FarmerDirtTextures", remap = false)
public abstract class TowntopiaLookDirtMixin {

    @Shadow
    @Final
    private static String[] SKIN_NAMES;

    @WrapOperation(method = "texture", at = @At(value = "INVOKE",
            target = "Lcom/alex/test/client/VillagerTheme;drawnFrom([Lcom/alex/test/client/VillagerTheme;)Lcom/alex/test/client/VillagerTheme;"),
            require = 0)
    private static VillagerTheme cio$dirtKey(VillagerTheme[] from, Operation<VillagerTheme> original,
                                             @Local(argsOnly = true, ordinal = 0) int skin) {
        int index = Math.max(0, Math.min(SKIN_NAMES.length - 1, skin));
        String previous = VillageLookClient.swapSkinKey("farmer_" + SKIN_NAMES[index]);
        try {
            return original.call((Object) from);
        } finally {
            VillageLookClient.swapSkinKey(previous);
        }
    }
}
