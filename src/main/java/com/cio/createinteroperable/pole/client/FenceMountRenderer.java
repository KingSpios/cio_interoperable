package com.cio.createinteroperable.pole.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.pole.UtilityPoleBlock;
import com.cio.createinteroperable.pole.UtilityPoleMounts;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * The Utility Pole's bracket, drawn by a device whose back is against a post that isn't a
 * pole: a fence, a wall or CEE's concrete pole, iron bars. The bracket reaches into the
 * post's space (it carries no pins, so it may: only parts with connection points must stay
 * in their own block); the post itself is the pole's middle. Telephones, Power Kits and the
 * Radio Telephone Interconnect call {@link #render} from their renderers.
 *
 * <p>Which bracket: the one the device hangs on on a pole (the tall one, or the square
 * fixture plate for those tagged {@code utility_pole_fixtures}). Which size: the post's tag,
 * {@code fence_mount_posts} (4 px, as a pole), {@code fence_mount_wide_posts} (8 px) or
 * {@code fence_mount_thin_posts} (2 px); the models are the pole's own parts redrawn for that
 * width at build time ({@code generateFenceMountModels}). A post must stand upright and show
 * its middle: a wall only with its post up, a concrete pole only on its Y axis.</p>
 */
public final class FenceMountRenderer {
    public static final TagKey<Block> POSTS = tag("fence_mount_posts");
    public static final TagKey<Block> WIDE_POSTS = tag("fence_mount_wide_posts");
    public static final TagKey<Block> THIN_POSTS = tag("fence_mount_thin_posts");

    private enum Post {
        FENCE, WIDE, THIN;

        final PartialModel block = PartialModel.of(CreateInteroperable.rl("block/fence_mount/block_" + name().toLowerCase(java.util.Locale.ROOT)));
        final PartialModel fixture = PartialModel.of(CreateInteroperable.rl("block/fence_mount/fixture_" + name().toLowerCase(java.util.Locale.ROOT)));
    }

    /** Far enough that a bracket doesn't vanish long before the device it holds. */
    public static final int VIEW_DISTANCE = 128;

    private FenceMountRenderer() {
    }

    /** Registers the bracket models before Flywheel bakes (client setup). */
    public static void init() {
        Post.values();
    }

    private static TagKey<Block> tag(String name) {
        return TagKey.create(Registries.BLOCK, CreateInteroperable.rl(name));
    }

    /**
     * Draws the bracket when the block behind {@code device} (on its {@code back} side) is a
     * post: in the post's space, its plate against the device. {@code ms} is at the device's
     * block origin, as a block entity renderer gets it.
     */
    public static void render(BlockEntity device, @Nullable Direction back, PoseStack ms, MultiBufferSource buffer) {
        Level level = device.getLevel();
        if (level == null || back == null || !back.getAxis().isHorizontal()) {
            return;
        }
        BlockPos at = device.getBlockPos().relative(back);
        Post post = postOf(level.getBlockState(at));
        if (post == null) {
            return;
        }
        BlockState state = device.getBlockState();
        PartialModel model = state.is(UtilityPoleMounts.Kind.FIXTURE.tag) ? post.fixture : post.block;
        // The pole's parts are drawn for a device on its south side: turn south to the device.
        float degrees = -back.getOpposite().toYRot();
        CachedBuffers.partial(model, state)
                .translate(back.getStepX(), 0, back.getStepZ())
                .rotateYCenteredDegrees(degrees)
                .light(LevelRenderer.getLightColor(level, at))
                .renderInto(ms, buffer.getBuffer(RenderType.cutout()));
    }

    /** The device's block and the one behind it, for a renderer's culling box. */
    public static AABB renderBox(BlockEntity device) {
        return new AABB(device.getBlockPos()).inflate(1);
    }

    @Nullable
    private static Post postOf(BlockState state) {
        if (state.getBlock() instanceof UtilityPoleBlock<?> || !upright(state)) {
            return null; // a Utility Pole draws its own brackets
        }
        if (state.is(THIN_POSTS)) {
            return Post.THIN;
        }
        if (state.is(WIDE_POSTS)) {
            return Post.WIDE;
        }
        return state.is(POSTS) ? Post.FENCE : null;
    }

    /** A wall shows its post only while {@code up}; a pole-like block stands only on its Y {@code axis}. */
    private static boolean upright(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals("up") && Boolean.FALSE.equals(state.getValue(property))) {
                return false;
            }
            if (property.getName().equals("axis") && state.getValue(property) != Direction.Axis.Y) {
                return false;
            }
        }
        return true;
    }
}
