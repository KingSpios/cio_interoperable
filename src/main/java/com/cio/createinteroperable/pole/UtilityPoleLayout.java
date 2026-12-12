package com.cio.createinteroperable.pole;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;

/**
 * What has been fitted to a Utility Pole block, as one immutable value (the
 * block entity swaps it whole, so the chunk mesher can read it from another
 * thread). Sides are indexed by {@link Direction#get2DDataValue()}.
 *
 * @param connectorPins MID: the connector pins on each side's connector mount, a 5-bit mask per side
 *                      (bit {@code n} = pin slot {@code n}, slot 0 at the top; 0 = no mount)
 * @param poleMounts    TOP: one bit per side holding a pole mount (a short cross-arm with its pin)
 * @param hangers       MID: one bit per side holding a hanging point, the wire node a hanging glass
 *                      insulator string hangs from (Electro Energetics only, see {@link UtilityPoleBlock#isHanger})
 * @param risers        any segment: one bit per side holding a built-in wire riser section (both grids,
 *                      see {@link UtilityPoleRisers}); whether it's the riser's base, middle or top comes
 *                      from the poles above and below
 * @param pinLadder     any segment: the pin ladder ({@link UtilityPolePinLadders}), 0 = none, else its axis
 *                      (1 = pins east-west, 2 = north-south) plus, from bit 2, which scaffolding put it on
 */
public record UtilityPoleLayout(int connectorPins, int poleMounts, int hangers, int risers, int pinLadder) {
    public static final UtilityPoleLayout EMPTY = new UtilityPoleLayout(0, 0, 0, 0, 0);
    /** A connector mount has five pin slots, top to bottom, each fitted on its own. */
    public static final int MAX_CONNECTOR_PINS = 5;
    private static final int PIN_MASK = (1 << MAX_CONNECTOR_PINS) - 1;

    public UtilityPoleLayout(int connectorPins, int poleMounts) {
        this(connectorPins, poleMounts, 0, 0, 0);
    }

    public boolean hasRiser(Direction side) {
        return (risers & bit(side)) != 0;
    }

    public UtilityPoleLayout withRiser(Direction side, boolean present) {
        return new UtilityPoleLayout(connectorPins, poleMounts, hangers, present ? risers | bit(side) : risers & ~bit(side), pinLadder);
    }

    public boolean hasRisers() {
        return risers != 0;
    }

    /** The axis the pin ladder's pins stick out along, or null without one. */
    @Nullable
    public Direction.Axis pinLadderAxis() {
        return switch (pinLadder & 3) {
            case 1 -> Direction.Axis.X;
            case 2 -> Direction.Axis.Z;
            default -> null;
        };
    }

    /** Whether the pin ladder holds {@code side} (one of the two sides its pins stick out of). */
    public boolean pinLadderOn(Direction side) {
        return side.getAxis() == pinLadderAxis();
    }

    /** A pin ladder along {@code axis} (null takes it off), put on with scaffolding number {@code item}. */
    public UtilityPoleLayout withPinLadder(@Nullable Direction.Axis axis, int item) {
        int value = axis == null ? 0 : (axis == Direction.Axis.X ? 1 : 2) | item << 2;
        return new UtilityPoleLayout(connectorPins, poleMounts, hangers, risers, value);
    }

    /** The pin slots fitted on {@code side}'s connector mount, bit {@code n} = slot {@code n} (0 = top). */
    public int connectorPinMask(Direction side) {
        return (connectorPins >> shift(side)) & PIN_MASK;
    }

    /** How many pins {@code side}'s connector mount carries. */
    public int connectorPinCount(Direction side) {
        return Integer.bitCount(connectorPinMask(side));
    }

    /** Whether {@code side} has a connector mount (at least one pin). */
    public boolean hasConnectorMount(Direction side) {
        return connectorPinMask(side) != 0;
    }

    public boolean hasConnectorPin(Direction side, int slot) {
        return (connectorPinMask(side) & (1 << slot)) != 0;
    }

    public UtilityPoleLayout withConnectorPin(Direction side, int slot, boolean present) {
        int bit = 1 << (slot + shift(side));
        return new UtilityPoleLayout(present ? connectorPins | bit : connectorPins & ~bit, poleMounts, hangers, risers, pinLadder);
    }

    public boolean hasPoleMount(Direction side) {
        return (poleMounts & bit(side)) != 0;
    }

    public UtilityPoleLayout withPoleMount(Direction side, boolean present) {
        return new UtilityPoleLayout(connectorPins, present ? poleMounts | bit(side) : poleMounts & ~bit(side), hangers, risers, pinLadder);
    }

    public boolean hasHanger(Direction side) {
        return (hangers & bit(side)) != 0;
    }

    public UtilityPoleLayout withHanger(Direction side, boolean present) {
        return new UtilityPoleLayout(connectorPins, poleMounts, present ? hangers | bit(side) : hangers & ~bit(side), risers, pinLadder);
    }

    public boolean hasHangers() {
        return hangers != 0;
    }

    /** One bit per side that holds a connector mount. */
    public int connectorMountSides() {
        int sides = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (hasConnectorMount(side)) {
                sides |= bit(side);
            }
        }
        return sides;
    }

    public boolean hasConnectorMounts() {
        return connectorPins != 0;
    }

    public boolean hasPoleMounts() {
        return poleMounts != 0;
    }

    /** The axis the pole mounts run along: whichever side got the first one decides it. */
    @Nullable
    public Direction.Axis poleMountAxis() {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (hasPoleMount(side)) {
                return side.getAxis();
            }
        }
        return null;
    }

    /** Everything fitted, in connectors: one per connector pin and one per pole mount. */
    public int connectorCount() {
        int count = Integer.bitCount(poleMounts);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            count += connectorPinCount(side);
        }
        return count;
    }

    /** The part of this layout a {@code segment} can carry: connector mounts and hanging points on a MID, pole mounts on a TOP, risers anywhere. */
    public UtilityPoleLayout keptBy(UtilityPoleSegment segment) {
        return new UtilityPoleLayout(segment == UtilityPoleSegment.MID ? connectorPins : 0,
                segment == UtilityPoleSegment.TOP ? poleMounts : 0,
                segment == UtilityPoleSegment.MID ? hangers : 0, risers, pinLadder);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("ConnectorPinMask", connectorPins);
        tag.putInt("PoleMounts", poleMounts);
        tag.putInt("Hangers", hangers);
        tag.putInt("Risers", risers);
        tag.putInt("PinLadder", pinLadder);
        return tag;
    }

    public static UtilityPoleLayout load(CompoundTag tag) {
        int pins;
        if (tag.contains("ConnectorPinMask")) {
            pins = tag.getInt("ConnectorPinMask") & (PIN_MASK * (1 | 1 << 5 | 1 << 10 | 1 << 15));
        } else {
            // Before 0.1.277: a pin count per side (3 bits), filled from the top slot down.
            int counts = tag.getInt("ConnectorPins");
            pins = 0;
            for (int i = 0; i < 4; i++) {
                int count = Math.min((counts >> (3 * i)) & 7, MAX_CONNECTOR_PINS);
                pins |= ((1 << count) - 1) << (MAX_CONNECTOR_PINS * i);
            }
        }
        return new UtilityPoleLayout(pins, tag.getInt("PoleMounts") & 15, tag.getInt("Hangers") & 15, tag.getInt("Risers") & 15, tag.getInt("PinLadder"));
    }

    public static int bit(Direction side) {
        return 1 << side.get2DDataValue();
    }

    private static int shift(Direction side) {
        return MAX_CONNECTOR_PINS * side.get2DDataValue();
    }
}
