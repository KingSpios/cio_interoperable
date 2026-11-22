package com.cio.createinteroperable.mixin.letsdo;

import com.cio.createinteroperable.grid.MeteredAppliance;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Let's Do Furniture's {@code GramophoneRenderer} spins and bobs the disc whenever the block has
 * a record in it ({@code HAS_RECORD}), playing or not &mdash; so an unpowered gramophone
 * ({@link GramophoneNodeMixin}), or one whose song has ended, still looks like it is playing. This
 * holds the disc still unless the BE is really playing: {@code isPlaying}, which
 * {@link GramophoneNodeMixin} syncs to the client (via {@link MeteredAppliance#cio$isConsuming()}).
 *
 * <p>Client, name-targeted, non-required &mdash; a no-op without Let's Do Furniture. Applied with or
 * without Refurbished Furniture (the node marker is {@code GramophoneRendererMixin}, Crayfish-only).
 */
@Mixin(targets = {
        "com.berksire.furniture.client.render.block.GramophoneRenderer",
        "net.satisfy.furniture.client.render.block.GramophoneRenderer" // Let's Do Furniture 1.1.7+ (repackaged)
}, remap = false)
public abstract class GramophoneRendererSpinMixin {

    /** Set per render call (render thread only). */
    @Unique private boolean cio$spinning = true;

    @Inject(
            method = {
                    "render(Lcom/berksire/furniture/core/block/entity/GramophoneBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
                    "render(Lnet/satisfy/furniture/core/block/entity/GramophoneBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V"
            },
            at = @At("HEAD"), require = 0, remap = false)
    private void cio$readPlaying(@Coerce BlockEntity blockEntity, float partialTicks, PoseStack poseStack,
                                 MultiBufferSource bufferSource, int light, int overlay, CallbackInfo ci) {
        this.cio$spinning = !(blockEntity instanceof MeteredAppliance metered) || metered.cio$isConsuming();
    }

    /** The disc's turn about its spindle. */
    @ModifyArg(
            method = {
                    "render(Lcom/berksire/furniture/core/block/entity/GramophoneBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
                    "render(Lnet/satisfy/furniture/core/block/entity/GramophoneBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V"
            },
            at = @At(value = "INVOKE", target = "Lorg/joml/Quaternionf;rotateY(F)Lorg/joml/Quaternionf;"),
            require = 0, remap = false)
    private float cio$holdDiscTurn(float angle) {
        return this.cio$spinning ? angle : 0f;
    }

    /** The disc's wobble (its only {@code Math.sin} call). */
    @Redirect(
            method = {
                    "render(Lcom/berksire/furniture/core/block/entity/GramophoneBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
                    "render(Lnet/satisfy/furniture/core/block/entity/GramophoneBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V"
            },
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;sin(D)D"),
            require = 0, remap = false)
    private double cio$holdDiscWobble(double radians) {
        return this.cio$spinning ? Math.sin(radians) : 0.0;
    }
}
