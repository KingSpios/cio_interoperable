package com.cio.createinteroperable.letsdo.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.telephone.client.VisorText;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import com.cio.createinteroperable.letsdo.BeachpartyRadio;

/**
 * What CIO draws on Let's Do Beachparty's Radio ({@link BeachpartyRadio}), which has no
 * renderer of its own: the antenna and speaker pins on its back (with the ComputerCraft CEE
 * Addon, which gives them a use), and while the radio is on ({@code on}) its visor lit yellow,
 * full bright, a hair in front of the model's grey visor so the two never fight, with the
 * frequency on it (the station's label is on the tuning screen, never in its place),
 * scrolling when it is too long to fit.
 */
public class BeachpartyRadioRenderer implements BlockEntityRenderer<BlockEntity> {

    private static final ResourceLocation TEXTURE = CreateInteroperable.rl("textures/block/beachparty_radio_parts.png");
    /** The lit visor is texels (0,0)-(8,2) of the parts sheet, the pin's copper (8,0)-(10,2). */
    private static final float TEXEL = 1f / 16;
    private static final float VISOR_U1 = 8 * TEXEL, VISOR_V1 = 2 * TEXEL, PIN_U0 = 8 * TEXEL;
    /** In front of the model's visor (block units): the glow, then the text a little further out. */
    private static final float GLOW_OFFSET = 0.0015f, TEXT_OFFSET = 0.003f;
    /** Text box on the visor, in model pixels (a little inside its edges). */
    private static final float TEXT_WIDTH_PX = 7.4f, TEXT_HEIGHT_PX = 1.7f;
    /** Dark ink on the lit visor, like an LCD. */
    private static final int INK = 0xFF4A2C00;
    /** The scrolling text moves one character this often (ticks), with this gap between loops. */
    private static final int SCROLL_TICKS = 5;
    private static final String SCROLL_GAP = "   ";

    public BeachpartyRadioRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(BlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        draw(be, pose, buffers, light);
    }

    /** Draws the pin and the visor; also called from Refurbished Furniture's node renderer when that one is registered. */
    public static void draw(BlockEntity be, PoseStack pose, MultiBufferSource buffers, int light) {
        BlockState state = be.getBlockState();
        boolean pin = Mods.CC_CEE_ADDON.present() && Mods.CC_TWEAKED.present() && Mods.ELECTRO_ENERGETICS.present();
        boolean on = isOn(state);
        if (!pin && !on) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-BeachpartyRadio.angle(state)));
        pose.translate(-0.5, 0, -0.5);
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        if (pin) {
            for (int node : BeachpartyRadio.NODES) {
                pinBox(pose, out, light, BeachpartyRadio.pinShift(node) / 16);
            }
        }
        if (on) {
            glow(pose, out);
            String text = be instanceof BeachpartyRadio.Display display ? display.cio$radioDisplay() : "";
            if (!text.isEmpty()) {
                long time = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
                VisorText.draw(pose, buffers, window(text, time), 8f / 16,
                        (BeachpartyRadio.VISOR_Y0 + BeachpartyRadio.VISOR_Y1) / 32, BeachpartyRadio.FRONT_Z / 16 - TEXT_OFFSET,
                        TEXT_WIDTH_PX, TEXT_HEIGHT_PX, 0.05f, INK, LightTexture.FULL_BRIGHT);
            }
        }
        pose.popPose();
    }

    private static boolean isOn(BlockState state) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty("on");
        return property instanceof BooleanProperty on && state.getValue(on);
    }

    /** {@code text} as it fits the visor at full height; a longer one scrolls through, a character at a time. */
    private static String window(String text, long time) {
        Font font = Minecraft.getInstance().font;
        int fits = (int) (TEXT_WIDTH_PX / TEXT_HEIGHT_PX * font.lineHeight);
        if (font.width(text) <= fits) {
            return text;
        }
        String loop = text + SCROLL_GAP;
        int start = (int) ((time / SCROLL_TICKS) % loop.length());
        return font.plainSubstrByWidth(loop.substring(start) + loop, fits);
    }

    /** The visor lit: the grey pattern turned yellow, facing north (-Z), full bright. */
    private static void glow(PoseStack pose, VertexConsumer out) {
        PoseStack.Pose last = pose.last();
        float x0 = BeachpartyRadio.VISOR_X0 / 16, x1 = BeachpartyRadio.VISOR_X1 / 16;
        float y0 = BeachpartyRadio.VISOR_Y0 / 16, y1 = BeachpartyRadio.VISOR_Y1 / 16;
        float z = BeachpartyRadio.FRONT_Z / 16 - GLOW_OFFSET;
        int full = LightTexture.FULL_BRIGHT;
        // Seen from the front, the sheet's left edge is the model's east side (x 12).
        vertex(out, last, x1, y1, z, 0, 0, full, 0, 0, -1);
        vertex(out, last, x0, y1, z, VISOR_U1, 0, full, 0, 0, -1);
        vertex(out, last, x0, y0, z, VISOR_U1, VISOR_V1, full, 0, 0, -1);
        vertex(out, last, x1, y0, z, 0, VISOR_V1, full, 0, 0, -1);
    }

    /**
     * A 1 x 1 x 2 px copper pin out of the back, {@code shift} block units east of the antenna
     * pin, one texel per pixel: the tip is texel (8,0), the top and bottom run down column 8
     * (rows 0-1) along the pin, the sides along row 0 (columns 8-9).
     */
    private static void pinBox(PoseStack pose, VertexConsumer out, int light, float shift) {
        PoseStack.Pose p = pose.last();
        float x0 = BeachpartyRadio.PIN_X0 / 16 + shift, x1 = BeachpartyRadio.PIN_X1 / 16 + shift;
        float y0 = BeachpartyRadio.PIN_Y0 / 16, y1 = BeachpartyRadio.PIN_Y1 / 16;
        float z0 = BeachpartyRadio.PIN_Z0 / 16, z1 = BeachpartyRadio.PIN_Z1 / 16;
        float u0 = PIN_U0, u1 = PIN_U0 + TEXEL, u2 = PIN_U0 + 2 * TEXEL, v1 = TEXEL, v2 = 2 * TEXEL;
        // south (the tip): 1 x 1
        vertex(out, p, x0, y1, z1, u0, 0, light, 0, 0, 1);
        vertex(out, p, x1, y1, z1, u1, 0, light, 0, 0, 1);
        vertex(out, p, x1, y0, z1, u1, v1, light, 0, 0, 1);
        vertex(out, p, x0, y0, z1, u0, v1, light, 0, 0, 1);
        // up and down: 1 across (x), 2 along (z, as v)
        vertex(out, p, x0, y1, z0, u0, 0, light, 0, 1, 0);
        vertex(out, p, x1, y1, z0, u1, 0, light, 0, 1, 0);
        vertex(out, p, x1, y1, z1, u1, v2, light, 0, 1, 0);
        vertex(out, p, x0, y1, z1, u0, v2, light, 0, 1, 0);
        vertex(out, p, x0, y0, z1, u0, v2, light, 0, -1, 0);
        vertex(out, p, x1, y0, z1, u1, v2, light, 0, -1, 0);
        vertex(out, p, x1, y0, z0, u1, 0, light, 0, -1, 0);
        vertex(out, p, x0, y0, z0, u0, 0, light, 0, -1, 0);
        // east and west: 2 along (z, as u), 1 across (y)
        vertex(out, p, x1, y1, z1, u2, 0, light, 1, 0, 0);
        vertex(out, p, x1, y1, z0, u0, 0, light, 1, 0, 0);
        vertex(out, p, x1, y0, z0, u0, v1, light, 1, 0, 0);
        vertex(out, p, x1, y0, z1, u2, v1, light, 1, 0, 0);
        vertex(out, p, x0, y1, z0, u0, 0, light, -1, 0, 0);
        vertex(out, p, x0, y1, z1, u2, 0, light, -1, 0, 0);
        vertex(out, p, x0, y0, z1, u2, v1, light, -1, 0, 0);
        vertex(out, p, x0, y0, z0, u0, v1, light, -1, 0, 0);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, int light,
                               float nx, float ny, float nz) {
        out.addVertex(pose, x, y, z).setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }
}
