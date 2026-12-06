package com.cio.createinteroperable.urbandecor.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.client.CrayfishClient;
import com.cio.createinteroperable.streetlight.client.StreetlightRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import com.cio.createinteroperable.urbandecor.UrbanLanternBlockEntity;
import com.cio.createinteroperable.urbandecor.UrbanLanterns;

/**
 * The glow of a lit Urban Decor stainless steel lantern, drawn the way the
 * Streetlight's is ({@link StreetlightRenderer}): additive quads at full
 * brightness, using the Streetlight's glow sheet. Only light rays, and for a hanging
 * lantern a yellowish tint over its underside: rays hang down from a hanging lantern
 * (the Streetlight's "light overflow"), and fan out sideways from a standing one,
 * whose floor would hide rays below it. Also draws the lantern's Crayfish node marker
 * and wires when Refurbished Furniture is installed (a type has one renderer).
 */
public class UrbanLanternRenderer implements BlockEntityRenderer<UrbanLanternBlockEntity> {
    private static final int[] WARM = {255, 228, 170};
    private static final int[] SOUL = {110, 200, 255};

    /** The Streetlight glow sheet's regions, in block-model uv units (16 per sheet): a ray gradient (bright to dark, top to bottom) and a flat sheen. */
    private static final float RAY_U1 = 5.5F / 16.0F, RAY_V1 = 4.0F / 16.0F;
    private static final float SHEEN_U0 = 12.0F / 16.0F, SHEEN_U1 = 14.0F / 16.0F, SHEEN_V0 = 0.0F, SHEEN_V1 = 2.0F / 16.0F;

    /** The cage in pixels: x and z 5..11, 8 tall, standing from y 0 or hanging from y 4. */
    private static final float MIN = 5.0F, MAX = 11.0F, HEIGHT = 8.0F;
    private static final float RAY_LENGTH = 8.0F, FIN_LENGTH = 4.0F;

    public UrbanLanternRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(UrbanLanternBlockEntity lantern, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        BlockState state = lantern.getBlockState();
        if (state.hasProperty(UrbanLanterns.LIT) && state.getValue(UrbanLanterns.LIT)) {
            drawGlow(state, poseStack, buffers);
        }
        if (Mods.REFURBISHED_FURNITURE.present()) {
            CrayfishClient.drawNodeOverlayIfNode(lantern);
        }
    }

    private static void drawGlow(BlockState state, PoseStack poseStack, MultiBufferSource buffers) {
        boolean hanging = state.hasProperty(BlockStateProperties.HANGING) && state.getValue(BlockStateProperties.HANGING);
        boolean soul = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("soul");
        int[] tint = soul ? SOUL : WARM;
        float y0 = hanging ? 4.0F : 0.0F;
        float y1 = y0 + HEIGHT;

        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(CreateInteroperable.rl("block/streetlight_glow"));
        VertexConsumer consumer = buffers.getBuffer(StreetlightRenderer.ADDITIVE);
        Matrix4f matrix = poseStack.last().pose();
        Quads quads = new Quads(consumer, poseStack, matrix, sprite, tint);

        if (hanging) {
            // The yellowish glow of the underside, the one face of the cage seen from below.
            quads.underside(MIN, MAX, y0, 0.9F);
            // The Streetlight's rays, hanging under the cage.
            quads.ray(MIN + 0.1F, MIN, MIN + 0.1F, MAX, y0, y0 - RAY_LENGTH, 1.0F);
            quads.ray(MAX - 0.1F, MIN, MAX - 0.1F, MAX, y0, y0 - RAY_LENGTH, 1.0F);
            quads.ray(MIN, MIN + 0.1F, MAX, MIN + 0.1F, y0, y0 - RAY_LENGTH, 1.0F);
            quads.ray(MIN, MAX - 0.1F, MAX, MAX - 0.1F, y0, y0 - RAY_LENGTH, 1.0F);
        } else {
            // Fins of light fanned out from each side, two per side.
            for (float across : new float[]{MIN + 0.8F, MAX - 0.8F}) {
                quads.fin(across, MIN, across, MIN - FIN_LENGTH, y0, y1);
                quads.fin(across, MAX, across, MAX + FIN_LENGTH, y0, y1);
                quads.fin(MIN, across, MIN - FIN_LENGTH, across, y0, y1);
                quads.fin(MAX, across, MAX + FIN_LENGTH, across, y0, y1);
            }
        }
    }

    /** The rays hang up to 8 px into the block below. */
    @Override
    public AABB getRenderBoundingBox(UrbanLanternBlockEntity lantern) {
        return new AABB(lantern.getBlockPos()).expandTowards(0, -1, 0).inflate(0.5, 0, 0.5);
    }

    /** The glow quads shared with the other CIO light renderers (the Iden fluorescent light's rays). */
    public static final class Quads {
        private final VertexConsumer consumer;
        private final PoseStack poseStack;
        private final Matrix4f matrix;
        private final TextureAtlasSprite sprite;
        private final int[] tint;

        public Quads(VertexConsumer consumer, PoseStack poseStack, Matrix4f matrix, TextureAtlasSprite sprite, int[] tint) {
            this.consumer = consumer;
            this.poseStack = poseStack;
            this.matrix = matrix;
            this.sprite = sprite;
            this.tint = tint;
        }

        /** A vertical ray plane from (x0, z0) to (x1, z1), bright at {@code yTop} fading to {@code yBottom}. */
        public void ray(float x0, float z0, float x1, float z1, float yTop, float yBottom, float strength) {
            float u0 = sprite.getU(0.0F), u1 = sprite.getU(RAY_U1), v0 = sprite.getV(0.0F), v1 = sprite.getV(RAY_V1);
            vertex(x0, yTop, z0, u0, v0, strength);
            vertex(x1, yTop, z1, u1, v0, strength);
            vertex(x1, yBottom, z1, u1, v1, strength);
            vertex(x0, yBottom, z0, u0, v1, strength);
        }

        /** A vertical plane from the cage out to (x1, z1): bright at the cage, fading outwards. */
        public void fin(float x0, float z0, float x1, float z1, float yBottom, float yTop) {
            float u0 = sprite.getU(0.0F), u1 = sprite.getU(RAY_U1), v0 = sprite.getV(0.0F), v1 = sprite.getV(RAY_V1);
            // The sheet's gradient runs along v, so v follows the way out and u runs up the plane.
            vertex(x0, yBottom, z0, u0, v0, 0.8F);
            vertex(x0, yTop, z0, u1, v0, 0.8F);
            vertex(x1, yTop, z1, u1, v1, 0.8F);
            vertex(x1, yBottom, z1, u0, v1, 0.8F);
        }

        /** The tint over the underside of the cage: one flat face, seen from below. */
        public void underside(float lo, float hi, float y, float strength) {
            float u0 = sprite.getU(SHEEN_U0), u1 = sprite.getU(SHEEN_U1), v0 = sprite.getV(SHEEN_V0), v1 = sprite.getV(SHEEN_V1);
            vertex(lo, y - 0.02F, lo, u0, v0, strength);
            vertex(hi, y - 0.02F, lo, u1, v0, strength);
            vertex(hi, y - 0.02F, hi, u1, v1, strength);
            vertex(lo, y - 0.02F, hi, u0, v1, strength);
        }

        /** A flat face of the given extent at height {@code y}, seen from either side. */
        public void flat(float x0, float x1, float z0, float z1, float y, float strength) {
            float u0 = sprite.getU(SHEEN_U0), u1 = sprite.getU(SHEEN_U1), v0 = sprite.getV(SHEEN_V0), v1 = sprite.getV(SHEEN_V1);
            vertex(x0, y, z0, u0, v0, strength);
            vertex(x1, y, z0, u1, v0, strength);
            vertex(x1, y, z1, u1, v1, strength);
            vertex(x0, y, z1, u0, v1, strength);
        }

        private void vertex(float xPx, float yPx, float zPx, float u, float v, float strength) {
            consumer.addVertex(matrix, xPx / 16.0F, yPx / 16.0F, zPx / 16.0F)
                    .setColor((int) (tint[0] * strength), (int) (tint[1] * strength), (int) (tint[2] * strength), 255)
                    .setUv(u, v)
                    .setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(poseStack.last(), 0.0F, 1.0F, 0.0F);
        }
    }
}
