package com.cio.createinteroperable.trafficsignal;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Shared facts of the TPS Signal (Tpsley, {@link TpsleyBlock}): one block, a monitor housing on a pole with a
 * two-digit seven-segment display. It pairs with a CEE-wired Searchlight Signal right above or below it
 * ({@link TrainSignalBlockEntity#isTpsPaired()}); that signal's renderer ({@code client.TrainSignalRenderer}) lights
 * the digits, in {@link #DIGIT_RGB}, with a soft bloom and short god rays.
 *
 * <p>Geometry (model px, facing SOUTH): pole stubs x 7-9 / z 1-3 at y 0-2 and y 15-16 (meeting Searchsley's
 * pole above or below); housing x 1-15 / y 2-15 / z 0-3, its back on the block's back face so it touches a
 * Utility Pole's mounts (since 0.1.92), with a bezel frame z 3-4 round the window x 2-14 / y 4-13; visor
 * x 1-15 / y 14-15 / z 4-6. The glass is at z 3. Since 0.1.94 a white "TPS" sign (x 2-14 / y -4-0 / z 3.75-4.25,
 * 0.5 px thick, vanilla font, 6 texels per pixel) hangs on one chain link (y 0-2, z 4) under the housing: model
 * only, 4 px below the block, no collision. Inside the window a 1 px slate band, then the glass x 3-13 / y 5-12:
 * digit 1 at x 3-7, digit 2 at x 9-13, each 4 x 7 px, one texel per model pixel. Assets:
 * {@code CIO/z_working_assets/tpsley/make_tpsley.py}.</p>
 */
public final class Tpsley {
    /** The digits' colour: a warm orange LED. */
    public static final int[] DIGIT_RGB = {255, 138, 36};

    /** Which segments (bit 0 = a top, b upper right, c lower right, d bottom, e lower left, f upper left, bit 6 = g middle) each digit lights. */
    static final int[] DIGIT_MASKS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};

    private static final AABB[] BOXES = {
            box(7, 0, 1, 9, 2, 3),      // pole stub below (Searchsley's pole line)
            box(7, 15, 1, 9, 16, 3),    // pole stub above
            box(1, 2, 0, 15, 15, 4),    // housing and bezel
            box(1, 14, 4, 15, 15, 6),   // visor
    };
    private static final VoxelShape[][] SHAPES = Searchsley.shapes(BOXES);

    private Tpsley() {
    }

    private static AABB box(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16);
    }

    static VoxelShape shape(BlockState state) {
        return SHAPES[state.getValue(TrafficSignal.FACING).get2DDataValue()][state.getValue(TrafficSignal.TURN).ordinal()];
    }

    /** The segment mask of {@code value} on digit {@code index} (0 tens, 1 units); a leading zero stays dark. */
    public static int mask(int value, int index) {
        value = Math.max(0, Math.min(99, value));
        if (index == 0) {
            return value < 10 ? 0 : DIGIT_MASKS[value / 10];
        }
        return DIGIT_MASKS[value % 10];
    }
}
