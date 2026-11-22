package com.cio.createinteroperable.trafficsignal.cee;

import net.minecraft.nbt.CompoundTag;

/**
 * One step of a Traffic Signal's phase program: what each lamp does (off, on, blinking) and for
 * how long, in seconds. An auxiliary signal ignores its own durations: it changes phase when its
 * controller does.
 */
public final class TrafficSignalPhase {
    public static final int MIN_SECONDS = 1;
    public static final int MAX_SECONDS = 600;

    /** Red, yellow, green, like {@link TrafficSignal#LAMP_BITS}. */
    private final TrafficSignalBlockEntity.Mode[] lamps;
    private int seconds;

    public TrafficSignalPhase(TrafficSignalBlockEntity.Mode red, TrafficSignalBlockEntity.Mode yellow,
                              TrafficSignalBlockEntity.Mode green, int seconds) {
        this.lamps = new TrafficSignalBlockEntity.Mode[]{red, yellow, green};
        this.seconds = clampSeconds(seconds);
    }

    public static int clampSeconds(int seconds) {
        return Math.max(MIN_SECONDS, Math.min(MAX_SECONDS, seconds));
    }

    public TrafficSignalBlockEntity.Mode lamp(int index) {
        return lamps[index];
    }

    public void setLamp(int index, TrafficSignalBlockEntity.Mode mode) {
        lamps[index] = mode;
    }

    public int seconds() {
        return seconds;
    }

    public void setSeconds(int seconds) {
        this.seconds = clampSeconds(seconds);
    }

    public TrafficSignalPhase copy() {
        return new TrafficSignalPhase(lamps[0], lamps[1], lamps[2], seconds);
    }

    /** The lamps lit at this moment ({@code blinkOn}: the shared blink is in its lit half). */
    public int mask(boolean blinkOn) {
        int mask = 0;
        for (int i = 0; i < 3; i++) {
            if (lamps[i] == TrafficSignalBlockEntity.Mode.ON || (lamps[i] == TrafficSignalBlockEntity.Mode.BLINK && blinkOn)) {
                mask |= TrafficSignal.LAMP_BITS[i];
            }
        }
        return mask;
    }

    public CompoundTag write() {
        CompoundTag tag = new CompoundTag();
        tag.putByte("R", (byte) lamps[0].ordinal());
        tag.putByte("Y", (byte) lamps[1].ordinal());
        tag.putByte("G", (byte) lamps[2].ordinal());
        tag.putInt("S", seconds);
        return tag;
    }

    public static TrafficSignalPhase read(CompoundTag tag) {
        return new TrafficSignalPhase(mode(tag.getByte("R")), mode(tag.getByte("Y")), mode(tag.getByte("G")), tag.getInt("S"));
    }

    private static TrafficSignalBlockEntity.Mode mode(int ordinal) {
        TrafficSignalBlockEntity.Mode[] modes = TrafficSignalBlockEntity.Mode.values();
        return ordinal >= 0 && ordinal < modes.length ? modes[ordinal] : TrafficSignalBlockEntity.Mode.OFF;
    }
}
