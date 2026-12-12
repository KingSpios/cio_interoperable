package com.cio.createinteroperable.pole;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where wires attach to a Utility Pole and its extended arms, and the ids
 * those attach points carry. Every point lies inside its own block. The ids
 * never move between pins, so a wire stays on its pin while others are added
 * or taken off, and a segment change (which swaps the whole id range) drops
 * the wires of pins that no longer exist instead of moving them.
 *
 * <ul>
 *   <li>BASE: {@code 0..7}, the junction box's nubs, {@code 2 * level + (0 left, 1 right)}, level
 *   0 at the bottom: the line in, below the fuse, above the fuse, the line out
 *   ({@link #baseNub}).</li>
 *   <li>MID: {@code 10 + 10 * side + pin}, pin 0 being the top one of a connector mount.</li>
 *   <li>TOP: {@code 100 + side}, a pole mount's one pin.</li>
 *   <li>MID: {@code 200 + side}, a hanging point (Electro Energetics' hanging glass insulators
 *   hang from it); never a Power Grid terminal.</li>
 *   <li>Extended arm: {@code 0..2}, nearest the pole first.</li>
 * </ul>
 * ({@code side} is {@link Direction#get2DDataValue()}.)
 *
 * <p>Power Grid numbers a block's terminals {@code 0..n-1} instead, so a pole
 * gives each id a fixed place in {@link #POLE_IDS} ({@link #poleTerminal}), and
 * every pin a click box ({@link #poleBox}, {@link #armBox}) around its groove,
 * a little larger than the pin itself so a click on any of its faces lands
 * inside (Power Grid's terminal test excludes a box's far faces).</p>
 */
public final class UtilityPoleNodes {
    public static final int BASE_LEFT = 0;
    public static final int BASE_RIGHT = 1;
    /** The junction box's nubs: four levels of a left and a right one. */
    public static final int BASE_NUBS = 8;
    private static final int CONNECTOR_PINS = 10;
    private static final int POLE_MOUNTS = 100;
    private static final int HANGERS = 200;

    // Attach points in 1/16 voxels, in the frame each part is drawn in.
    /** BASE, junction box opening south: its nubs' heights, bottom to top, and their left and right centres. */
    private static final double[] NUB_Y = {3.5, 6.5, 9.5, 13.5};
    private static final double[] NUB_X = {7.3, 8.7};
    private static final double NUB_Z = 8.5;
    /** MID, south face: the groove between each pin's two insulators, pin 0 at the top. */
    private static final double[] CONNECTOR_PIN_Y = {14, 11, 8, 5, 2};
    private static final double CONNECTOR_PIN_Z = 13.4;
    /** MID, south face: a hanging point, a hair out from the post's face (z 10) so the string hangs on the wood. */
    private static final Vec3 HANGER = px(8, 12, 10.05);
    /** TOP, pole mount pointing east: the groove of its pin. */
    private static final Vec3 POLE_MOUNT_PIN = px(14, 13.4, 8);
    /** Extended arm pointing east: its pins' grooves, nearest the pole first. */
    private static final double[] EXTENDED_ARM_PIN_X = {2, 6, 10};

    // Click boxes, same frames. A connector pin's starts clear of its mount's face (z 12),
    // so a click on the bare mount doesn't pick a pin that isn't there.
    // A nub's box is its own 1 px cube (Power Grid draws it as the terminal's outline, adding its own 0.1 px).
    private static final double[][] NUB_BOX_X = {{6.8, 7.8}, {8.2, 9.2}};
    private static final AABB POLE_MOUNT_PIN_BOX = pxBox(12.5, 11.9, 6.5, 15.5, 15.5, 9.5);

    /** Every pole node id, in Power Grid terminal order: the nubs, then each side's connector pins, then the pole mounts. */
    public static final int[] POLE_IDS;

    // The same points turned to every side, indexed by get2DDataValue().
    private static final Vec3[][] NUBS_AT = new Vec3[4][];
    private static final Vec3[][] CONNECTOR_PINS_AT = new Vec3[4][UtilityPoleLayout.MAX_CONNECTOR_PINS];
    private static final Vec3[] POLE_MOUNT_PIN_AT = new Vec3[4];
    private static final Vec3[] HANGER_AT = new Vec3[4];
    private static final Vec3[][] EXTENDED_ARM_PINS_AT = new Vec3[4][UtilityPoleArmBlock.MAX_PINS];
    private static final AABB[][] NUB_BOXES_AT = new AABB[4][];
    private static final AABB[][] CONNECTOR_PIN_BOXES_AT = new AABB[4][UtilityPoleLayout.MAX_CONNECTOR_PINS];
    private static final AABB[] POLE_MOUNT_PIN_BOX_AT = new AABB[4];
    private static final AABB[][] EXTENDED_ARM_PIN_BOXES_AT = new AABB[4][UtilityPoleArmBlock.MAX_PINS];

    static {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int i = side.get2DDataValue();
            NUBS_AT[i] = new Vec3[BASE_NUBS];
            NUB_BOXES_AT[i] = new AABB[BASE_NUBS];
            for (int id = 0; id < BASE_NUBS; id++) {
                double y = NUB_Y[id / 2];
                double[] x = NUB_BOX_X[id % 2];
                NUBS_AT[i][id] = turn(px(NUB_X[id % 2], y, NUB_Z), Direction.SOUTH, side);
                NUB_BOXES_AT[i][id] = turn(pxBox(x[0], y - 0.5, 8, x[1], y + 0.5, 9), Direction.SOUTH, side);
            }
            for (int pin = 0; pin < UtilityPoleLayout.MAX_CONNECTOR_PINS; pin++) {
                double y = CONNECTOR_PIN_Y[pin];
                CONNECTOR_PINS_AT[i][pin] = turn(px(8, y, CONNECTOR_PIN_Z), Direction.SOUTH, side);
                CONNECTOR_PIN_BOXES_AT[i][pin] = turn(pxBox(6.5, y - 1.5, 12.4, 9.5, y + 1.5, 15.5), Direction.SOUTH, side);
            }
            POLE_MOUNT_PIN_AT[i] = turn(POLE_MOUNT_PIN, Direction.EAST, side);
            HANGER_AT[i] = turn(HANGER, Direction.SOUTH, side);
            POLE_MOUNT_PIN_BOX_AT[i] = turn(POLE_MOUNT_PIN_BOX, Direction.EAST, side);
            for (int pin = 0; pin < UtilityPoleArmBlock.MAX_PINS; pin++) {
                double x = EXTENDED_ARM_PIN_X[pin];
                EXTENDED_ARM_PINS_AT[i][pin] = turn(px(x, 13.4, 8), Direction.EAST, side);
                EXTENDED_ARM_PIN_BOXES_AT[i][pin] = turn(pxBox(x - 1.5, 11.9, 6.5, x + 1.5, 15.5, 9.5), Direction.EAST, side);
            }
        }
        // The junction box's first two nubs keep the places they had before it grew six more.
        int[] ids = new int[BASE_NUBS + 4 * UtilityPoleLayout.MAX_CONNECTOR_PINS + 4];
        int n = 0;
        ids[n++] = BASE_LEFT;
        ids[n++] = BASE_RIGHT;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (int pin = 0; pin < UtilityPoleLayout.MAX_CONNECTOR_PINS; pin++) {
                ids[n++] = connectorPin(side, pin);
            }
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            ids[n++] = poleMount(side);
        }
        for (int id = 2; id < BASE_NUBS; id++) {
            ids[n++] = id;
        }
        POLE_IDS = ids;
    }

    /**
     * The connector pin slot a click {@code yInBlock} (0..1) up a MID's side belongs to: the
     * slot whose pin is nearest, or among {@code allowed} slots (a mask) the nearest of those;
     * -1 when {@code allowed} is empty.
     */
    public static int connectorSlotAt(double yInBlock, int allowed) {
        double y = yInBlock * 16;
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int slot = 0; slot < UtilityPoleLayout.MAX_CONNECTOR_PINS; slot++) {
            double distance = Math.abs(CONNECTOR_PIN_Y[slot] - y);
            if ((allowed & (1 << slot)) != 0 && distance < bestDistance) {
                best = slot;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Where node {@code id} sits in {@link #POLE_IDS}, or -1. */
    public static int poleTerminal(int id) {
        for (int terminal = 0; terminal < POLE_IDS.length; terminal++) {
            if (POLE_IDS[terminal] == id) {
                return terminal;
            }
        }
        return -1;
    }

    private UtilityPoleNodes() {
    }

    /** The junction box nub at {@code level} (0 bottom .. 3 top) on the left or right. */
    public static int baseNub(int level, boolean right) {
        return 2 * level + (right ? 1 : 0);
    }

    public static int connectorPin(Direction side, int pin) {
        return CONNECTOR_PINS + 10 * side.get2DDataValue() + pin;
    }

    public static int poleMount(Direction side) {
        return POLE_MOUNTS + side.get2DDataValue();
    }

    public static int hanger(Direction side) {
        return HANGERS + side.get2DDataValue();
    }

    public static boolean isHanger(int id) {
        return id >= HANGERS && id < HANGERS + 4;
    }

    /** Every attach point a pole block in this {@code segment} has, by id. */
    public static Map<Integer, Vec3> pole(UtilityPoleSegment segment, Direction facing, UtilityPoleLayout layout) {
        Map<Integer, Vec3> nodes = new LinkedHashMap<>();
        switch (segment) {
            case BASE -> {
                for (int id = 0; id < BASE_NUBS; id++) {
                    nodes.put(id, NUBS_AT[facing.get2DDataValue()][id]);
                }
            }
            case MID -> {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    for (int pin = 0; pin < UtilityPoleLayout.MAX_CONNECTOR_PINS; pin++) {
                        if (layout.hasConnectorPin(side, pin)) {
                            nodes.put(connectorPin(side, pin), CONNECTOR_PINS_AT[side.get2DDataValue()][pin]);
                        }
                    }
                    if (layout.hasHanger(side)) {
                        nodes.put(hanger(side), HANGER_AT[side.get2DDataValue()]);
                    }
                }
            }
            case TOP -> {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (layout.hasPoleMount(side)) {
                        nodes.put(poleMount(side), POLE_MOUNT_PIN_AT[side.get2DDataValue()]);
                    }
                }
            }
        }
        return nodes;
    }

    /** The attach point {@code id}, or null when this pole block has no such pin. */
    @Nullable
    public static Vec3 pole(UtilityPoleSegment segment, Direction facing, UtilityPoleLayout layout, int id) {
        switch (segment) {
            case BASE -> {
                return id >= 0 && id < BASE_NUBS ? NUBS_AT[facing.get2DDataValue()][id] : null;
            }
            case MID -> {
                if (isHanger(id)) {
                    return layout.hasHanger(Direction.from2DDataValue(id - HANGERS)) ? HANGER_AT[id - HANGERS] : null;
                }
                int offset = id - CONNECTOR_PINS;
                if (offset < 0 || offset >= 40 || offset % 10 >= UtilityPoleLayout.MAX_CONNECTOR_PINS) {
                    return null;
                }
                Direction side = Direction.from2DDataValue(offset / 10);
                return layout.hasConnectorPin(side, offset % 10) ? CONNECTOR_PINS_AT[offset / 10][offset % 10] : null;
            }
            case TOP -> {
                int offset = id - POLE_MOUNTS;
                return offset >= 0 && offset < 4 && layout.hasPoleMount(Direction.from2DDataValue(offset))
                        ? POLE_MOUNT_PIN_AT[offset] : null;
            }
        }
        return null;
    }

    /** Every attach point of an extended arm pointing {@code facing} with {@code pins} pins. */
    public static Map<Integer, Vec3> arm(Direction facing, int pins) {
        Map<Integer, Vec3> nodes = new LinkedHashMap<>();
        for (int pin = 0; pin < pins; pin++) {
            nodes.put(pin, EXTENDED_ARM_PINS_AT[facing.get2DDataValue()][pin]);
        }
        return nodes;
    }

    @Nullable
    public static Vec3 arm(Direction facing, int pins, int id) {
        return id >= 0 && id < pins ? EXTENDED_ARM_PINS_AT[facing.get2DDataValue()][id] : null;
    }

    /** The click box (block units) of pin {@code id}, or null when this pole block has no such pin (or it's a hanging point). */
    @Nullable
    public static AABB poleBox(UtilityPoleSegment segment, Direction facing, UtilityPoleLayout layout, int id) {
        if (isHanger(id) || pole(segment, facing, layout, id) == null) {
            return null;
        }
        return switch (segment) {
            case BASE -> NUB_BOXES_AT[facing.get2DDataValue()][id];
            case MID -> CONNECTOR_PIN_BOXES_AT[(id - CONNECTOR_PINS) / 10][(id - CONNECTOR_PINS) % 10];
            case TOP -> POLE_MOUNT_PIN_BOX_AT[id - POLE_MOUNTS];
        };
    }

    @Nullable
    public static AABB armBox(Direction facing, int pins, int id) {
        return id >= 0 && id < pins ? EXTENDED_ARM_PIN_BOXES_AT[facing.get2DDataValue()][id] : null;
    }

    /** Clockwise quarter turns, in degrees, that carry a part drawn facing {@code drawn} round to {@code target}. */
    public static int degrees(Direction drawn, Direction target) {
        return ((int) (target.toYRot() - drawn.toYRot()) % 360 + 360) % 360;
    }

    /** Turns {@code point} (block units) about the block's centre line the way a blockstate "y" rotation turns a model. */
    public static Vec3 turn(Vec3 point, Direction drawn, Direction target) {
        double dx = point.x - 0.5, dz = point.z - 0.5;
        return switch (degrees(drawn, target)) {
            case 90 -> new Vec3(0.5 - dz, point.y, 0.5 + dx);
            case 180 -> new Vec3(0.5 - dx, point.y, 0.5 - dz);
            case 270 -> new Vec3(0.5 + dz, point.y, 0.5 - dx);
            default -> point;
        };
    }

    private static AABB turn(AABB box, Direction drawn, Direction target) {
        return new AABB(turn(new Vec3(box.minX, box.minY, box.minZ), drawn, target),
                turn(new Vec3(box.maxX, box.maxY, box.maxZ), drawn, target));
    }

    private static AABB pxBox(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16);
    }

    private static Vec3 px(double x, double y, double z) {
        return new Vec3(x / 16, y / 16, z / 16);
    }
}
