package com.cio.createinteroperable.thermal.thermostat.client;

import com.cio.createinteroperable.CreateInteroperable;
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
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;
import com.cio.createinteroperable.thermal.thermostat.ThermostatBlock;
import com.cio.createinteroperable.thermal.thermostat.ThermostatBlockEntity;
import com.cio.createinteroperable.thermal.thermostat.ThermostatDial;

/**
 * The Thermostat's moving parts: the actual-temperature gauge, the target gauge group and the knob group, and the
 * lit visor. All gauges turn about the pin at (8, 8.5) on the dial ({@link ThermostatDial#pointerDegrees}: up 20 C,
 * a quarter turn per 20 C); the actual one eases toward the room's temperature, the target one follows the knob at
 * once ({@link ThermostatClient#shownSetpoint}). {@code spin_pin} is the target gauge's own centre pin and turns
 * with it about that same pivot; {@code target_gauge_knob} is mounted on the knob itself and turns with it about
 * the knob's pivot ({@link ThermostatDial#KNOB_X}, {@link ThermostatDial#KNOB_Y}) — the knob is the physical control
 * the player grabs (right-click + scroll, like the radio TX/RX knobs) to set the target. While switched on the
 * visor glows the lid's cyan with the room's temperature. Model coordinates are the south-facing model's, turned as
 * the blockstate turns it.
 */
public class ThermostatRenderer extends SafeBlockEntityRenderer<ThermostatBlockEntity> {
    public static final PartialModel ACTUAL = PartialModel.of(CreateInteroperable.rl("block/thermostat/actual_gauge"));
    public static final PartialModel TARGET = PartialModel.of(CreateInteroperable.rl("block/thermostat/target_gauge"));
    public static final PartialModel SPIN_PIN = PartialModel.of(CreateInteroperable.rl("block/thermostat/spin_pin"));
    public static final PartialModel KNOB = PartialModel.of(CreateInteroperable.rl("block/thermostat/knob"));
    public static final PartialModel TARGET_GAUGE_KNOB = PartialModel.of(CreateInteroperable.rl("block/thermostat/target_gauge_knob"));

    /** Touch point so the partials register before Flywheel bakes them. */
    public static void init() {
    }

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("block/white_concrete");
    private static final int VISOR_LIT = 0xFF9EF5FB;
    /** How much of the gap the actual pointer closes each frame. */
    private static final float EASE = 0.08f;

    public ThermostatRenderer(BlockEntityRendererProvider.Context context) {
        super();
    }

    @Override
    protected void renderSafe(ThermostatBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof ThermostatBlock)) {
            return;
        }
        float time = be.getLevel() == null ? 0f : be.getLevel().getGameTime() + partialTicks;
        float actual = be.actualC();
        if (Float.isNaN(be.shownActualC) || Float.isNaN(actual)) {
            be.shownActualC = actual;
        } else {
            be.shownActualC += (actual - be.shownActualC) * EASE;
        }
        float target = ThermostatClient.shownSetpoint(be.getBlockPos(), be.getSetpointC());

        ms.pushPose();
        ms.translate(0.5, 0, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(-ThermostatDial.angleFor(state.getValue(ThermostatBlock.FACING))));
        ms.translate(-0.5, 0, -0.5);

        VertexConsumer cutout = buffer.getBuffer(RenderType.cutout());
        float px = ThermostatDial.PIVOT_X / 16f, py = ThermostatDial.PIVOT_Y / 16f;
        CachedBuffers.partial(ACTUAL, state)
                .translate(px, py, 0)
                .rotateZ((float) Math.toRadians(ThermostatDial.pointerDegrees(be.shownActualC, time)))
                .translate(-px, -py, 0)
                .light(light)
                .renderInto(ms, cutout);
        // An auxiliary thermometer has no setting: no red hand, the knob rests at the top.
        boolean thermometer = be.isThermometer();
        float targetRad = thermometer ? 0f : (float) Math.toRadians(ThermostatDial.pointerDegrees(target, 0f));
        if (!thermometer) {
            CachedBuffers.partial(TARGET, state)
                    .translate(px, py, 0)
                    .rotateZ(targetRad)
                    .translate(-px, -py, 0)
                    .light(light)
                    .renderInto(ms, cutout);
        }
        CachedBuffers.partial(SPIN_PIN, state)
                .translate(px, py, 0)
                .rotateZ(targetRad)
                .translate(-px, -py, 0)
                .light(light)
                .renderInto(ms, cutout);
        float kx = ThermostatDial.KNOB_X / 16f, ky = ThermostatDial.KNOB_Y / 16f;
        CachedBuffers.partial(KNOB, state)
                .translate(kx, ky, 0)
                .rotateZ(targetRad)
                .translate(-kx, -ky, 0)
                .light(light)
                .renderInto(ms, cutout);
        CachedBuffers.partial(TARGET_GAUGE_KNOB, state)
                .translate(kx, ky, 0)
                .rotateZ(targetRad)
                .translate(-kx, -ky, 0)
                .light(light)
                .renderInto(ms, cutout);

        if (be.isOn() || be.isThermometer()) {
            drawVisor(be, ms, buffer);
        }
        ms.popPose();
    }

    /** The visor (x 7-9, y 4.5-6.5, its face at z 0.49): lit, with the room's temperature in one row. */
    private void drawVisor(ThermostatBlockEntity be, PoseStack ms, MultiBufferSource buffer) {
        TextureAtlasSprite white = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(WHITE);
        VertexConsumer consumer = buffer.getBuffer(RenderType.translucent());
        rect(consumer, ms.last().pose(), white.getU(0.5f), white.getV(0.5f), 7.05f, 4.55f, 8.95f, 6.45f, 0.5f, VISOR_LIT);

        float actual = be.actualC();
        String text = Float.isNaN(actual) ? "--" : Math.round(be.isFahrenheit() ? AirconMotorUnit.toFahrenheit(actual) : actual) + "°";
        // VisorText writes on a north-facing plane: turn half a turn so it reads from the model's front (+z).
        ms.pushPose();
        ms.translate(0.5, 0, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(180));
        ms.translate(-0.5, 0, -0.5);
        VisorText.drawShadowed(ms, buffer, text, 8f / 16f, 5.5f / 16f, (16f - 0.52f) / 16f, 1.7f, 1.0f, 0f,
                VisorText.LCD_INK, VISOR_LIT, LightTexture.FULL_BRIGHT);
        ms.popPose();
    }

    /** A full-bright rectangle over model pixels (x1..x2, y1..y2) at depth z px, drawn from both sides. */
    private static void rect(VertexConsumer consumer, Matrix4f m, float u, float v, float x1, float y1, float x2, float y2, float z, int argb) {
        float a = (argb >>> 24) / 255f, r = (argb >> 16 & 0xFF) / 255f, g = (argb >> 8 & 0xFF) / 255f, b = (argb & 0xFF) / 255f;
        float zz = z / 16f, ax = x1 / 16f, bx = x2 / 16f, ay = y1 / 16f, by = y2 / 16f;
        float[][] corners = {{bx, ay}, {ax, ay}, {ax, by}, {bx, by}};
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 4; i++) {
                float[] c = corners[pass == 0 ? i : 3 - i];
                consumer.addVertex(m, c[0], c[1], zz).setColor(r, g, b, a).setUv(u, v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
            }
        }
    }
}
