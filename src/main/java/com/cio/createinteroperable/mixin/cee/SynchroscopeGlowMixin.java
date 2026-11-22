package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.cee.client.CeeMeterGlow;
import com.george_vi.electroenergetics.content.synchroscope.SynchroscopeBlock;
import com.george_vi.electroenergetics.content.synchroscope.SynchroscopeBlockEntity;
import com.george_vi.electroenergetics.content.synchroscope.SynchroscopeRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Synchroscope's clock face glows full-bright while it is connected and measuring. */
@Mixin(value = SynchroscopeRenderer.class, remap = false)
public abstract class SynchroscopeGlowMixin {
    private static final ResourceLocation CIO$FACE = ResourceLocation.parse("electroenergetics:block/synchroscope");

    @Inject(method = "renderSafe(Lcom/george_vi/electroenergetics/content/synchroscope/SynchroscopeBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("TAIL"), require = 0)
    private void cio$glow(SynchroscopeBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                          int light, int overlay, CallbackInfo ci) {
        if (be.validConnection) {
            CeeMeterGlow.draw(be.getBlockState(), be.getBlockState().getValue(SynchroscopeBlock.FACING), CIO$FACE, ms, buffer);
        }
    }
}
