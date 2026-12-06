package com.cio.createinteroperable.urbandecor.client;

import com.cio.createinteroperable.client.CIOClientUtil;
import com.simibubi.create.foundation.sound.SoundScapes;
import net.minecraft.core.BlockPos;

/**
 * Client-only half of {@link UrbanWashingMachineBlockEntity}: while a cycle runs
 * the drum sounds like a slowly turning Create shaft. It joins Create's own
 * kinetic soundscape exactly as a {@code KineticBlockEntity} does from its
 * {@code tickAudio}, at the pitch Create gives a slow shaft (its floor of 0.85;
 * Create maps speed to {@code speed / 256 + 0.45}, clamped to 0.85..1), so it
 * blends with nearby machines instead of stacking a second loop. Kept out of the
 * block entity so that common class never references a client-only type (see
 * {@link CIOClientUtil}); only ever reached through
 * {@code CatnipServices.PLATFORM.executeOnClientOnly}.
 */
public final class UrbanWasherClient {
    /** Create's pitch for a slow shaft (16 RPM and below). */
    private static final float SLOW_SHAFT_PITCH = 0.85F;

    private UrbanWasherClient() {
    }

    public static void tickAudio(BlockPos pos) {
        SoundScapes.play(SoundScapes.AmbienceGroup.KINETIC, pos, SLOW_SHAFT_PITCH);
    }
}
