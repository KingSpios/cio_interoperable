package com.cio.createinteroperable.thermal.thermostat.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import com.cio.createinteroperable.thermal.thermostat.ThermostatMapPacket;
import com.cio.createinteroperable.thermal.thermostat.ThermostatMapRequestPacket;

/**
 * The Thermostat's in-world leak overlay (switched on from its MAP tab): every place its zone's air gets out, drawn as
 * a red plate on the face it escapes through (open sky) or an orange box (where the room runs on past what a scan
 * follows, or a big space below). Keeps asking for a fresh plan every two seconds while on, so a hole that is closed
 * disappears; switches itself off after five minutes or when the player wanders off.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID, value = Dist.CLIENT)
public final class ThermostatLeakOverlayClient {
    private static final int REFRESH_TICKS = 40;
    private static final double RANGE = 64.0;
    private static final double PLATE = 0.06;
    private static long lastRequest;

    private ThermostatLeakOverlayClient() {
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        BlockPos pos = ThermostatMapClient.overlayPos();
        Minecraft mc = Minecraft.getInstance();
        if (pos == null || mc.level == null || mc.player == null) {
            return;
        }
        if (mc.player.position().distanceTo(Vec3.atCenterOf(pos)) > RANGE) {
            ThermostatMapClient.setOverlay(pos, false);
            return;
        }
        long now = mc.level.getGameTime();
        if (now - lastRequest >= REFRESH_TICKS || now < lastRequest) {
            lastRequest = now;
            PacketDistributor.sendToServer(new ThermostatMapRequestPacket(pos));
        }
    }

    @SubscribeEvent
    static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        List<ThermostatMapPacket.Leak> leaks = ThermostatMapClient.overlayLeaks();
        Minecraft mc = Minecraft.getInstance();
        if (leaks.isEmpty() || mc.level == null) {
            return;
        }
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        // A slow pulse so the marks read as a warning, not as part of the world.
        float pulse = 0.30f + 0.15f * (float) Math.sin((mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) * 0.15);
        VertexConsumer fill = buffers.getBuffer(RenderType.debugFilledBox());
        for (ThermostatMapPacket.Leak leak : leaks) {
            AABB box = box(leak);
            float g = leak.sky() ? 0.15f : 0.55f;
            LevelRenderer.addChainedFilledBoxVertices(pose, fill, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ,
                    1.0f, g, 0.1f, pulse);
        }
        buffers.endBatch(RenderType.debugFilledBox());
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        for (ThermostatMapPacket.Leak leak : leaks) {
            AABB box = box(leak);
            LevelRenderer.renderLineBox(pose, lines, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ,
                    1.0f, leak.sky() ? 0.2f : 0.6f, 0.1f, 1.0f);
        }
        buffers.endBatch(RenderType.lines());
        pose.popPose();
    }

    /** A thin plate on the face the air leaves through (the far cell's side toward the room), or the whole cell. */
    private static AABB box(ThermostatMapPacket.Leak leak) {
        BlockPos c = leak.cell();
        AABB cell = new AABB(c);
        if (leak.from() < 0 || leak.from() >= Direction.values().length) {
            return cell.deflate(0.02);
        }
        Direction toward = Direction.from3DDataValue(leak.from()).getOpposite(); // from the leak cell back to the room
        double x0 = cell.minX, y0 = cell.minY, z0 = cell.minZ, x1 = cell.maxX, y1 = cell.maxY, z1 = cell.maxZ;
        switch (toward) {
            case DOWN -> y1 = y0 + PLATE;
            case UP -> y0 = y1 - PLATE;
            case NORTH -> z1 = z0 + PLATE;
            case SOUTH -> z0 = z1 - PLATE;
            case WEST -> x1 = x0 + PLATE;
            case EAST -> x0 = x1 - PLATE;
        }
        return new AABB(x0, y0, z0, x1, y1, z1).inflate(0.002);
    }
}
