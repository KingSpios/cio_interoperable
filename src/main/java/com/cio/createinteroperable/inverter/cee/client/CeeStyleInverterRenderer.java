package com.cio.createinteroperable.inverter.cee.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.client.VisorText;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import com.cio.createinteroperable.inverter.cee.CeeStyleInverterBlock;
import com.cio.createinteroperable.inverter.cee.InverterBlockEntity;
import com.cio.createinteroperable.inverter.cee.InverterDevice;

/**
 * The CEE Inverter's knobs and visor. Model coordinates are the north-facing model's, turned as
 * the synchroscope's blockstate turns it ({@link CeeStyleInverterBlock#angleFor}).
 *
 * <p>The visor (z 9.5) shows only through the case's window: x 4&ndash;12, y 8&ndash;12 with
 * its corners cut (the front texture's transparent texels). While the DC input is live it is lit
 * and carries, all inside that window:</p>
 * <ul>
 *   <li>text only in the 5 x 3 px area x 6&ndash;11, y 8&ndash;11 (its top-left, east, corner
 *   the 4th pixel down and the 4th in from the east): state + frequency, volts to neutral / between phases, the
 *   load; one 1 px row each, dark blue over a light yellow shadow;</li>
 *   <li>a segmented load bar along the top row (y 11&ndash;12, x 5&ndash;11), against the 20 kW
 *   rating;</li>
 *   <li>three phase bars, L1&ndash;L3 in the phases' colours, in the sliver left of the text
 *   (x 4&ndash;6, y 9&ndash;11), each as tall as its volts against the highest;</li>
 *   <li>the RUN (green) and LIMIT / TRIP (amber / red) lamps in the sliver right of it
 *   (x 11&ndash;12, y 9&ndash;11).</li>
 * </ul>
 * The frequency knob (the artist's {@code west}, centre x 10, y 6) turns over the same 270 degree
 * sweep as the CIO Inverter's; the button ({@code east}) stays 0.4 px in while switched on.
 */
public class CeeStyleInverterRenderer extends SafeBlockEntityRenderer<InverterBlockEntity> {

    public static final PartialModel KNOB = PartialModel.of(CreateInteroperable.rl("block/cee_style_inverter/knob"));
    public static final PartialModel BUTTON = PartialModel.of(CreateInteroperable.rl("block/cee_style_inverter/button"));

    /** Touch point so the partials register before Flywheel bakes them. */
    public static void init() {
    }

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("block/white_concrete");
    private static final float KNOB_X = 10f / 16f, KNOB_Y = 6f / 16f, KNOB_Z = 9.5f / 16f;
    private static final float BUTTON_TRAVEL = 0.4f / 16f;
    /** The visor plane, and the layers drawn a hair in front of it (px). */
    private static final float BACKING = 9.49f, MARKS = 9.47f, TEXT = 9.45f;
    private static final int LIT = 0xFFE2F0DC;
    private static final int[] PHASE = {VisorText.LCD_INK, 0xFF7A1C1C, 0xFF1D5B2A};
    private static final int BAR_DIM = 0x40203020, GREEN = 0xFF3FCF55, AMBER = 0xFFE8A030, RED = 0xFFD8402F;

    private float u, v;

    public CeeStyleInverterRenderer(BlockEntityRendererProvider.Context context) {
        super();
    }

    @Override
    protected void renderSafe(InverterBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        BlockState state = be.getBlockState();
        ms.pushPose();
        ms.translate(0.5, 0, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(-CeeStyleInverterBlock.angleFor(state)));
        ms.translate(-0.5, 0, -0.5);

        CachedBuffers.partial(KNOB, state)
                .translate(KNOB_X, KNOB_Y, KNOB_Z)
                .rotateZ((float) Math.toRadians(-be.freqKnobDegrees(partialTicks)))
                .translate(-KNOB_X, -KNOB_Y, -KNOB_Z)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutout()));
        // Pressed in = towards the case's back (+z in the north-facing model).
        CachedBuffers.partial(BUTTON, state)
                .translate(0, 0, BUTTON_TRAVEL * be.buttonTravel(partialTicks))
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutout()));

        if (be.isPowered()) {
            drawVisor(be, ms, buffer);
        }
        ms.popPose();
    }

    private void drawVisor(InverterBlockEntity be, PoseStack ms, MultiBufferSource buffer) {
        TextureAtlasSprite white = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(WHITE);
        u = white.getU(0.5f);
        v = white.getV(0.5f);
        VertexConsumer consumer = buffer.getBuffer(RenderType.translucent());
        Matrix4f m = ms.last().pose();

        // Lit backing over the whole window (the case's frame hides what lies outside it).
        rect(consumer, m, 4, 8, 12, 12, BACKING, LIT);

        // Load bar along the top row: ten segments against the rating.
        double load = Math.min(1.0, be.acWatts() / be.maxPower());
        int lit = (int) Math.ceil(load * 10 - 1e-6);
        for (int i = 0; i < 10; i++) {
            float x = 5.1f + i * 0.6f;
            int colour = i < lit ? (i < 7 ? GREEN : i < 9 ? AMBER : RED) : BAR_DIM;
            rect(consumer, m, x, 11.2f, x + 0.45f, 11.8f, MARKS, colour);
        }

        // Phase bars left of the text.
        double max = Math.max(1, Math.max(be.phaseVolts(0), Math.max(be.phaseVolts(1), be.phaseVolts(2))));
        for (int i = 0; i < 3; i++) {
            float x = 4.2f + i * 0.6f;
            float h = be.isRunning() ? (float) (1.8 * be.phaseVolts(i) / max) : 0f;
            rect(consumer, m, x, 9.1f, x + 0.45f, 10.9f, MARKS, BAR_DIM);
            if (h > 0.05f) {
                rect(consumer, m, x, 9.1f, x + 0.45f, 9.1f + h, MARKS - 0.01f, PHASE[i]);
            }
        }

        // Lamps right of the text: RUN above, LIMIT / TRIP below.
        InverterDevice.State state = be.state();
        rect(consumer, m, 11.15f, 10.15f, 11.85f, 10.85f, MARKS, be.isRunning() ? GREEN : BAR_DIM);
        int warn = state == InverterDevice.State.TRIPPED || state == InverterDevice.State.GRID_FAULT ? RED
                : state == InverterDevice.State.LIMIT || state == InverterDevice.State.SYNCING ? AMBER : BAR_DIM;
        rect(consumer, m, 11.15f, 9.15f, 11.85f, 9.85f, MARKS, warn);

        // Text: three 1 px rows in x 6-11, y 8-11, facing north.
        double hz = be.isRunning() ? be.runningHz() : be.frequency();
        String[] rows = {
                Lang.component("inverter.visor." + state.key()).getString() + " " + Math.round(hz) + "Hz",
                // To neutral / between phases (the three averaged).
                Math.round((be.phaseVolts(0) + be.phaseVolts(1) + be.phaseVolts(2)) / 3) + "/"
                        + Math.round((be.lineVolts(0) + be.lineVolts(1) + be.lineVolts(2)) / 3) + "V",
                InverterRenderer.watts(be.acWatts()),
        };
        for (int i = 0; i < rows.length; i++) {
            float centreY = (11f - i - 0.5f) / 16f;
            VisorText.drawShadowed(ms, buffer, rows[i], 8.5f / 16f, centreY, TEXT / 16f, 4.8f, 0.9f, 0f,
                    VisorText.LCD_INK, VisorText.LCD_SHADOW, LightTexture.FULL_BRIGHT);
        }
    }

    /** A full-bright north-facing rectangle over model pixels (x1..x2, y1..y2) at depth z px, both sides. */
    private void rect(VertexConsumer consumer, Matrix4f m, float x1, float y1, float x2, float y2, float z, int argb) {
        float a = (argb >>> 24) / 255f, r = (argb >> 16 & 0xFF) / 255f, g = (argb >> 8 & 0xFF) / 255f, b = (argb & 0xFF) / 255f;
        float zz = z / 16f, ax = x1 / 16f, bx = x2 / 16f, ay = y1 / 16f, by = y2 / 16f;
        float[][] corners = {{bx, ay}, {ax, ay}, {ax, by}, {bx, by}};
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 4; i++) {
                float[] c = corners[pass == 0 ? i : 3 - i];
                consumer.addVertex(m, c[0], c[1], zz).setColor(r, g, b, a).setUv(u, v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, -1);
            }
        }
    }
}
