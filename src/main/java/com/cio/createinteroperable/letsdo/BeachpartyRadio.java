package com.cio.createinteroperable.letsdo;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What CIO adds to Let's Do Beachparty's Radio, shared by its server and client halves
 * (needs no optional mod): the two pins on its back (antenna in, speaker out) and the text
 * its visor shows.
 *
 * <p>Geometry is in model pixels with the radio facing north, as its own model is: the body
 * is [2,0,5]-[14,8,11], the front (north, z 5) carries the grey visor at x 4-12, y 4-6, and
 * the pins stick 2 px out of the back (z 11-13): the antenna pin in the middle, the speaker
 * pin 3 px east of it. The blockstate turns the model by FACING (north 0, east 90, south 180,
 * west 270), and so does everything here.</p>
 */
public final class BeachpartyRadio {

    /** CEE node id of the antenna pin (a CEE wire to RX antennas). */
    public static final int ANTENNA_NODE = 0;
    /** CEE node id of the speaker pin (a CEE wire to speakers that play what the radio plays). */
    public static final int SPEAKER_NODE = 1;
    /** Both pins' ids. */
    public static final int[] NODES = {ANTENNA_NODE, SPEAKER_NODE};
    /** A pin: a 1 x 1 px rod, 2 px long, out of the back; the antenna pin's x, the speaker pin 3 px east. */
    public static final float PIN_X0 = 7.5f, PIN_X1 = 8.5f, PIN_Y0 = 3.5f, PIN_Y1 = 4.5f, PIN_Z0 = 11f, PIN_Z1 = 13f;
    public static final float SPEAKER_PIN_SHIFT = 3f;
    /** The visor on the front face. */
    public static final float VISOR_X0 = 4f, VISOR_X1 = 12f, VISOR_Y0 = 4f, VISOR_Y1 = 6f, FRONT_Z = 5f;

    private BeachpartyRadio() {
    }

    /**
     * The radio's block entity, as CIO extends it: the frequency on its visor and the label of
     * the station heard (empty when none; shown on the tuning screen, never instead of the
     * frequency), set on the server and sent to clients with the block entity.
     */
    public interface Display {
        String cio$radioDisplay();

        String cio$radioStation();

        void cio$setRadioDisplay(String frequency, String station);
    }

    /** The pin's x offset from the antenna pin's, in model pixels. */
    public static float pinShift(int node) {
        return node == SPEAKER_NODE ? SPEAKER_PIN_SHIFT : 0f;
    }

    /** The blockstate's yaw for the radio's FACING. */
    public static int angle(BlockState state) {
        if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return 0;
        }
        Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    /** Where pin {@code node}'s wire attaches: the pin's tip, in block units, turned with the model. */
    public static Vec3 pinNode(BlockState state, int node) {
        float shift = pinShift(node);
        return turn(new Vec3((PIN_X0 + PIN_X1 + 2 * shift) / 32, (PIN_Y0 + PIN_Y1) / 32, (PIN_Z1 - 0.5f) / 16), angle(state));
    }

    /** Pin {@code node}'s box in block units, turned with the model: part of the radio's shape, so it can be clicked. */
    public static AABB pinBox(BlockState state, int node) {
        int angle = angle(state);
        float shift = pinShift(node);
        return new AABB(turn(new Vec3((PIN_X0 + shift) / 16, PIN_Y0 / 16, PIN_Z0 / 16), angle),
                turn(new Vec3((PIN_X1 + shift) / 16, PIN_Y1 / 16, PIN_Z1 / 16), angle));
    }

    /** {@code point} (block units, facing north) turned clockwise from above by {@code angle}, as a blockstate y does. */
    public static Vec3 turn(Vec3 point, int angle) {
        double x = point.x, z = point.z;
        for (int i = 0; i < (angle / 90) % 4; i++) {
            double nx = 1 - z;
            z = x;
            x = nx;
        }
        return new Vec3(x, point.y, z);
    }
}
