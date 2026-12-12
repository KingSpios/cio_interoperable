package com.cio.createinteroperable.radio;

import net.minecraft.core.BlockPos;

import java.util.EnumSet;
import java.util.Set;

/**
 * Something listening to the air, as its {@link RadioDeviceSource} reports it at a scan: where
 * it is (and where what it hears comes out), the channel it is on and how selective it is, how
 * loud it plays, the antennas it hears through, and what it takes.
 *
 * @param deafTo        phones it never hears (a Radio Telephone's own call)
 * @param accepts       what it plays (see {@link ContentKind})
 * @param alwaysSpeaker a speaker whenever it is on, even with nothing heard (a radio receiver's
 *                      hiss); otherwise only while it hears something
 * @param source        who reported it, told when it is retuned or gone
 */
public record RadioListener(RadioPlace place, int channel, Selectivity selectivity, float gain, Antennas rx,
                            Set<BlockPos> deafTo, Set<ContentKind> accepts, boolean alwaysSpeaker,
                            RadioDeviceSource source) {

    public RadioListener {
        deafTo = Set.copyOf(deafTo);
        accepts = Set.copyOf(accepts);
    }

    /** Takes everything. */
    public static Set<ContentKind> everything() {
        return EnumSet.allOf(ContentKind.class);
    }

    /** Takes everything but {@code kind}. */
    public static Set<ContentKind> allBut(ContentKind kind) {
        return EnumSet.complementOf(EnumSet.of(kind));
    }

    public boolean accepts(ContentKind kind) {
        return accepts.contains(kind);
    }
}
