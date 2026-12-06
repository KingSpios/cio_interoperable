package com.cio.createinteroperable.urbandecor.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import org.joml.Matrix4f;
import com.cio.createinteroperable.urbandecor.UrbanToiletBlockEntity;

/**
 * The water in an Urban Decor toilet bowl. The bowl is only painted on top of the
 * seat (no hollow), so the water is a thin surface over the painted basin that
 * rises less than a pixel from empty to full; under a closed lid it is hidden.
 */
public class UrbanToiletRenderer implements BlockEntityRenderer<UrbanToiletBlockEntity> {
    /** Top of the seat the bowl is painted on, and how far the water rises above it, in pixels. */
    private static final float SEAT_TOP = 7.0F;
    private static final float FILM = 0.05F;
    private static final float RISE = 0.55F;

    public UrbanToiletRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(UrbanToiletBlockEntity toilet, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        Level level = toilet.getLevel();
        float ratio = toilet.shownRatio();
        BlockState state = toilet.getBlockState();
        if (level == null || ratio <= 0.002F || !state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return;
        }
        // The painted basin in the north-facing model: x 5..11, z 3..11 (the commercial "alt" seat sits 2 px forward).
        Property<?> altProperty = state.getBlock().getStateDefinition().getProperty("alt");
        boolean alt = altProperty instanceof BooleanProperty b && state.getValue(b);
        float z0 = alt ? 1.0F : 3.0F;
        float z1 = alt ? 9.0F : 11.0F;
        float[] a = UrbanBathtubRenderer.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING), 5.0F / 16.0F, z0 / 16.0F);
        float[] b = UrbanBathtubRenderer.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING), 11.0F / 16.0F, z1 / 16.0F);
        float minX = Math.min(a[0], b[0]);
        float maxX = Math.max(a[0], b[0]);
        float minZ = Math.min(a[1], b[1]);
        float maxZ = Math.max(a[1], b[1]);
        float y = (SEAT_TOP + FILM + RISE * ratio) / 16.0F;

        IClientFluidTypeExtensions fluid = IClientFluidTypeExtensions.of(Fluids.WATER);
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(fluid.getStillTexture());
        int tint = fluid.getTintColor(Fluids.WATER.defaultFluidState(), level, toilet.getBlockPos());
        int alpha = 200;
        int r = tint >> 16 & 0xFF;
        int g = tint >> 8 & 0xFF;
        int bl = tint & 0xFF;
        // Only the part of the sprite the basin covers, so the water's ripples keep their size.
        float u0 = sprite.getU(minX);
        float u1 = sprite.getU(maxX);
        float v0 = sprite.getV(minZ);
        float v1 = sprite.getV(maxZ);

        VertexConsumer consumer = buffers.getBuffer(RenderType.translucent());
        Matrix4f matrix = poseStack.last().pose();
        vertex(consumer, poseStack, matrix, minX, y, minZ, u0, v0, r, g, bl, alpha, light);
        vertex(consumer, poseStack, matrix, minX, y, maxZ, u0, v1, r, g, bl, alpha, light);
        vertex(consumer, poseStack, matrix, maxX, y, maxZ, u1, v1, r, g, bl, alpha, light);
        vertex(consumer, poseStack, matrix, maxX, y, minZ, u1, v0, r, g, bl, alpha, light);
    }

    static void vertex(VertexConsumer consumer, PoseStack poseStack, Matrix4f matrix, float x, float y, float z,
                               float u, float v, int r, int g, int b, int a, int light) {
        consumer.addVertex(matrix, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setLight(light)
                .setNormal(poseStack.last(), 0.0F, 1.0F, 0.0F);
    }
}
