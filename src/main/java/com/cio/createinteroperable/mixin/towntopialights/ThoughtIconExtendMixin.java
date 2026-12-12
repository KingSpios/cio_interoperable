package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.social.ThoughtIcon;
import com.cio.createinteroperable.towntopia.TowntopiaLightIcons;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Appends CIO's three thought icons to TownTopia's {@code ThoughtIcon} enum at the end of its class init, before
 * anything else can cache the constant list (EnumMaps, switch maps): {@code $VALUES}, the private {@code VALUES}
 * copy (network ids, {@code byNetworkId}) and {@code BY_ID}. Their textures live under CIO's namespace.
 */
@Mixin(value = ThoughtIcon.class, remap = false)
public abstract class ThoughtIconExtendMixin {

    @Shadow
    @Final
    @Mutable
    private static ThoughtIcon[] $VALUES;

    @Shadow
    @Final
    @Mutable
    private static ThoughtIcon[] VALUES;

    @Shadow
    @Final
    private static Map<String, ThoughtIcon> BY_ID;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void cio$addLightIcons(CallbackInfo ci) {
        int base = $VALUES.length;
        ThoughtIcon dark = ThoughtIconInvoker.cio$create("CIO_DARK", base, TowntopiaLightIcons.DARK_ID,
            ThoughtIcon.Valence.NEGATIVE);
        ThoughtIcon lights = ThoughtIconInvoker.cio$create("CIO_LIGHTS", base + 1, TowntopiaLightIcons.LIGHTS_ID,
            ThoughtIcon.Valence.POSITIVE);
        ThoughtIcon thirsty = ThoughtIconInvoker.cio$create("CIO_THIRSTY", base + 2, TowntopiaLightIcons.THIRSTY_ID,
            ThoughtIcon.Valence.NEGATIVE);
        ThoughtIcon[] all = new ThoughtIcon[base + 3];
        System.arraycopy($VALUES, 0, all, 0, base);
        all[base] = dark;
        all[base + 1] = lights;
        all[base + 2] = thirsty;
        $VALUES = all;
        // Same array for both: values() hands out clones of $VALUES. No array .clone() / Arrays.copyOf here: Mixin
        // NPE'd transforming INVOKEVIRTUAL [ThoughtIcon;.clone() (0.1.370) and would hit CHECKCAST [..; the same way.
        VALUES = all;
        BY_ID.put(TowntopiaLightIcons.DARK_ID, dark);
        BY_ID.put(TowntopiaLightIcons.LIGHTS_ID, lights);
        BY_ID.put(TowntopiaLightIcons.THIRSTY_ID, thirsty);
        TowntopiaLightIcons.DARK = dark;
        TowntopiaLightIcons.LIGHTS = lights;
        TowntopiaLightIcons.THIRSTY = thirsty;
    }

    @Inject(method = "texture()Lnet/minecraft/resources/ResourceLocation;", at = @At("HEAD"), cancellable = true)
    private void cio$lightTexture(CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation own = TowntopiaLightIcons.texture(this);
        if (own != null) {
            cir.setReturnValue(own);
        }
    }
}
