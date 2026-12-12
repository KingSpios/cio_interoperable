package com.cio.createinteroperable.pole;

import net.minecraft.util.StringRepresentable;

/**
 * Which piece of a pole column a Utility Pole block is. Derived from its
 * neighbours (see {@link UtilityPoleBlock#segmentAt}): no pole below is the
 * {@link #BASE} with its junction box, a pole above and below is a
 * {@link #MID}, and the uppermost block is the {@link #TOP}.
 */
public enum UtilityPoleSegment implements StringRepresentable {
    BASE("base"), MID("mid"), TOP("top");

    private final String name;

    UtilityPoleSegment(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
