package com.cio.createinteroperable.cee.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

/**
 * Re-draws the clock face of CEE's Synchroscope and Frequency Meter full-bright while they are
 * measuring. Both models carry the face as one flat 11 x 11 px quad at z 9.5 (north-facing model,
 * uv 8,6.5 - 13.5,12 of the block texture); this lays the same pixels over it, a hair in front,
 * lit regardless of the world's light.
 */
public final class CeeMeterGlow {
    private static final float X1 = 2.5f / 16f, X2 = 13.5f / 16f, Y1 = 2.5f / 16f, Y2 = 13.5f / 16f;
    /** A hair in front of the model's own face, clear of z-fighting and still behind the dial. */
    private static final float Z = 9.5f / 16f - 0.0006f;

    private CeeMeterGlow() {
    }

    /** The blockstate's y rotation for a facing: north 0, east 90, south 180, west 270. */
    private static int angleFor(Direction facing) {
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    public static void draw(BlockState state, Direction facing, ResourceLocation texture, PoseStack ms, MultiBufferSource buffer) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(texture);
        float u0 = sprite.getU(8f / 16f), u1 = sprite.getU(13.5f / 16f);
        float v0 = sprite.getV(6.5f / 16f), v1 = sprite.getV(12f / 16f);

        ms.pushPose();
        ms.translate(0.5, 0, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(-angleFor(facing)));
        ms.translate(-0.5, 0, -0.5);
        Matrix4f m = ms.last().pose();
        VertexConsumer c = buffer.getBuffer(RenderType.cutout());
        vertex(c, m, X2, Y1, u0, v1);
        vertex(c, m, X1, Y1, u1, v1);
        vertex(c, m, X1, Y2, u1, v0);
        vertex(c, m, X2, Y2, u0, v0);
        ms.popPose();
    }

    private static void vertex(VertexConsumer c, Matrix4f m, float x, float y, float u, float v) {
        c.addVertex(m, x, y, Z).setColor(1f, 1f, 1f, 1f).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, -1);
    }
}
