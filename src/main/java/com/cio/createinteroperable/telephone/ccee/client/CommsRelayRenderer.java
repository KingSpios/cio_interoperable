package com.cio.createinteroperable.telephone.ccee.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.pole.client.FenceMountRenderer;
import com.cio.createinteroperable.telephone.client.VisorText;
import net.minecraft.world.phys.AABB;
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
import com.cio.createinteroperable.telephone.ccee.CommsRelayBlock;
import com.cio.createinteroperable.telephone.ccee.CommsRelayBlockEntity;

/**
 * The Radio Telephone Exchange's visor readout and its two knobs.
 *
 * <p>The visor ({@code visor_plate}, x 6&ndash;10, y 9&ndash;13 on the front at z 4) is 4 px
 * of an 8x8 texel sheet: 0.5 px per texel. Its lit 6x6 texels inside the frame are six text
 * rows of one texel each, so no text is taller than 0.5 px: label, band highest channel, band
 * lowest channel, ON / OFF, area code, channels in use. Drawn with the phones' own fitted
 * text ({@link VisorText}) in a frame turned so the visor faces north, full bright in a dark
 * ink that reads on the lit blue visor; nothing while unpowered (the visor is dark then).</p>
 *
 * <p>Knobs: {@code knob_1} (frequency, the band's start) and {@code knob_2} (TX level) are one
 * partial cut out by {@code build.gradle}, turned about their own centres over the Radio
 * Modem's 270 degree sweep.</p>
 */
public class CommsRelayRenderer extends SafeBlockEntityRenderer<CommsRelayBlockEntity> {

    public static final PartialModel KNOB = PartialModel.of(CreateInteroperable.rl("block/comms_relay/knob"));

    /** Touch point so the partial registers before Flywheel bakes it. */
    public static void init() {
    }

    /** Dark blue ink on the lit blue visor, over a light yellow shadow ({@link VisorText#drawShadowed}). */
    private static final int INK = VisorText.LCD_INK;
    /** The visor's front, turned to face north: z 4 -> 12, a hair in front against z-fighting. */
    private static final float VISOR_Z = (12f - 0.05f) / 16f;
    /**
     * The lit field: texels 1-6 of 8, x 6.5-9.5, y 9.5-12.5 px. The six rows keep
     * {@link #FIELD_PAD} clear of its edges, as the Power Kit viewers keep theirs.
     */
    private static final float FIELD_PAD = 0.25f;
    private static final float FIELD_WIDTH_PX = 3f - 2 * FIELD_PAD, FIELD_TOP_PX = 12.5f - FIELD_PAD;
    private static final float ROW_PX = (3f - 2 * FIELD_PAD) / 6;
    /** Knob centres (knob_1 [5,4,3.5]-[7,6,4.5], knob_2 4 px east of it). */
    private static final float KNOB_X = 6f / 16f, KNOB_Y = 5f / 16f, KNOB_Z = 4f / 16f, KNOB_GAP = 4f / 16f;

    public CommsRelayRenderer(BlockEntityRendererProvider.Context context) {
        super();
    }

    @Override
    protected void renderSafe(CommsRelayBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                              int light, int overlay) {
        BlockState state = be.getBlockState();
        // The box's back (north at facing south) against a fence post: the pole's bracket.
        FenceMountRenderer.render(be, state.getValue(CommsRelayBlock.FACING).getOpposite(), ms, buffer);
        ms.pushPose();
        ms.translate(0.5, 0, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(-CommsRelayBlock.angleFor(state)));
        ms.translate(-0.5, 0, -0.5);

        renderKnob(ms, buffer, state, light, 0, be.freqKnobDegrees(partialTicks));
        renderKnob(ms, buffer, state, light, KNOB_GAP, be.levelKnobDegrees(partialTicks));

        if (be.isPowered()) {
            // Turn about the centre so the south-facing visor faces north, as VisorText expects.
            ms.translate(0.5, 0, 0.5);
            ms.mulPose(Axis.YP.rotationDegrees(180));
            ms.translate(-0.5, 0, -0.5);
            String[] rows = {
                    be.label(),
                    String.format("%04d", be.lastChannel()),
                    String.format("%04d", be.channel()),
                    Lang.component(be.isEnabled() ? "comms_relay.visor.on" : "comms_relay.visor.off").getString(),
                    be.areaCode() == CommsRelayBlockEntity.ANY_AREA ? "---" : String.format("%03d", be.areaCode()),
                    be.channelsInUse() + "/" + be.bandWidth(),
            };
            for (int i = 0; i < rows.length; i++) {
                float centreY = (FIELD_TOP_PX - ROW_PX * i - ROW_PX / 2f) / 16f;
                VisorText.drawShadowed(ms, buffer, rows[i], 0.5f, centreY, VISOR_Z, FIELD_WIDTH_PX, ROW_PX, 0f, INK,
                        VisorText.LCD_SHADOW, LightTexture.FULL_BRIGHT);
            }
        }
        ms.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(CommsRelayBlockEntity be) {
        return FenceMountRenderer.renderBox(be);
    }

    @Override
    public int getViewDistance() {
        return FenceMountRenderer.VIEW_DISTANCE;
    }

    /** One knob, {@code dx} east of knob_1, turned {@code degrees} clockwise as seen from the front. */
    private static void renderKnob(PoseStack ms, MultiBufferSource buffer, BlockState state, int light, float dx, float degrees) {
        // Seen from the front (+Z, looking north), clockwise is negative about Z.
        CachedBuffers.partial(KNOB, state)
                .translate(KNOB_X + dx, KNOB_Y, KNOB_Z)
                .rotateZ((float) Math.toRadians(-degrees))
                .translate(-KNOB_X, -KNOB_Y, -KNOB_Z)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutout()));
    }
}
