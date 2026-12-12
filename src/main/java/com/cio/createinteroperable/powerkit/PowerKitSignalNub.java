package com.cio.createinteroperable.powerkit;

import com.cio.createinteroperable.compat.Mods;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The Tier 2&ndash;4 Power Kits' signal nub: a 1&nbsp;px Electro Energetics
 * node, there only with the ComputerCraft CEE Addon installed, that takes the
 * addon's Peripheral Cable and makes the kit a peripheral of the computer at
 * the other end. It carries nothing electrically (no device component touches
 * it). Both kit families put it at the same spot under the body, right of the
 * intake nubs; the Power Grid kits get it as a CEE node through a mixin.
 *
 * <p>Positions are the nub's NORTH-authored model box (px), as the kit models
 * author everything else. Protocol-neutral, so both families share it.</p>
 */
public final class PowerKitSignalNub {
    private PowerKitSignalNub() {}

    /** CEE node id: clear of every power node (tier 4 uses 0&ndash;7) and below 32, which the addon reads as a rack bay. */
    public static final int NODE_ID = 16;

    /** Tier 2: under the body (y 2), right of the intake nubs. */
    public static final double[] TIER2_BOX = {12, 1, 2, 13, 2, 3};
    /** Tier 3: same spot; its body also starts at y 2. */
    public static final double[] TIER3_BOX = {12, 1, 2, 13, 2, 3};
    /** Tier 4: under its full-height body (y 1), right of the 2 px intake nubs. */
    public static final double[] TIER4_BOX = {13, 0, 2, 14, 1, 3};

    /** True when the addon is installed, so the nub exists. */
    public static boolean present() {
        return Mods.CC_CEE_ADDON.present();
    }

    /** The node centre (block units, NORTH-authored) for a nub box, or null for none. */
    @Nullable
    public static Vec3 centre(@Nullable double[] box) {
        if (box == null) {
            return null;
        }
        return new Vec3((box[0] + box[3]) / 32.0, (box[1] + box[4]) / 32.0, (box[2] + box[5]) / 32.0);
    }

    /** {@code shape} with the nub's box added while the nub exists, so the nub can be clicked. */
    public static VoxelShape withNub(VoxelShape shape, double[] box) {
        return present() ? Shapes.or(shape, Block.box(box[0], box[1], box[2], box[3], box[4], box[5])) : shape;
    }
}
