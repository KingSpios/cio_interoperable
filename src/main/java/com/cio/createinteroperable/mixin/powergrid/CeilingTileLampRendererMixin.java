package com.cio.createinteroperable.mixin.powergrid;

import com.cio.createinteroperable.cpg.spectral.client.SpectralBulbRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.patryk3211.powergrid.general.ceilingtile.lamp.CeilingTileLampBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Ceiling Tile Lamp holding a UV / IR Bulb skips PG's warm glow plane; its lens glows in the bulb's colour in the block model ({@link SpectralBulbRenderer}). */
@Mixin(targets = "org.patryk3211.powergrid.general.ceilingtile.lamp.CeilingTileLampRenderer")
public abstract class CeilingTileLampRendererMixin {
    @Inject(method = "renderSafe(Lorg/patryk3211/powergrid/general/ceilingtile/lamp/CeilingTileLampBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"), cancellable = true)
    private void createinteroperable$spectralCeilingLamp(CeilingTileLampBlockEntity be, float partialTicks, PoseStack ms,
                                                   MultiBufferSource buffer, int light, int overlay, CallbackInfo ci) {
        if (SpectralBulbRenderer.renderCeilingLamp(be)) {
            ci.cancel();
        }
    }
}
