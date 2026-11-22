package com.cio.createinteroperable.radio;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A set of antennas as the air measures them: each antenna's world position and, for an aimed
 * one (a dish), its beam axis; {@code null} for an omni antenna. The two lists line up one to
 * one. Immutable; the positions come from the {@link AirBackend}, which knows how the world maps
 * onto the air (moving sub-levels, say).
 */
public record Antennas(List<Vec3> positions, List<Vec3> axes) {

    public static final Antennas NONE = new Antennas(List.of(), List.of());

    public Antennas {
        if (positions.size() != axes.size()) {
            throw new IllegalArgumentException("one axis per antenna: " + positions.size() + " != " + axes.size());
        }
        positions = List.copyOf(positions);
        axes = Collections.unmodifiableList(new ArrayList<>(axes)); // omni antennas have null axes
    }

    /** One omni antenna at {@code at}. */
    public static Antennas omni(Vec3 at) {
        return new Antennas(List.of(at), Collections.singletonList(null));
    }

    public boolean isEmpty() {
        return positions.isEmpty();
    }

    public int size() {
        return positions.size();
    }

    /** These antennas, then {@code more}. */
    public Antennas plus(Antennas more) {
        if (more.isEmpty()) {
            return this;
        }
        List<Vec3> at = new ArrayList<>(positions);
        List<Vec3> aim = new ArrayList<>(axes);
        at.addAll(more.positions);
        aim.addAll(more.axes);
        return new Antennas(at, aim);
    }
}
