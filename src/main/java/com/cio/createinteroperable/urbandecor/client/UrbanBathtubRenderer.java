package com.cio.createinteroperable.urbandecor.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import org.joml.Matrix4f;
import com.cio.createinteroperable.urbandecor.UrbanBathtubBlockEntity;

/**
 * Draws the water of an assembled Urban Decor bathtub: one flat surface rising
 * through the tub, each half drawing its own part of it so the surface runs
 * unbroken across the join. The head half's entity holds the level.
 */
public class UrbanBathtubRenderer implements BlockEntityRenderer<UrbanBathtubBlockEntity> {
    /** Inner floor / rim of the tub model, in pixels: the water spans between them. */
    private static final float FLOOR = 3.0F;
    private static final float RIM = 14.0F;

    public UrbanBathtubRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(UrbanBathtubBlockEntity tub, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        UrbanBathtubBlockEntity head = tub.head();
        Level level = tub.getLevel();
        if (head == null || level == null) {
            return;
        }
        float ratio = head.shownRatio();
        if (ratio <= 0.002F) {
            return;
        }
        float y = (FLOOR + (RIM - FLOOR) * ratio) / 16.0F;
        // In the unrotated (north-facing) model the head half spans z 2..16, the foot z 0..14; both x 2..14.
        float z0 = tub.isHead() ? 2.0F : 0.0F;
        float z1 = tub.isHead() ? 16.0F : 14.0F;
        float[] a = rotate(tub.facing(), 2.0F / 16.0F, z0 / 16.0F);
        float[] b = rotate(tub.facing(), 14.0F / 16.0F, z1 / 16.0F);
        float minX = Math.min(a[0], b[0]);
        float maxX = Math.max(a[0], b[0]);
        float minZ = Math.min(a[1], b[1]);
        float maxZ = Math.max(a[1], b[1]);

        IClientFluidTypeExtensions fluid = IClientFluidTypeExtensions.of(Fluids.WATER);
        ResourceLocation still = fluid.getStillTexture();
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(still);
        int tint = fluid.getTintColor(Fluids.WATER.defaultFluidState(), level, tub.getBlockPos());
        int alpha = Math.max(190, tint >>> 24 & 0xFF);
        int r = tint >> 16 & 0xFF;
        int g = tint >> 8 & 0xFF;
        int bl = tint & 0xFF;

        VertexConsumer consumer = buffers.getBuffer(RenderType.translucent());
        Matrix4f matrix = poseStack.last().pose();
        float u0 = sprite.getU0();
        float u1 = sprite.getU1();
        float v0 = sprite.getV0();
        float v1 = sprite.getV1();
        // Once facing up, once facing down, so the surface shows from beneath it too.
        vertex(consumer, poseStack, matrix, minX, y, minZ, u0, v0, r, g, bl, alpha, light, 1);
        vertex(consumer, poseStack, matrix, minX, y, maxZ, u0, v1, r, g, bl, alpha, light, 1);
        vertex(consumer, poseStack, matrix, maxX, y, maxZ, u1, v1, r, g, bl, alpha, light, 1);
        vertex(consumer, poseStack, matrix, maxX, y, minZ, u1, v0, r, g, bl, alpha, light, 1);
        vertex(consumer, poseStack, matrix, minX, y, minZ, u0, v0, r, g, bl, alpha, light, -1);
        vertex(consumer, poseStack, matrix, maxX, y, minZ, u1, v0, r, g, bl, alpha, light, -1);
        vertex(consumer, poseStack, matrix, maxX, y, maxZ, u1, v1, r, g, bl, alpha, light, -1);
        vertex(consumer, poseStack, matrix, minX, y, maxZ, u0, v1, r, g, bl, alpha, light, -1);
    }

    private static void vertex(VertexConsumer consumer, PoseStack poseStack, Matrix4f matrix, float x, float y, float z,
                               float u, float v, int r, int g, int b, int a, int light, int normalY) {
        consumer.addVertex(matrix, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setLight(light)
                .setNormal(poseStack.last(), 0.0F, normalY, 0.0F);
    }

    /** A point of the north-facing model, turned clockwise to {@code facing} (the blockstate's y rotation). */
    static float[] rotate(Direction facing, float x, float z) {
        int turns = switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        for (int i = 0; i < turns; i++) {
            float nx = 1.0F - z;
            z = x;
            x = nx;
        }
        return new float[]{x, z};
    }
}
