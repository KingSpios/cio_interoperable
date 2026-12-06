package com.cio.createinteroperable.urbandecor.client;

import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.client.CrayfishClient;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import com.cio.createinteroperable.urbandecor.UrbanFloorLampBlockEntity;

/** Draws a floor lamp's Crayfish node marker and wires when Refurbished Furniture is installed (a type has one renderer). */
public class UrbanFloorLampRenderer implements BlockEntityRenderer<UrbanFloorLampBlockEntity> {
    public UrbanFloorLampRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(UrbanFloorLampBlockEntity lamp, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        if (Mods.REFURBISHED_FURNITURE.present()) {
            CrayfishClient.drawNodeOverlayIfNode(lamp);
        }
    }
}
