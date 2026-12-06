package com.cio.createinteroperable.urbandecor.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import org.joml.Matrix4f;
import com.cio.createinteroperable.urbandecor.UrbanCold;
import com.cio.createinteroperable.urbandecor.UrbanFixtures;

/**
 * The light inside Urban Decor's fridge and freezer: while the door is open and a Power Kit
 * powers it, the inside is drawn again over itself, full bright and a little cool, from the
 * block's own texture (wrap colour and dark twin included), so it reads as lit.
 *
 * <p>Urban Decor models no cavity (1.2.1 models, read): the fridge's inside is the body's front
 * face (north face at z 4, x 1&ndash;15, y 0&ndash;16, uv [4.25, 8, 7.75, 12]) seen past the
 * swung door; the freezer's is the top of its pulled-out drawer (y 14, x 2&ndash;14,
 * z &minus;6&ndash;4, uv [8.5, 8.25, 11.5, 10.75]). Both quads are drawn double-sided a hair in
 * front of those faces. Also called from the Crayfish node renderer, which owns the type there.</p>
 */
public class UrbanColdRenderer implements BlockEntityRenderer<BlockEntity> {
    private static final float LIFT = 0.02f;

    public UrbanColdRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(BlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        draw(be, pose, buffers);
    }

    public static void draw(BlockEntity be, PoseStack pose, MultiBufferSource buffers) {
        if (!(be instanceof UrbanCold cold) || !cold.cio$isCold() || !cold.cio$coldPowered()) {
            return;
        }
        BlockState state = be.getBlockState();
        if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) || !state.hasProperty(BlockStateProperties.OPEN)
                || !state.getValue(BlockStateProperties.OPEN)) {
            return;
        }
        boolean freezer = UrbanFixtures.kindOf(state) == UrbanFixtures.Kind.FREEZER;
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(texture(state));

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-switch (state.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        }));
        pose.translate(-0.5, 0, -0.5);
        VertexConsumer consumer = buffers.getBuffer(RenderType.translucent());
        Matrix4f m = pose.last().pose();
        if (freezer) {
            // The drawer's top, seen from above: corners (x, z) with the up face's default uv.
            float y = (14 + LIFT) / 16f;
            float[][] corners = {{2, -6, 8.5f, 8.25f}, {2, 4, 8.5f, 10.75f}, {14, 4, 11.5f, 10.75f}, {14, -6, 11.5f, 8.25f}};
            quad(consumer, m, sprite, corners, y, true, 0.82f, 0.94f, 1.0f);
        } else {
            // The body's front: north face, u runs from x 15 to x 1, v from y 16 to y 0.
            float z = (4 - LIFT) / 16f;
            float[][] corners = {{15, 16, 4.25f, 8}, {1, 16, 7.75f, 8}, {1, 0, 7.75f, 12}, {15, 0, 4.25f, 12}};
            quad(consumer, m, sprite, corners, z, false, 0.94f, 0.98f, 1.0f);
        }
        pose.popPose();
    }

    /** {@code urban_decor:block/[<wrap>_wrapped_]<block>}: the texture Urban Decor's model for this state uses. */
    private static ResourceLocation texture(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String wrap = "none";
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals("wrap_type")) {
                wrap = state.getValue(property).toString().toLowerCase(java.util.Locale.ROOT);
            }
        }
        String path = "none".equals(wrap) ? id.getPath() : wrap + "_wrapped_" + id.getPath();
        return ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "block/" + path);
    }

    /**
     * A full-bright quad through four corners {a, b, u, v} (model pixels, texture units of 16),
     * horizontal at height {@code fixed} when {@code up}, else vertical at depth {@code fixed};
     * drawn both ways round so culling never hides it.
     */
    private static void quad(VertexConsumer consumer, Matrix4f m, TextureAtlasSprite sprite, float[][] corners, float fixed,
                             boolean up, float r, float g, float b) {
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 4; i++) {
                float[] c = corners[pass == 0 ? i : 3 - i];
                float x = c[0] / 16f;
                float y = up ? fixed : c[1] / 16f;
                float z = up ? c[1] / 16f : fixed;
                consumer.addVertex(m, x, y, z).setColor(r, g, b, 1f)
                        .setUv(sprite.getU(c[2] / 16f), sprite.getV(c[3] / 16f))
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(0, up ? 1 : 0, up ? 0 : -1);
            }
        }
    }

    @Override
    public boolean shouldRenderOffScreen(BlockEntity be) {
        // The freezer's drawer reaches out of the block.
        return true;
    }
}
