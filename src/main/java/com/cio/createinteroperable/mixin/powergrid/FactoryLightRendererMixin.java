package com.cio.createinteroperable.mixin.powergrid;

import com.cio.createinteroperable.cpg.spectral.client.SpectralBulbRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Factory Light holding a UV / IR Bulb is drawn in the bulb's colours by {@link SpectralBulbRenderer} instead of PG's warm rays. */
@Mixin(targets = "org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightRenderer")
public abstract class FactoryLightRendererMixin {
    @Inject(method = "renderSafe(Lorg/patryk3211/powergrid/electricity/light/factorylight/FactoryLightBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"), cancellable = true)
    private void createinteroperable$spectralFactoryLight(FactoryLightBlockEntity be, float partialTicks, PoseStack ms,
                                                    MultiBufferSource buffer, int light, int overlay, CallbackInfo ci) {
        if (SpectralBulbRenderer.renderFactoryLight(be, ms, buffer, light)) {
            ci.cancel();
        }
    }
}
