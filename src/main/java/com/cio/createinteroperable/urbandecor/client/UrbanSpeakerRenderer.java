package com.cio.createinteroperable.urbandecor.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.letsdo.BeachpartyRadio;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import com.cio.createinteroperable.urbandecor.UrbanSpeaker;

/**
 * The pin on the back of Urban Decor's speaker ({@link UrbanSpeaker}): a 1 x 1 px copper face
 * drawn a hair off the back of the block (the speaker is a full block, so a rod would leave
 * it), with the ComputerCraft CEE Addon, which gives it a use. The copper is the Beachparty
 * radio pin's texel, so both pins look alike.
 */
public class UrbanSpeakerRenderer implements BlockEntityRenderer<BlockEntity> {

    private static final ResourceLocation TEXTURE = CreateInteroperable.rl("textures/block/beachparty_radio_parts.png");
    /** The pin's copper tip: texel (8,0) of the parts sheet. */
    private static final float U0 = 8f / 16, U1 = 9f / 16, V1 = 1f / 16;
    /** Off the back face (block units), so the two never fight. */
    private static final float OFFSET = 0.002f;

    public UrbanSpeakerRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** Whether there is anything to draw on this install. */
    public static boolean wanted() {
        return Mods.CC_CEE_ADDON.present() && Mods.CC_TWEAKED.present() && Mods.ELECTRO_ENERGETICS.present();
    }

    @Override
    public void render(BlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        draw(be, pose, buffers, light);
    }

    /** Draws the pin; also called from Refurbished Furniture's node renderer when that one is registered. */
    public static void draw(BlockEntity be, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!wanted()) {
            return;
        }
        BlockState state = be.getBlockState();
        if (be.getLevel() != null && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            // Lit as the air behind it: inside a full block the light is dark.
            Direction back = state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
            light = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(back));
        }
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-BeachpartyRadio.angle(state)));
        pose.translate(-0.5, 0, -0.5);
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose p = pose.last();
        float x0 = UrbanSpeaker.PIN_X0 / 16, x1 = UrbanSpeaker.PIN_X1 / 16;
        float y0 = UrbanSpeaker.PIN_Y0 / 16, y1 = UrbanSpeaker.PIN_Y1 / 16;
        float z = UrbanSpeaker.BACK_Z / 16 + OFFSET;
        vertex(out, p, x0, y1, z, U0, 0, light);
        vertex(out, p, x1, y1, z, U1, 0, light);
        vertex(out, p, x1, y0, z, U1, V1, light);
        vertex(out, p, x0, y0, z, U0, V1, light);
        pose.popPose();
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, int light) {
        out.addVertex(pose, x, y, z).setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, 0, 0, 1);
    }
}
