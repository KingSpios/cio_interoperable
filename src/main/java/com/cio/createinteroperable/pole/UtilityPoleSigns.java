package com.cio.createinteroperable.pole;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.Arrays;

/**
 * The street signs on a Utility Pole block, one per side at most, as one
 * immutable value (swapped whole, like {@link UtilityPoleLayout}, so the chunk
 * mesher and the renderer can read it from another thread). Sides are indexed
 * by {@link Direction#get2DDataValue()}.
 */
public final class UtilityPoleSigns {
    public static final UtilityPoleSigns EMPTY = new UtilityPoleSigns(new StreetSign[4]);

    private final StreetSign[] bySide;

    private UtilityPoleSigns(StreetSign[] bySide) {
        this.bySide = bySide;
    }

    @Nullable
    public StreetSign at(Direction side) {
        return side.getAxis().isHorizontal() ? bySide[side.get2DDataValue()] : null;
    }

    public UtilityPoleSigns with(Direction side, @Nullable StreetSign sign) {
        StreetSign[] copy = bySide.clone();
        copy[side.get2DDataValue()] = sign;
        return new UtilityPoleSigns(copy);
    }

    /** One bit per side holding a sign, as {@link UtilityPoleLayout#bit}. */
    public int sides() {
        int sides = 0;
        for (int i = 0; i < 4; i++) {
            if (bySide[i] != null) {
                sides |= 1 << i;
            }
        }
        return sides;
    }

    public boolean isEmpty() {
        return sides() == 0;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            StreetSign sign = at(side);
            if (sign != null) {
                tag.put(side.getSerializedName(), sign.save());
            }
        }
        return tag;
    }

    public static UtilityPoleSigns load(CompoundTag tag) {
        StreetSign[] bySide = new StreetSign[4];
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (tag.contains(side.getSerializedName())) {
                bySide[side.get2DDataValue()] = StreetSign.load(tag.getCompound(side.getSerializedName()));
            }
        }
        return new UtilityPoleSigns(bySide);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof UtilityPoleSigns other && Arrays.equals(bySide, other.bySide);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(bySide);
    }
}
