package com.cio.createinteroperable.thermal.aircon.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import com.cio.createinteroperable.thermal.aircon.AirconMotorBottomInfo;

/**
 * Spins the Aircon Motor's fan blades about the central pin. The blades are a partial model split out of the artist's
 * {@code aircon_new_motor.json} at build time ({@code generateAirconMotorModels}), so the baked body does not draw them.
 * One class serves the Power Grid and the Electro Energetics motors through {@link AirconMotorBottomInfo}.
 * <p>
 * The partial is authored at FACING=NORTH, so the block's facing is applied by hand ({@code CachedBuffers.partial}
 * ignores the blockstate's {@code y} rotation).
 */
public class AirconMotorBottomRenderer<T extends BlockEntity & AirconMotorBottomInfo> extends SafeBlockEntityRenderer<T> {
    /** The central pin (pin_holder), in block units; the blades lie in the z=14 plane. */
    private static final float PIN_X = 8f / 16f, PIN_Y = 8f / 16f;

    public static final PartialModel BLADES = PartialModel.of(CreateInteroperable.rl("block/aircon_motor/blades"));

    /** Registers the partial model before Flywheel bakes its set. */
    public static void init() {
    }

    public AirconMotorBottomRenderer(BlockEntityRendererProvider.Context context) {
        super();
    }

    @Override
    protected void renderSafe(T be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) || be.getLevel() == null) {
            return;
        }
        float time = be.getLevel().getGameTime() + partialTicks;
        float degrees = be.getBladeSpin().advance(be.getSmoothedPerformance(), time);
        int facing = switch (state.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };

        ms.pushPose();
        ms.translate(0.5, 0, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(-facing));
        ms.translate(-0.5, 0, -0.5);
        CachedBuffers.partial(BLADES, state)
                .translate(PIN_X, PIN_Y, 0)
                .rotateZ((float) Math.toRadians(degrees))
                .translate(-PIN_X, -PIN_Y, 0)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutoutMipped()));
        ms.popPose();
    }
}
