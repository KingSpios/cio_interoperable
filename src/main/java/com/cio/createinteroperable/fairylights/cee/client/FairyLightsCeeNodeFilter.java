package com.cio.createinteroperable.fairylights.cee.client;

import com.cio.createinteroperable.fairylights.FairyLightsNodesPacket;
import com.george_vi.electroenergetics.CEEPartialModels;
import com.george_vi.electroenergetics.client.ClientNodeData;
import com.george_vi.electroenergetics.client.WireRenderer;
import com.george_vi.electroenergetics.content.wire_spool.WireSpoolItem;
import com.george_vi.electroenergetics.simulation.infrastructure.detached_nodes.DetachedNodeHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Client: Fairy Lights string-end nodes among Electro Energetics' detached nodes. Electro
 * Energetics never draws them itself (its wire tie is 4 px); CIO draws them at 1 px
 * ({@link #NODE_SCALE}) and lets them be picked with a 2 px box ({@link #PICK_SIZE}), both only
 * while an Electro Energetics wire spool is in either hand.
 */
public final class FairyLightsCeeNodeFilter {
    /** Electro Energetics' wire tie is 4 px; string-end nodes are 1 px. */
    private static final float NODE_SCALE = 0.25f;
    /** Pick box of a string-end node: 2 px, so L and N (2 px apart, centre to centre) never overlap. */
    public static final double PICK_SIZE = 2 / 16.0;

    /** Positions of string-end nodes handed to the current pick, by identity (see the pick mixin). */
    private static final Set<Vec3> PICKING = Collections.newSetFromMap(new IdentityHashMap<>());

    private FairyLightsCeeNodeFilter() {
    }

    private static boolean isStringEnd(ClientNodeData data) {
        return DetachedNodeHelper.isDetached(data.node) && FairyLightsNodesPacket.isStringEnd(data.node.id());
    }

    /** What Electro Energetics' detached-node renderer draws: everything but string ends. */
    public static Collection<?> forRender(Map<?, ?> map) {
        if (map != WireRenderer.NODE_DATA) {
            return map.values();
        }
        List<ClientNodeData> shown = new ArrayList<>(WireRenderer.NODE_DATA.size());
        for (ClientNodeData data : WireRenderer.NODE_DATA.values()) {
            if (!isStringEnd(data)) {
                shown.add(data);
            }
        }
        return shown;
    }

    /** What Electro Energetics' node pick looks at: string ends only with a spool in hand. */
    public static Collection<?> forPick(Map<?, ?> map) {
        PICKING.clear();
        if (map != WireRenderer.NODE_DATA) {
            return map.values();
        }
        boolean spool = holdingSpool();
        List<ClientNodeData> shown = new ArrayList<>(WireRenderer.NODE_DATA.size());
        for (ClientNodeData data : WireRenderer.NODE_DATA.values()) {
            if (!isStringEnd(data)) {
                shown.add(data);
            } else if (spool) {
                shown.add(data);
                if (data.position != null) {
                    PICKING.add(data.position);
                }
            }
        }
        return shown;
    }

    /** The pick box edge for a node at {@code pos}: {@link #PICK_SIZE} for string ends, else Electro Energetics' own. */
    public static double pickSize(Vec3 pos, double size) {
        return PICKING.contains(pos) ? PICK_SIZE : size;
    }

    /** Draws the string-end nodes, 1 px each, while a spool is in hand. */
    public static void render(ClientLevel level, PoseStack pose, MultiBufferSource buffer, Camera camera) {
        if (!holdingSpool()) {
            return;
        }
        float partial = AnimationTickHolder.getPartialTicks();
        pose.pushPose();
        pose.translate(-camera.getPosition().x(), -camera.getPosition().y(), -camera.getPosition().z());
        for (ClientNodeData data : WireRenderer.NODE_DATA.values()) {
            if (!isStringEnd(data)) {
                continue;
            }
            Vec3 pos = data.getPos(partial);
            if (pos != null) {
                CachedBuffers.partial(CEEPartialModels.WIRE_TIE, Blocks.ANDESITE.defaultBlockState())
                        .translate(pos)
                        .scale(NODE_SCALE)
                        .light(LevelRenderer.getLightColor(level, BlockPos.containing(pos)))
                        .renderInto(pose, buffer.getBuffer(RenderType.cutout()));
            }
        }
        pose.popPose();
    }

    private static boolean holdingSpool() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && (player.getMainHandItem().getItem() instanceof WireSpoolItem
                || player.getOffhandItem().getItem() instanceof WireSpoolItem);
    }
}
