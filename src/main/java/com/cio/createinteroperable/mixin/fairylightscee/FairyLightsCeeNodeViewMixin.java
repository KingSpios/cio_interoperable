package com.cio.createinteroperable.mixin.fairylightscee;

import com.cio.createinteroperable.fairylights.cee.client.FairyLightsCeeNodeFilter;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.Map;

/**
 * Fairy Lights string ends are Electro Energetics detached nodes. Electro Energetics would draw
 * each as its 4 px wire tie; it skips them here, and CIO draws them at 1 px, side by side, only
 * while a wire spool is in hand ({@link FairyLightsCeeNodeFilter#render}).
 */
@Mixin(targets = "com.george_vi.electroenergetics.client.DetachedNodeRenderer", remap = false)
abstract class FairyLightsCeeNodeViewMixin {
    @Redirect(method = "render", remap = false,
            at = @At(value = "INVOKE", target = "Ljava/util/Map;values()Ljava/util/Collection;", remap = false))
    private static Collection<?> cio$skipStringEnds(Map<?, ?> map) {
        return FairyLightsCeeNodeFilter.forRender(map);
    }

    @Inject(method = "render", remap = false, at = @At("TAIL"))
    private static void cio$drawStringEnds(ClientLevel level, PoseStack pose, MultiBufferSource buffer, Camera camera, CallbackInfo ci) {
        FairyLightsCeeNodeFilter.render(level, pose, buffer, camera);
    }
}
