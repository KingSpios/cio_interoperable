package com.cio.createinteroperable.mixin.letsdo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mrcrayfish.furniture.refurbished.client.renderer.blockentity.ElectricBlockEntityRenderer;
import com.mrcrayfish.furniture.refurbished.electricity.IElectricityNode;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws Crayfish's wrench-node marker and wires for the street lantern head
 * ({@link FurnitureStreetLanternBlockEntityMixin}); Let's Do Furniture renders
 * that block entity with its own {@code StreetLanternRenderer} (the flower pots),
 * so Crayfish's renderer is never attached. Same approach as
 * {@link GramophoneRendererMixin}. Client, name-targeted, non-required.
 */
@Mixin(targets = "net.satisfy.furniture.client.render.block.StreetLanternRenderer", remap = false)
public abstract class FurnitureStreetLanternRendererMixin {

    @Inject(
            method = "render(Lnet/satisfy/furniture/core/block/entity/StreetLanternBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"), require = 0, remap = false)
    private void cio$drawElectricNode(@Coerce BlockEntity blockEntity, float partialTicks, PoseStack poseStack,
                                      MultiBufferSource bufferSource, int light, int overlay, CallbackInfo ci) {
        if (blockEntity instanceof IElectricityNode node && node.isNodeValid()) {
            ElectricBlockEntityRenderer.drawNodeAndConnections(node);
        }
    }
}
