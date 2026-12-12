package com.cio.createinteroperable.trafficsignal.client;

import com.cio.createinteroperable.trafficsignal.*;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.api.client.RenderTypesApi;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.EnumMap;
import java.util.Map;

/**
 * A train signal's light (any {@link TrainSignalHead}), drawn from the block with the block entity:
 * each lit lens again in full-bright with its lit texture
 * ({@code block/<head>/lit_<lens>_<colour>}), plus an additive halo and god rays
 * ({@code block/<head>/glow_<lens>}) tinted with the lens's colour. Brownouts dim both.
 */
public class TrainSignalRenderer extends SafeBlockEntityRenderer<TrainSignalBlockEntity> {
    private static final Map<TrainSignalHead, PartialModel[][]> LIT = new EnumMap<>(TrainSignalHead.class);
    private static final Map<TrainSignalHead, PartialModel[]> GLOW = new EnumMap<>(TrainSignalHead.class);
    /** Edge-only god rays ({@code glow_<lens>_edge}) for symbol displays, so no ray crosses the symbol. Heads with glyphs only. */
    private static final Map<TrainSignalHead, PartialModel[]> GLOW_EDGE = new EnumMap<>(TrainSignalHead.class);
    private static final float GLOW_STRENGTH = 0.85f;
    /**
     * A paired TPS Signal monitor: per digit and segment the lit segment ({@code block/tpsley/segment_<digit>_<a..g>})
     * and its soft bloom ({@code bloom_...}, the segment's own pixels and one pixel round them); the short god rays
     * off the glass ({@code block/tpsley/rays}).
     */
    private static final PartialModel[][] SEGMENT = new PartialModel[2][7];
    private static final PartialModel[][] BLOOM = new PartialModel[2][7];
    private static final PartialModel RAYS = PartialModel.of(CreateInteroperable.rl("block/tpsley/rays"));
    /** Additive strength of the digits' bloom and rays (kept low: a soft glow, not a lamp). */
    private static final float BLOOM_STRENGTH = 0.55f, RAY_STRENGTH = 0.35f;

    private static boolean hasGlyph(TrainSignalHead head) {
        for (int lens = 0; lens < head.lensCount(); lens++) {
            for (LensColour colour : head.colours(lens)) {
                if (colour.glyph != null) {
                    return true;
                }
            }
        }
        return false;
    }

    static {
        for (TrainSignalHead head : TrainSignalHead.values()) {
            PartialModel[][] lit = new PartialModel[head.lensCount()][];
            PartialModel[] glow = new PartialModel[head.lensCount()];
            for (int lens = 0; lens < head.lensCount(); lens++) {
                LensColour[] colours = head.colours(lens);
                lit[lens] = new PartialModel[colours.length];
                for (int c = 0; c < colours.length; c++) {
                    lit[lens][c] = PartialModel.of(CreateInteroperable.rl("block/" + head.id + "/lit_" + head.lensName(lens) + "_" + colours[c].key()));
                }
                glow[lens] = PartialModel.of(CreateInteroperable.rl("block/" + head.id + "/glow_" + head.lensName(lens)));
            }
            LIT.put(head, lit);
            GLOW.put(head, glow);
            if (hasGlyph(head)) {
                PartialModel[] edge = new PartialModel[head.lensCount()];
                for (int lens = 0; lens < head.lensCount(); lens++) {
                    edge[lens] = PartialModel.of(CreateInteroperable.rl("block/" + head.id + "/glow_" + head.lensName(lens) + "_edge"));
                }
                GLOW_EDGE.put(head, edge);
            }
        }
    }

    static {
        for (int d = 0; d < 2; d++) {
            for (int seg = 0; seg < 7; seg++) {
                SEGMENT[d][seg] = PartialModel.of(CreateInteroperable.rl("block/tpsley/segment_" + d + "_" + (char) ('a' + seg)));
                BLOOM[d][seg] = PartialModel.of(CreateInteroperable.rl("block/tpsley/bloom_" + d + "_" + (char) ('a' + seg)));
            }
        }
    }

    /** Loads this class so the PartialModels register before Flywheel bakes its set. */
    public static void init() {
    }

    public TrainSignalRenderer(BlockEntityRendererProvider.Context context) {
        super();
    }

    @Override
    protected void renderSafe(TrainSignalBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (be.getLevel() == null || !state.hasProperty(TrafficSignal.FACING)) {
            return;
        }
        TrainSignalHead head = be.head();
        int facingDegrees = -TrafficSignal.yaw(state);
        if (be.isTpsPaired()) {
            renderDigits(be, ms, buffer);
        }
        int code = head.codeOf(be.getLevel(), be.getBlockPos());
        if (code == 0) {
            return;
        }
        float strength = state.getValue(TrafficSignal.DIM) ? (float) TrafficSignalDevice.effectiveness(be.volts()) : 1f;
        int lensShade = (int) (255 * (0.45f + 0.55f * strength));
        float g = GLOW_STRENGTH * strength * strength;
        for (int lens = 0; lens < head.lensCount(); lens++) {
            int field = TrainSignalHead.field(code, lens);
            if (field == 0 || field > head.colours(lens).length) {
                continue;
            }
            LensColour colour = head.colours(lens)[field - 1];
            int[] tint = colour.tint;
            PartialModel glow = colour.glyph != null && GLOW_EDGE.containsKey(head) ? GLOW_EDGE.get(head)[lens] : GLOW.get(head)[lens];
            CachedBuffers.partial(LIT.get(head)[lens][field - 1], state)
                    .rotateYCenteredDegrees(facingDegrees)
                    .disableDiffuse()
                    .light(LightTexture.FULL_BRIGHT)
                    .color(lensShade, lensShade, lensShade, 255)
                    .renderInto(ms, buffer.getBuffer(RenderType.cutout()));
            CachedBuffers.partial(glow, state)
                    .rotateYCenteredDegrees(facingDegrees)
                    .disableDiffuse()
                    .light(LightTexture.FULL_BRIGHT)
                    .color((int) (tint[0] * g), (int) (tint[1] * g), (int) (tint[2] * g), 255)
                    .renderInto(ms, buffer.getBuffer(RenderTypesApi.ADDITIVE_LIGHT));
        }
    }

    /**
     * The paired TPS Signal monitor, while the signal has power: the server's whole TPS in full-bright orange
     * segments over the glass's ghost segments, each with a soft one-pixel bloom, and short orange god rays off
     * the glass. Turned with the monitor's own facing; a brownout dims it all.
     */
    private static void renderDigits(TrainSignalBlockEntity be, PoseStack ms, MultiBufferSource buffer) {
        if (!be.isPowered() || be.getLevel() == null) {
            return;
        }
        int dy = be.pairDy();
        BlockState monitor = be.getLevel().getBlockState(be.getBlockPos().above(dy));
        if (!(monitor.getBlock() instanceof TpsleyBlock)) {
            return;
        }
        int degrees = -TrafficSignal.yaw(monitor);
        float strength = be.isBrownout() ? (float) TrafficSignalDevice.effectiveness(be.volts()) : 1f;
        float shade = 0.45f + 0.55f * strength;
        float bloom = BLOOM_STRENGTH * strength * strength, ray = RAY_STRENGTH * strength * strength;
        int[] rgb = Tpsley.DIGIT_RGB;
        int value = ServerTps.whole(be.tps());
        ms.pushPose();
        ms.translate(0, dy, 0);
        for (int d = 0; d < 2; d++) {
            int mask = Tpsley.mask(value, d);
            for (int seg = 0; seg < 7; seg++) {
                if ((mask & (1 << seg)) == 0) {
                    continue;
                }
                CachedBuffers.partial(SEGMENT[d][seg], monitor)
                        .rotateYCenteredDegrees(degrees)
                        .disableDiffuse()
                        .light(LightTexture.FULL_BRIGHT)
                        .color((int) (rgb[0] * shade), (int) (rgb[1] * shade), (int) (rgb[2] * shade), 255)
                        .renderInto(ms, buffer.getBuffer(RenderType.cutout()));
                CachedBuffers.partial(BLOOM[d][seg], monitor)
                        .rotateYCenteredDegrees(degrees)
                        .disableDiffuse()
                        .light(LightTexture.FULL_BRIGHT)
                        .color((int) (rgb[0] * bloom), (int) (rgb[1] * bloom), (int) (rgb[2] * bloom), 255)
                        .renderInto(ms, buffer.getBuffer(RenderTypesApi.ADDITIVE_LIGHT));
            }
        }
        CachedBuffers.partial(RAYS, monitor)
                .rotateYCenteredDegrees(degrees)
                .disableDiffuse()
                .light(LightTexture.FULL_BRIGHT)
                .color((int) (rgb[0] * ray), (int) (rgb[1] * ray), (int) (rgb[2] * ray), 255)
                .renderInto(ms, buffer.getBuffer(RenderTypesApi.ADDITIVE_LIGHT));
        ms.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(TrainSignalBlockEntity be) {
        AABB box = new AABB(be.getBlockPos()).expandTowards(0, be.head().twoBlocks ? 1.25 : 0.1, 0).inflate(1.5, 0.5, 1.5);
        return be.head().pairsWithTpsMonitor() ? box.inflate(0, 1, 0) : box;
    }
}
