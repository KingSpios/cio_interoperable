package com.cio.createinteroperable.powerkit.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.powerkit.PowerKitSignalNub;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Draws a Power Kit's signal nub ({@link PowerKitSignalNub}), which the kit models
 * don't carry since it exists only with the ComputerCraft CEE Addon installed:
 * a 1 px cube in the addon's own data-connector texture. Called by both kit
 * renderers inside their facing transform (model space, NORTH-authored).
 */
public final class SignalNubRenderer {

    /** Registered only with the addon installed: its texture is the addon's. */
    @Nullable
    private static final PartialModel NUB = PowerKitSignalNub.present()
            ? PartialModel.of(CreateInteroperable.rl("block/power_kit/signal_nub")) : null;

    private SignalNubRenderer() {
    }

    /** Classloads the partial above before models bake; called from the kit renderers' init. */
    public static void init() {
    }

    /** Draws the nub for {@code box} (px, NORTH-authored); a no-op without the addon or a box. */
    public static void render(BlockState state, @Nullable double[] box, PoseStack ms, MultiBufferSource buffer, int light) {
        if (NUB == null || box == null) {
            return;
        }
        CachedBuffers.partial(NUB, state)
                .translate(box[0] / 16f, box[1] / 16f, box[2] / 16f)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutoutMipped()));
    }
}
