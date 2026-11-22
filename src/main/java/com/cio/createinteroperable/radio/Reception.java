package com.cio.createinteroperable.radio;

import com.cio.createinteroperable.telephone.PhoneLineFilter;
import org.jetbrains.annotations.Nullable;

/**
 * How one listener hears one signal: how loud ({@code gain}, 0-1) and through how good a line
 * ({@code quality}, {@link PhoneLineFilter#FULL} or less). Every way a radio plays something
 * takes it as it is: voice through a {@link PhoneLineFilter} of that quality, sounds through the
 * matching client filter, a call's voice link at that quality. A signal heard a channel off
 * comes in quieter as well as worse.
 */
public record Reception(float gain, float quality) {

    /** How much quieter a signal heard a channel off is. */
    public static final float OFF_CHANNEL_GAIN = 0.75f;

    /** How {@code listener} hears a signal sent on {@code channel}; null when it doesn't. */
    @Nullable
    public static Reception of(RadioListener listener, int channel) {
        float quality = listener.selectivity().quality(listener.channel(), channel);
        if (quality <= 0f) {
            return null;
        }
        return new Reception(quality < PhoneLineFilter.FULL ? listener.gain() * OFF_CHANNEL_GAIN : listener.gain(), quality);
    }

    /** Worse than a clear line: heard a channel off. */
    public boolean poor() {
        return quality < PhoneLineFilter.FULL;
    }
}
