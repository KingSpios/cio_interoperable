package com.cio.createinteroperable.telephone;

/**
 * A radio telephone's tuning: its band and its transmit level. The band is
 * {@code width} channels from {@code channel}; its first channel is the paging channel,
 * where idle phones listen and calls are set up, and a call moves to a free channel
 * in the band for its length (a width of 1: everything on the one channel). Channel and
 * level ranges are the ComputerCraft CEE Addon's own Radio Modem ones (checked in its
 * 1.0.0+314b2cb jar): channels 0&ndash;6000, level 0&ndash;32, where level 0 is silent
 * and every level adds 40 blocks of reach to an omni TX antenna. Nothing here needs the
 * addon, so the settings screen and its packet stay common.
 */
public record RadioTuning(int channel, int level, int width) {
    public static final int MIN_CHANNEL = 0;
    public static final int MAX_CHANNEL = 6000;
    public static final int MAX_LEVEL = 32;
    public static final int DEFAULT_LEVEL = 16;
    public static final int MAX_WIDTH = 32;

    public RadioTuning {
        channel = clampChannel(channel);
        level = clampLevel(level);
        width = clampWidth(channel, width);
    }

    public static int clampChannel(int channel) {
        return Math.max(MIN_CHANNEL, Math.min(MAX_CHANNEL, channel));
    }

    public static int clampLevel(int level) {
        return Math.max(0, Math.min(MAX_LEVEL, level));
    }

    /** 1 to {@link #MAX_WIDTH}, and never past channel 6000. */
    public static int clampWidth(int channel, int width) {
        return Math.max(1, Math.min(Math.min(MAX_WIDTH, width), MAX_CHANNEL - clampChannel(channel) + 1));
    }

    /** The band's last channel. */
    public int last() {
        return channel + width - 1;
    }

    /** Where the frequency dial points for {@code channel}: 0 is straight up, {@link #MAX_CHANNEL} 350 degrees clockwise. */
    public static float dialDegrees(int channel) {
        return 350f * clampChannel(channel) / MAX_CHANNEL;
    }

    /** The channel for a dial turned {@code degrees} clockwise from straight up (past 350, the nearer end). */
    public static int channelAt(float degrees) {
        float d = ((degrees % 360f) + 360f) % 360f;
        if (d > 350f) {
            d = d > 355f ? 0f : 350f;
        }
        return clampChannel(Math.round(d / 350f * MAX_CHANNEL));
    }
}
