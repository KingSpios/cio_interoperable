package com.cio.createinteroperable.bridge.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import com.cio.createinteroperable.powerkit.PowerKitGeometry;
import com.cio.createinteroperable.bridge.MiniGridCouplerBlockEntity;

/**
 * Draws the Mini Grid Coupler's two moving parts, cut out of
 * {@code mini_grid_coupler_tier_1.json} by {@code build.gradle}: the load needle
 * ({@code pointer_facing_up}, spun about {@code clock_pin} like the Improvised
 * Power Kit's) and the flow indicator ({@code indicator_lever}, turned about the
 * indicator pin's centre, up for CPG&rarr;CEE and down for CEE&rarr;CPG). A burnt
 * coupler's needle rests at zero.
 */
public class MiniGridCouplerRenderer extends SafeBlockEntityRenderer<MiniGridCouplerBlockEntity> {

    public static final PartialModel POINTER =
            PartialModel.of(CreateInteroperable.rl("block/mini_grid_coupler/pointer"));
    public static final PartialModel INDICATOR =
            PartialModel.of(CreateInteroperable.rl("block/mini_grid_coupler/indicator"));

    /** Touch point so the partials register before Flywheel bakes them. */
    public static void init() {
    }

    /** {@code clock_pin} centre [7.8,6.8,3.5]-[8.3,7.3,4.5]. */
    private static final float PIN_X = 8.05f / 16f, PIN_Y = 7.05f / 16f, PIN_Z = 4.0f / 16f;
    /** Indicator pin centre [3,6,1]-[5,8,3]. */
    private static final float IND_Y = 7f / 16f, IND_Z = 2f / 16f;

    public MiniGridCouplerRenderer(BlockEntityRendererProvider.Context context) {
        super();
    }

    @Override
    protected void renderSafe(MiniGridCouplerBlockEntity be, float partialTicks, PoseStack ms,
                              MultiBufferSource buffer, int light, int overlay) {
        BlockState state = be.getBlockState();

        ms.pushPose();
        applyFacing(ms, state);

        // -ve = clockwise looking at the gauge (+Z)
        float needle = (float) Math.toRadians(-be.getGaugeDegrees(partialTicks));
        CachedBuffers.partial(POINTER, state)
                .translate(PIN_X, PIN_Y, PIN_Z)
                .rotateZ(needle)
                .translate(-PIN_X, -PIN_Y, -PIN_Z)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.solid()));

        // The lever points out of the front (+Z); turning it up is -ve about X.
        float indicator = (float) Math.toRadians(-be.getIndicatorAngle(partialTicks));
        CachedBuffers.partial(INDICATOR, state)
                .translate(0, IND_Y, IND_Z)
                .rotateX(indicator)
                .translate(0, -IND_Y, -IND_Z)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutout()));

        ms.popPose();
    }

    /**
     * The blockstate JSON's model rotation, floor/ceiling {@code top} included: x first, then y
     * (so y is pushed first); JSON angles turn clockwise, Axis counter-clockwise. As the Power Kits'.
     */
    private static void applyFacing(PoseStack ms, BlockState state) {
        ms.translate(0.5, 0.5, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(-PowerKitGeometry.modelY(state)));
        ms.mulPose(Axis.XP.rotationDegrees(-PowerKitGeometry.modelX(state)));
        ms.translate(-0.5, -0.5, -0.5);
    }
}
