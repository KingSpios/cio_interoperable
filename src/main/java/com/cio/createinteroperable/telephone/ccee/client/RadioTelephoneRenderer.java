package com.cio.createinteroperable.telephone.ccee.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.TelephoneCore;
import com.cio.createinteroperable.telephone.TelephoneNumbers;
import com.cio.createinteroperable.telephone.client.TelephoneRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import com.cio.createinteroperable.telephone.ccee.CommsRelayBlockEntity;
import com.cio.createinteroperable.telephone.ccee.RadioTelephoneBlockEntity;

/**
 * The Radio Telephone's plates (as on every CIO phone, drawn in front of its visor lids), save
 * that its status plate's top row is the radio readout - on its own antennas the channel with 0-3
 * signal bars beside it on a radio call, on the RTI route the exchange it uses, off the air
 * "Wire only" - and the status ("Free", or the call's status, number and label in turn) sits on
 * the row below; and the frequency knob: the
 * dial and its pointer, cut out of {@code radio_telephone.json} by {@code build.gradle} (which
 * stands the pointer on the dial's centre), turned as one piece about the dial's centre,
 * pointer upright at channel 0 and 350&deg; clockwise (seen from the dial's side) at channel 6000.
 */
public class RadioTelephoneRenderer extends TelephoneRenderer<RadioTelephoneBlockEntity> {

    public static final PartialModel POINTER = PartialModel.of(CreateInteroperable.rl("block/radio_telephone/pointer"));

    /** Touch point so the partial registers before Flywheel bakes it. */
    public static void init() {
    }

    /** The visor lids' front face. */
    private static final float VISOR_FRONT_PX = 11.8f;
    /** The dial's centre: freq_dial [10.5,11,13]-[11.5,13,15]. */
    private static final float PIVOT_Y = 12f / 16f, PIVOT_Z = 14f / 16f;
    /** A dark LCD green on the light plate (about 4.6:1), and an unlit segment. */
    private static final int FREQUENCY_COLOR = 0xFF1F7A45;
    private static final int UNLIT_COLOR = 0x60203028;
    /** "Noise": a deep yellow that still reads on the light plate. */
    private static final int NOISE_INK = 0xFFB38600;
    /**
     * The status plate's top row (y 12-13): signal bars on the viewer's right (model -X), x of each
     * bar's left edge short to tall, inset PAD from the plate's side and top; the channel left of them.
     */
    private static final float[] BAR_X = {6.85f, 6.55f, 6.25f};
    private static final float BAR_WIDTH = 0.2f, BAR_BOTTOM = 12.1f, BAR_TOP = 12.75f;
    private static final float CHANNEL_X0 = 7.15f, CHANNEL_X1 = 10f - PAD;

    public RadioTelephoneRenderer(BlockEntityRendererProvider.Context context) {
        super(context, VISOR_FRONT_PX);
    }

    @Override
    protected void renderSafe(RadioTelephoneBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                              int light, int overlay) {
        super.renderSafe(be, partialTicks, ms, buffer, light, overlay);

        ms.pushPose();
        turnWithModel(ms, TelephoneNumbers.angleFor(be.getBlockState()));

        // Clockwise seen from the dial's side (+X) is negative about X.
        float angle = (float) Math.toRadians(-be.pointerDegrees(partialTicks));
        CachedBuffers.partial(POINTER, be.getBlockState())
                .translate(0, PIVOT_Y, PIVOT_Z)
                .rotateX(angle)
                .translate(0, -PIVOT_Y, -PIVOT_Z)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutout()));
        ms.popPose();
    }

    /** The status plate: the radio readout on its top row, the status ("Free", or status / number / label in turn) below. */
    @Override
    protected void drawStatus(RadioTelephoneBlockEntity be, TelephoneCore core, PoseStack ms, MultiBufferSource buffer) {
        float rowCentre = (STATUS_TOP_ROW + 0.5f - PAD / 2) / 16f, rowHeight = (1f - PAD) * LINE_PER_GLYPH;
        switch (be.route()) {
            case DIRECT -> {
                // The band start while a player turns the dial, else the channel the phone is on.
                int channel = RadioKnobClient.isTurning(be.getBlockPos())
                        ? RadioKnobClient.shown(be.getBlockPos(), be.channel()) : be.activeChannel();
                drawFittedText(ms, buffer, String.format("%04d", channel), (CHANNEL_X0 + CHANNEL_X1) / 2 / 16f, rowCentre,
                        CHANNEL_X1 - CHANNEL_X0, rowHeight, FREQUENCY_COLOR, LightTexture.FULL_BRIGHT);
                drawSignalBars(ms, buffer, be.isCallAnswered() ? be.signalBars() : 0);
            }
            case RTI -> drawRow(ms, buffer, Lang.component("telephone.visor.rti",
                            be.rtiFound() ? CommsRelayBlockEntity.formatId(be.rtiId()) : "----").getString(),
                    STATUS_TOP_ROW, 1, FREQUENCY_COLOR, LightTexture.FULL_BRIGHT);
            case OFF -> drawRow(ms, buffer, Lang.component("telephone.visor.wire_only").getString(),
                    STATUS_TOP_ROW, 1, NETWORK_INK, LightTexture.FULL_BRIGHT);
        }
        TelephoneCore.VisorStatus status = core.visorStatus();
        if (status == TelephoneCore.VisorStatus.FREE) {
            // Idle on a channel something else is using: it plays it quietly, and says so.
            boolean noise = be.route() == RadioTelephoneBlockEntity.Route.DIRECT && be.hearsAir();
            drawRow(ms, buffer, Lang.component(noise ? "telephone.visor.noise" : "telephone.visor.free").getString(),
                    STATUS_BOTTOM_ROW, -1, noise ? NOISE_INK : FREE_INK, LightTexture.FULL_BRIGHT);
            return;
        }
        // One row for three things: the status, the number, the label (when there is one), 2 s each.
        String label = core.visorPartnerLabel();
        int turns = label.isEmpty() ? 2 : 3;
        long turn = be.getLevel() == null ? 0 : (be.getLevel().getGameTime() / ALTERNATE_TICKS) % turns;
        if (turn == 0) {
            drawRow(ms, buffer, Lang.component("telephone.visor." + status.key()).getString(), STATUS_BOTTOM_ROW, -1,
                    statusInk(status), LightTexture.FULL_BRIGHT);
        } else {
            drawRow(ms, buffer, turn == 1 ? visorNumber(core.visorPartnerNumber()) : label, STATUS_BOTTOM_ROW, -1,
                    NUMBER_INK, LightTexture.FULL_BRIGHT);
        }
    }

    /** Three bars rising toward the viewer's right, lit up to {@code bars}, just in front of the visor. */
    private static void drawSignalBars(PoseStack ms, MultiBufferSource buffer, int bars) {
        VertexConsumer out = buffer.getBuffer(RenderType.textBackground());
        Matrix4f pose = ms.last().pose();
        float z = (VISOR_FRONT_PX - 0.04f) / 16f;
        for (int i = 0; i < BAR_X.length; i++) {
            float x0 = BAR_X[i] / 16f, x1 = (BAR_X[i] + BAR_WIDTH) / 16f;
            float y0 = BAR_BOTTOM / 16f;
            float y1 = (BAR_BOTTOM + (BAR_TOP - BAR_BOTTOM) * (i + 1) / BAR_X.length) / 16f;
            int colour = i < bars ? FREQUENCY_COLOR : UNLIT_COLOR;
            // Facing north (-Z), toward the room.
            out.addVertex(pose, x1, y0, z).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
            out.addVertex(pose, x0, y0, z).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
            out.addVertex(pose, x0, y1, z).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
            out.addVertex(pose, x1, y1, z).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
        }
    }
}
