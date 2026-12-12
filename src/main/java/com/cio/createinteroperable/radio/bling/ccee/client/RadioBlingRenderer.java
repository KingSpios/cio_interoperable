package com.cio.createinteroperable.radio.bling.ccee.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.radio.receiver.ReceiverSettings;
import com.cio.createinteroperable.telephone.RadioTuning;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingBlock;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingBlockEntity;

/**
 * The Bling Radio's moving and glowing parts (cut out of the artist's OBJ by
 * {@code z_working_assets/radio_bling/make_radio_bling.py}): the three knobs, each turned about its
 * own centre (clockwise, seen from the front, as it goes up), the needle slid along the gauge plate
 * (its west end at channel 0, its east end at 6000) and the gauge plate's paper. While the radio is
 * on and powered ({@link RadioBlingBlock#LIT}) the paper and needle take their warm "lit" texture
 * and are drawn full bright: they read in the dark, but give off no light. Everything eases to its
 * value, and shows the value being turned before the server has it ({@link RadioBlingKnobClient}).
 */
public class RadioBlingRenderer extends SafeBlockEntityRenderer<RadioBlingBlockEntity> {
    private static PartialModel part(String name) {
        return PartialModel.of(CreateInteroperable.rl("block/radio_bling/" + name));
    }

    public static final PartialModel KNOB_FREQUENCY = part("knob_frequency");
    public static final PartialModel KNOB_POWER = part("knob_power");
    public static final PartialModel KNOB_VOLUME = part("knob_volume");
    public static final PartialModel NEEDLE = part("needle");
    public static final PartialModel NEEDLE_LIT = part("needle_lit");
    public static final PartialModel PAPER = part("paper");
    public static final PartialModel PAPER_LIT = part("paper_lit");

    /** Touch point so the partials register before Flywheel bakes them. */
    public static void init() {
    }

    /** Knob centres (model px, south-facing): x of each, all at y 2.5. */
    private static final float FREQUENCY_X = 5f / 16, POWER_X = 8f / 16, VOLUME_X = 11f / 16, KNOB_Y = 2.5f / 16;
    /** The needle's travel: from the gauge plate's west end to its east end (plate 6 px, needle 0.2 px). */
    private static final float NEEDLE_TRAVEL = 5.8f / 16;
    /** Ten turns of the frequency knob across the band; the volume knob turns 270 degrees; on/off a quarter turn. */
    private static final float FREQUENCY_DEGREES_PER_CHANNEL = 3600f / RadioTuning.MAX_CHANNEL;
    private static final float VOLUME_DEGREES = 270f;
    private static final float POWER_DEGREES = 90f;
    /** How far each frame closes on the value. */
    private static final float EASE = 0.3f;

    public RadioBlingRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    protected void renderSafe(RadioBlingBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                              int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof RadioBlingBlock)) {
            return;
        }
        int channel = RadioBlingKnobClient.channel(be);
        float needle = channel / (float) RadioTuning.MAX_CHANNEL * NEEDLE_TRAVEL;
        float frequency = -channel * FREQUENCY_DEGREES_PER_CHANNEL;
        float volume = -RadioBlingKnobClient.volume(be) / (float) ReceiverSettings.MAX_VOLUME * VOLUME_DEGREES;
        float power = RadioBlingKnobClient.on(be) ? -POWER_DEGREES : 0f;
        be.needleShown = ease(be.needleShown, needle);
        be.frequencyKnobShown = ease(be.frequencyKnobShown, frequency);
        be.volumeKnobShown = ease(be.volumeKnobShown, volume);
        be.powerKnobShown = ease(be.powerKnobShown, power);

        boolean lit = state.getValue(RadioBlingBlock.LIT);
        int glow = lit ? LightTexture.FULL_BRIGHT : light;
        VertexConsumer out = buffer.getBuffer(RenderType.cutout());

        ms.pushPose();
        // The south-facing model turned to the block's facing, as the blockstate turns the body.
        ms.translate(0.5, 0, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(-90f * RadioBlingBlock.quarterTurns(state.getValue(RadioBlingBlock.FACING))));
        ms.translate(-0.5, 0, -0.5);

        knob(KNOB_FREQUENCY, state, FREQUENCY_X, be.frequencyKnobShown, light, ms, out);
        knob(KNOB_POWER, state, POWER_X, be.powerKnobShown, light, ms, out);
        knob(KNOB_VOLUME, state, VOLUME_X, be.volumeKnobShown, light, ms, out);
        CachedBuffers.partial(lit ? PAPER_LIT : PAPER, state)
                .light(glow)
                .renderInto(ms, out);
        CachedBuffers.partial(lit ? NEEDLE_LIT : NEEDLE, state)
                .translate(be.needleShown, 0, 0)
                .light(glow)
                .renderInto(ms, out);
        ms.popPose();
    }

    /** A knob turned {@code degrees} about its own axis (+Z, out of the front). */
    private static void knob(PartialModel model, BlockState state, float x, float degrees, int light, PoseStack ms,
                             VertexConsumer out) {
        CachedBuffers.partial(model, state)
                .translate(x, KNOB_Y, 0)
                .rotateZ((float) Math.toRadians(degrees))
                .translate(-x, -KNOB_Y, 0)
                .light(light)
                .renderInto(ms, out);
    }

    private static float ease(float shown, float target) {
        if (Float.isNaN(shown) || shown < -1e6f || Math.abs(target - shown) < 1e-4f) {
            return target;
        }
        return shown + (target - shown) * EASE;
    }
}
