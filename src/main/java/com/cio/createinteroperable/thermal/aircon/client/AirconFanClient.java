package com.cio.createinteroperable.thermal.aircon.client;

import com.simibubi.create.foundation.sound.SoundScapes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

/**
 * Client-only: an HVAC motor's fan joins Create's kinetic soundscape exactly as an Encased Fan does from
 * {@code KineticBlockEntity#tickAudio}, at Create's pitch for its speed ({@code rpm / 256 + 0.45}, clamped to
 * 0.85..1), so a working unit sounds like Create's fans and blends with them instead of stacking another loop.
 * Only reached through {@code CatnipServices.PLATFORM.executeOnClientOnly}, so common classes never load it.
 */
public final class AirconFanClient {
    private AirconFanClient() {
    }

    public static void play(BlockPos pos, float rpm) {
        float pitch = Mth.clamp(Math.abs(rpm) / 256f + 0.45f, 0.85f, 1f);
        SoundScapes.play(SoundScapes.AmbienceGroup.KINETIC, pos, pitch);
    }
}
