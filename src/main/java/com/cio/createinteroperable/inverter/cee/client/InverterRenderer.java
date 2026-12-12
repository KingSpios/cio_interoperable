package com.cio.createinteroperable.inverter.cee.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.pole.client.FenceMountRenderer;
import com.cio.createinteroperable.telephone.client.VisorText;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import com.cio.createinteroperable.inverter.cee.InverterBlock;
import com.cio.createinteroperable.inverter.cee.InverterBlockEntity;

/**
 * The DC to AC Inverter's visor readout, frequency knob and on/off button.
 *
 * <p>The visor (x 6&ndash;10, y 9&ndash;13 on the front at z 4) has six one-texel rows, as the
 * Radio Telephone Exchange's: state, frequency + phase sequence, each phase's volts to
 * neutral | to the next phase (L1-L2, L2-L3, L3-L1) and the load. Dark blue ink over a light yellow shadow
 * ({@link VisorText#drawShadowed}), full bright; nothing while the DC input is dead.</p>
 *
 * <p>{@code knob_1} (west) is the frequency knob, turned over 270 degrees from 1 to 100 Hz;
 * {@code knob_2} (east) is the push button, latched 0.4 px in while switched on.</p>
 */
public class InverterRenderer extends SafeBlockEntityRenderer<InverterBlockEntity> {

    public static final PartialModel KNOB = PartialModel.of(CreateInteroperable.rl("block/cee_inverter/knob"));
    public static final PartialModel BUTTON = PartialModel.of(CreateInteroperable.rl("block/cee_inverter/button"));

    /** Touch point so the partials register before Flywheel bakes them. */
    public static void init() {
    }

    private static final float VISOR_Z = (12f - 0.05f) / 16f;
    private static final float FIELD_PAD = 0.25f;
    private static final float FIELD_WIDTH_PX = 3f - 2 * FIELD_PAD, FIELD_TOP_PX = 12.5f - FIELD_PAD;
    private static final float ROW_PX = (3f - 2 * FIELD_PAD) / 6;
    private static final float KNOB_X = 6f / 16f, KNOB_Y = 5f / 16f, KNOB_Z = 4f / 16f;
    /** 0.4 px: pressed in, the button's face (z 4.5 at rest) stops 0.1 px proud of the box front at z 4, not on it (z-fighting). */
    private static final float BUTTON_TRAVEL = 0.4f / 16f;

    public InverterRenderer(BlockEntityRendererProvider.Context context) {
        super();
    }

    @Override
    protected void renderSafe(InverterBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                              int light, int overlay) {
        BlockState state = be.getBlockState();
        FenceMountRenderer.render(be, state.getValue(InverterBlock.FACING).getOpposite(), ms, buffer);
        ms.pushPose();
        ms.translate(0.5, 0, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(-InverterBlock.angleFor(state)));
        ms.translate(-0.5, 0, -0.5);

        CachedBuffers.partial(KNOB, state)
                .translate(KNOB_X, KNOB_Y, KNOB_Z)
                .rotateZ((float) Math.toRadians(-be.freqKnobDegrees(partialTicks)))
                .translate(-KNOB_X, -KNOB_Y, -KNOB_Z)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutout()));
        CachedBuffers.partial(BUTTON, state)
                .translate(0, 0, -BUTTON_TRAVEL * be.buttonTravel(partialTicks))
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutout()));

        if (be.isPowered()) {
            ms.translate(0.5, 0, 0.5);
            ms.mulPose(Axis.YP.rotationDegrees(180));
            ms.translate(-0.5, 0, -0.5);
            String[] rows = visorRows(be);
            for (int i = 0; i < rows.length; i++) {
                float centreY = (FIELD_TOP_PX - ROW_PX * i - ROW_PX / 2f) / 16f;
                VisorText.drawShadowed(ms, buffer, rows[i], 0.5f, centreY, VISOR_Z, FIELD_WIDTH_PX, ROW_PX, 0f,
                        VisorText.LCD_INK, VisorText.LCD_SHADOW, LightTexture.FULL_BRIGHT);
            }
        }
        ms.popPose();
    }

    /** The six visor rows; the panel's LCD shows the same and more. */
    static String[] visorRows(InverterBlockEntity be) {
        double hz = be.isRunning() ? be.runningHz() : be.frequency();
        String seq = Lang.component(be.isReversed() ? "inverter.seq.acb" : "inverter.seq.abc").getString();
        return new String[]{
                Lang.component("inverter.visor." + be.state().key()).getString(),
                String.format("%.0fHz %s", hz, seq),
                "L1 " + Math.round(be.phaseVolts(0)) + "|" + Math.round(be.lineVolts(0)) + "V",
                "L2 " + Math.round(be.phaseVolts(1)) + "|" + Math.round(be.lineVolts(1)) + "V",
                "L3 " + Math.round(be.phaseVolts(2)) + "|" + Math.round(be.lineVolts(2)) + "V",
                watts(be.acWatts()),
        };
    }

    static String watts(double w) {
        return w < 1000 ? Math.round(w) + "W" : String.format("%.1fkW", w / 1000.0);
    }

    @Override
    public AABB getRenderBoundingBox(InverterBlockEntity be) {
        return FenceMountRenderer.renderBox(be);
    }

    @Override
    public int getViewDistance() {
        return FenceMountRenderer.VIEW_DISTANCE;
    }
}
