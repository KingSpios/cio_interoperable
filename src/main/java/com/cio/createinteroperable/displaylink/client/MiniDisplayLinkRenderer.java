package com.cio.createinteroperable.displaylink.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.block.state.BlockState;
import com.cio.createinteroperable.displaylink.MiniDisplayLinkBlockEntity;

/**
 * Draws the Mini Display Link's antenna, but only while the link is wired to a display, and its
 * mount when the block it is stuck to is one of the wall-mounted CEE meters (tag
 * {@code mini_display_link_mounts}). Their bodies sit 2 px inside their block at the sides, top and
 * bottom and 9 px back at the front, so on its own the link would float off them; the Utility
 * Pole's fixture plate, with its two arms cut to the gap, bridges it. The mount carries no pins, so
 * it may reach into the meter's block (the same exception as the fence-post brackets).
 */
public class MiniDisplayLinkRenderer extends SafeBlockEntityRenderer<MiniDisplayLinkBlockEntity> {
    public static final PartialModel ANTENNA =
            PartialModel.of(CreateInteroperable.rl("block/mini_display_link/antenna"));

    public static final PartialModel MOUNT_SIDE = PartialModel.of(CreateInteroperable.rl("block/mini_display_link/mount_2"));
    public static final PartialModel MOUNT_FRONT = PartialModel.of(CreateInteroperable.rl("block/mini_display_link/mount_9"));
    public static final TagKey<Block> MOUNTS = TagKey.create(Registries.BLOCK, CreateInteroperable.rl("mini_display_link_mounts"));

    /** Touch point so the partials register before Flywheel bakes them. */
    public static void init() {
    }

    public MiniDisplayLinkRenderer(BlockEntityRendererProvider.Context context) {
        super();
    }

    @Override
    protected void renderSafe(MiniDisplayLinkBlockEntity be, float partialTicks, PoseStack ms,
                              MultiBufferSource buffer, int light, int overlay) {
        BlockState state = be.getBlockState();
        Direction facing = state.getValue(DisplayLinkBlock.FACING);
        PartialModel mount = mountFor(be, facing);
        if (mount == null && !be.isLinked()) {
            return;
        }
        ms.pushPose();
        applyFacing(ms, facing);
        if (mount != null) {
            // The pole's fixture plate is modelled for a device on its south side, plate at z 15-16;
            // this stands it on the link's base (y -1 to 0), arms reaching down to the meter. The plate
            // is symmetric about its centre, so swapping y for z is a plain turn about X.
            ms.pushPose();
            ms.translate(0, -1, 1);
            ms.mulPose(Axis.XP.rotationDegrees(-90));
            CachedBuffers.partial(mount, state)
                    .light(light)
                    .renderInto(ms, buffer.getBuffer(RenderType.cutout()));
            ms.popPose();
        }
        if (be.isLinked()) {
            CachedBuffers.partial(ANTENNA, state)
                    .light(light)
                    .renderInto(ms, buffer.getBuffer(RenderType.cutout()));
        }
        ms.popPose();
    }

    /** The mount for the block this link is stuck to, or null when it needs none. */
    @Nullable
    private static PartialModel mountFor(MiniDisplayLinkBlockEntity be, Direction toLink) {
        Level level = be.getLevel();
        if (level == null) {
            return null;
        }
        BlockState served = level.getBlockState(be.getBlockPos().relative(toLink.getOpposite()));
        if (!served.is(MOUNTS)) {
            return null;
        }
        Direction front = null;
        for (Property<?> property : served.getProperties()) {
            if (property.getName().equals("facing") && served.getValue(property) instanceof Direction d) {
                front = d;
            }
        }
        if (front == null || toLink == front.getOpposite()) {
            return null; // the wall side sits flush
        }
        return toLink == front ? MOUNT_FRONT : MOUNT_SIDE;
    }

    @Override
    public AABB getRenderBoundingBox(MiniDisplayLinkBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(1);
    }

    /** The blockstate JSON's per-facing rotation (x, then y, about the block centre). */
    private static void applyFacing(PoseStack ms, Direction facing) {
        ms.translate(0.5, 0.5, 0.5);
        switch (facing) {
            case UP -> { }
            case DOWN -> ms.mulPose(Axis.XP.rotationDegrees(180));
            case NORTH -> ms.mulPose(Axis.XP.rotationDegrees(-90));
            case SOUTH -> {
                ms.mulPose(Axis.YP.rotationDegrees(-180));
                ms.mulPose(Axis.XP.rotationDegrees(-90));
            }
            case EAST -> {
                ms.mulPose(Axis.YP.rotationDegrees(-90));
                ms.mulPose(Axis.XP.rotationDegrees(-90));
            }
            case WEST -> {
                ms.mulPose(Axis.YP.rotationDegrees(-270));
                ms.mulPose(Axis.XP.rotationDegrees(-90));
            }
        }
        ms.translate(-0.5, -0.5, -0.5);
    }
}
