package com.cio.createinteroperable.urbandecor.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Matrix4f;
import com.cio.createinteroperable.urbandecor.UrbanFixtures;
import com.cio.createinteroperable.urbandecor.UrbanWashingMachineBlockEntity;

/**
 * Lights the indicator lamps Urban Decor already paints on its washing machine, dryer and
 * dishwasher, so a machine shows whether it is on: each lamp texel gets a full-bright
 * coloured square a hair in front of it, or a dark one when its lamp is out. Works for every
 * wrap colour and the dark twins, whose models share the geometry.
 *
 * <p>Lamp texels were found in Urban Decor 1.2.1's textures (the saturated pixels) and mapped
 * through each model's north face to block pixels (north-facing model, as the blockstates draw
 * {@code facing=north} with no rotation):</p>
 * <ul>
 *   <li>washing machine: the back control panel (north face at z 13): power lamp x 8&ndash;10,
 *   y 14&ndash;15; run lamp x 6&ndash;8, y 13&ndash;15;</li>
 *   <li>dryer: the top strip (z 1): power x 8&ndash;10, y 13&ndash;14; run x 6&ndash;8, y 12&ndash;14;</li>
 *   <li>dishwasher: one texel on the door's top edge (z 3), x 7&ndash;8, y 12&ndash;13: it is the
 *   run lamp, amber while on but idle; hidden while the door is open (it swings away).</li>
 * </ul>
 * Power lamp: red while switched on (dim while there's no power), dark when off. Run lamp:
 * green while a cycle runs, dark otherwise.
 */
public class UrbanMachineLampRenderer implements BlockEntityRenderer<UrbanWashingMachineBlockEntity> {
    private static final int RED = 0xFFFF3B30, RED_DIM = 0xFF7A2420, GREEN = 0xFF5CFF6A, AMBER = 0xFFFFB238, DARK = 0xFF26282B;
    /** A near-white block texture; the lamps take one texel of it, tinted. */
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("block/white_concrete");
    /** In front of the painted texel, px. */
    private static final float LIFT = 0.02f;

    public UrbanMachineLampRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(UrbanWashingMachineBlockEntity machine, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        draw(machine, pose, buffers);
    }

    /** Draws the lamps of {@code machine}; also called from the Crayfish node renderer, which owns the type there. */
    public static void draw(UrbanWashingMachineBlockEntity machine, PoseStack pose, MultiBufferSource buffers) {
        BlockState state = machine.getBlockState();
        if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return;
        }
        boolean on = machine.isSwitchOn();
        boolean powered = machine.appliancePowered();
        boolean running = machine.isRunning() && powered;
        int power = on ? (powered ? RED : RED_DIM) : DARK;
        int run = running ? GREEN : DARK;

        pose.pushPose();
        Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        pose.translate(0.5, 0, 0.5);
        // The blockstates turn the north-facing model clockwise by 90 per step: east 90, south 180, west 270.
        pose.mulPose(Axis.YP.rotationDegrees(-switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        }));
        pose.translate(-0.5, 0, -0.5);
        VertexConsumer consumer = buffers.getBuffer(RenderType.translucent());
        Matrix4f matrix = pose.last().pose();
        TextureAtlasSprite white = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(WHITE);
        u = white.getU(0.5f);
        v = white.getV(0.5f);
        switch (UrbanFixtures.kindOf(state)) {
            case WASHER -> {
                square(consumer, matrix, 8, 14, 10, 15, 13, power);
                square(consumer, matrix, 6, 13, 8, 15, 13, run);
            }
            case DRYER -> {
                square(consumer, matrix, 8, 13, 10, 14, 1, power);
                square(consumer, matrix, 6, 12, 8, 14, 1, run);
            }
            case DISHWASHER -> {
                boolean open = state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN);
                if (!open) {
                    square(consumer, matrix, 7, 12, 8, 13, 3, running ? GREEN : on ? AMBER : DARK);
                }
            }
            default -> {
            }
        }
        pose.popPose();
    }

    /** A full-bright north-facing square over model pixels (x1..x2, y1..y2) at depth z. */
    private static void square(VertexConsumer consumer, Matrix4f matrix, float x1, float y1, float x2, float y2, float z, int argb) {
        float a = (argb >>> 24) / 255f, r = (argb >> 16 & 0xFF) / 255f, g = (argb >> 8 & 0xFF) / 255f, b = (argb & 0xFF) / 255f;
        float zz = (z - LIFT) / 16f;
        float ax = x1 / 16f, bx = x2 / 16f, ay = y1 / 16f, by = y2 / 16f;
        // Counter-clockwise as seen from the north (-Z).
        vertex(consumer, matrix, bx, ay, zz, r, g, b, a);
        vertex(consumer, matrix, ax, ay, zz, r, g, b, a);
        vertex(consumer, matrix, ax, by, zz, r, g, b, a);
        vertex(consumer, matrix, bx, by, zz, r, g, b, a);
    }

    private static float u, v;

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, float x, float y, float z, float r, float g, float b, float a) {
        consumer.addVertex(matrix, x, y, z).setColor(r, g, b, a).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, -1);
    }
}
