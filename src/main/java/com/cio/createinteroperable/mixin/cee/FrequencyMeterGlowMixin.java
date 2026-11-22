package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.cee.client.CeeMeterGlow;
import com.cio.createinteroperable.cee.display.CeeFrequencyReading;
import com.george_vi.electroenergetics.content.frequency_meter.FrequencyMeterBlock;
import com.george_vi.electroenergetics.content.frequency_meter.FrequencyMeterBlockEntity;
import com.george_vi.electroenergetics.content.frequency_meter.FrequencyMeterRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Frequency Meter's clock face glows full-bright while it reads a frequency. */
@Mixin(value = FrequencyMeterRenderer.class, remap = false)
public abstract class FrequencyMeterGlowMixin {
    private static final ResourceLocation CIO$FACE = ResourceLocation.parse("electroenergetics:block/frequency_meter");

    @Inject(method = "renderSafe(Lcom/george_vi/electroenergetics/content/frequency_meter/FrequencyMeterBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("TAIL"), require = 0)
    private void cio$glow(FrequencyMeterBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                          int light, int overlay, CallbackInfo ci) {
        float hz = ((CeeFrequencyReading) be).cio$frequency();
        if (hz > 0f && !Float.isNaN(hz)) {
            CeeMeterGlow.draw(be.getBlockState(), be.getBlockState().getValue(FrequencyMeterBlock.FACING), CIO$FACE, ms, buffer);
        }
    }
}
