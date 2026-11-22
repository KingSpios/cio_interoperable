package com.cio.createinteroperable.trafficsignal.cee;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.streetlight.StreetlightRenderer;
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
        int code = head.codeOf(be.getLevel(), be.getBlockPos());
        if (code == 0) {
            return;
        }
        int facingDegrees = -TrafficSignal.yaw(state);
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
                    .renderInto(ms, buffer.getBuffer(StreetlightRenderer.ADDITIVE));
        }
    }

    @Override
    public AABB getRenderBoundingBox(TrainSignalBlockEntity be) {
        return new AABB(be.getBlockPos()).expandTowards(0, be.head().twoBlocks ? 1.25 : 0.1, 0).inflate(1.5, 0.5, 1.5);
    }
}
