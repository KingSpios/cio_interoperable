package com.cio.createinteroperable.embedded;

import com.cio.createinteroperable.Lang;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.IntFunction;

/**
 * The geometry of one size of Embedded block: how deep its walls are, where
 * its pins and lid are. The Embedded Connector ({@link #SMALL}) and the Large
 * Embedded Panel ({@link #LARGE}) differ only in this; the blocks, casing and
 * model wrapper are shared. Model pixels throughout, with the opening facing
 * south as in the artist's models; {@link EmbeddedConnector#rotate} turns them
 * to the block's facing.
 */
public final class EmbeddedLayout {
    /** A pin: its box, and where a wire meets it. */
    private record Pin(double[] box, Vec3 tip) {
    }

    /** Two pins on insulators, 8x8 px opening, 3 px back wall. */
    public static final EmbeddedLayout SMALL = new EmbeddedLayout(4, 3,
            new double[][] {{5, 4, 7, 7, 6, 9}, {9, 4, 11, 11, 6, 13}},
            new double[][] {{4, 4, 6, 8, 5, 10}, {8, 4, 10, 12, 5, 14}},
            new double[] {4, 4, 15, 12, 12, 16},
            id -> Lang.component(id == 0 ? "embedded_connector.node.a" : "embedded_connector.node.b"),
            // the top of the pin
            (id, box) -> new Vec3((box[0] + box[3]) / 2, box[4], (box[2] + box[5]) / 2));

    /** The walls the Large Panel's pins stand on, in node order (left = west, right = east). */
    private static final String[] SIDES = {"left", "right", "bottom", "top", "back"};
    /** The way each of those walls faces into the cavity. */
    private static final Direction[] INWARD = {Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN, Direction.SOUTH};
    /**
     * The Large Panel's twenty pins, four to a wall in node order, a to d as the model's
     * {@code <side>_pins_<letter>} elements. Each is a 2 px cube centred on the cavity
     * wall, one pixel of it in the cavity.
     */
    private static final double[][] LARGE_PINS = {
            {1, 10, 10, 3, 12, 12}, {1, 10, 6, 3, 12, 8}, {1, 4, 10, 3, 6, 12}, {1, 4, 6, 3, 6, 8},
            {13, 10, 6, 15, 12, 8}, {13, 10, 10, 15, 12, 12}, {13, 4, 6, 15, 6, 8}, {13, 4, 10, 15, 6, 12},
            {2, 1, 8, 4, 3, 10}, {5, 1, 8, 7, 3, 10}, {9, 1, 8, 11, 3, 10}, {12, 1, 8, 14, 3, 10},
            {2, 13, 8, 4, 15, 10}, {5, 13, 8, 7, 15, 10}, {9, 13, 8, 11, 15, 10}, {12, 13, 8, 14, 15, 10},
            {2, 7, 1, 4, 9, 3}, {5, 7, 1, 7, 9, 3}, {9, 7, 1, 11, 9, 3}, {12, 7, 1, 14, 9, 3},
    };

    /** 12x12 px opening, 2 px walls, 20 pins: "Left Pin A" to "Back Pin D". */
    public static final EmbeddedLayout LARGE = new EmbeddedLayout(2, 2, LARGE_PINS, new double[0][],
            new double[] {2, 2, 15, 14, 14, 16},
            id -> Lang.component("large_embedded_panel.node." + SIDES[id / 4], String.valueOf((char) ('A' + id % 4))),
            (id, box) -> {
                // the middle of the pin's face toward the cavity
                Direction in = INWARD[id / 4];
                return new Vec3((box[0] + box[3]) / 2 + in.getStepX(), (box[1] + box[4]) / 2 + in.getStepY(),
                        (box[2] + box[5]) / 2 + in.getStepZ());
            });

    private final int inset, backDepth;
    private final Pin[] pins;
    private final IntFunction<MutableComponent> labels;
    private final VoxelShape[] shapes = new VoxelShape[12];

    private EmbeddedLayout(int inset, int backDepth, double[][] pinBoxes, double[][] insulators, double[] lid,
                           IntFunction<MutableComponent> labels, TipFinder tip) {
        this.inset = inset;
        this.backDepth = backDepth;
        this.labels = labels;
        pins = new Pin[pinBoxes.length];
        for (int id = 0; id < pinBoxes.length; id++) {
            pins[id] = new Pin(pinBoxes[id], tip.tip(id, pinBoxes[id]));
        }
        for (Direction facing : Direction.values()) {
            VoxelShape shape = Shapes.join(Shapes.block(), Shapes.create(cavity(facing)), BooleanOp.ONLY_FIRST);
            for (double[] box : pinBoxes) {
                shape = Shapes.or(shape, Shapes.create(scale(EmbeddedConnector.rotate(box, facing))));
            }
            for (double[] box : insulators) {
                shape = Shapes.or(shape, Shapes.create(scale(EmbeddedConnector.rotate(box, facing))));
            }
            shapes[facing.get3DDataValue() * 2 + 1] = shape.optimize();
            // the closed lid, given a pixel of depth so it can be aimed at
            shapes[facing.get3DDataValue() * 2] = Shapes.or(shape, Shapes.create(scale(EmbeddedConnector.rotate(lid, facing)))).optimize();
        }
    }

    private interface TipFinder {
        Vec3 tip(int id, double[] box);
    }

    public int pinCount() {
        return pins.length;
    }

    public VoxelShape shape(BlockState state) {
        return shapes[state.getValue(EmbeddedConnector.FACING).get3DDataValue() * 2 + (state.getValue(EmbeddedConnector.OPEN) ? 1 : 0)];
    }

    /**
     * What stops light: the walls without the lid, open or shut. The back and the four sides are whole faces, so no
     * light comes through the wall the box is set in; the opening is only a ring, so the room's light still reaches
     * the inside (a shut lid counting as a whole face would leave the box unlit and drawn black).
     */
    public VoxelShape occlusionShape(BlockState state) {
        return shapes[state.getValue(EmbeddedConnector.FACING).get3DDataValue() * 2 + 1];
    }

    /** The hollow inside, in block units: from the back wall's face out to the opening. */
    public AABB cavity(Direction facing) {
        double lo = inset / 16.0, hi = 1 - lo;
        double[] min = {lo, lo, lo};
        double[] max = {hi, hi, hi};
        int axis = facing.getAxis().ordinal();
        boolean positive = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        min[axis] = positive ? backDepth / 16.0 : 0;
        max[axis] = positive ? 1 : 1 - backDepth / 16.0;
        return new AABB(min[0], min[1], min[2], max[0], max[1], max[2]);
    }

    /** Pin {@code id}'s box, model pixels turned to {@code facing} (still pixels). */
    public double[] pin(int id, Direction facing) {
        return EmbeddedConnector.rotate(pins[id].box(), facing);
    }

    /** Where a wire meets pin {@code id}, in block units. */
    public Vec3 node(int id, Direction facing) {
        return EmbeddedConnector.rotate(pins[id].tip(), facing).scale(1 / 16.0);
    }

    public MutableComponent label(int id) {
        return labels.apply(id);
    }

    private static AABB scale(double[] px) {
        return new AABB(px[0] / 16, px[1] / 16, px[2] / 16, px[3] / 16, px[4] / 16, px[5] / 16);
    }
}
