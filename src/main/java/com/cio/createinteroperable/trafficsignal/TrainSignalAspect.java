package com.cio.createinteroperable.trafficsignal;

import com.cio.createinteroperable.trafficsignal.TrafficSignalBlockEntity.Mode;
import net.minecraft.nbt.CompoundTag;

/**
 * One aspect of a train signal: a name (what computers read and set it by), the redstone strengths
 * it answers to ({@link #min}..{@link #max}, both 0-15, or whole TPS 0-20 beside a TPS Signal monitor) and, per lens of its {@link TrainSignalHead},
 * what it does (off, on, blinking) and which of that lens's colours it shows.
 */
public final class TrainSignalAspect {
    public static final int MAX_NAME = 24;

    private String name;
    private int min;
    private int max;
    private final Mode[] lamps;
    /** Per lens: index into the head's colours for that lens. */
    private final int[] colours;
    /** The highest {@link #min} / {@link #max} can be: 15 (redstone) or 20 (whole TPS, the TPS Signal). */
    private final int limit;

    public TrainSignalAspect(String name, int min, int max, Mode[] lamps, int[] colours) {
        this(name, min, max, lamps, colours, 15);
    }

    public TrainSignalAspect(String name, int min, int max, Mode[] lamps, int[] colours, int limit) {
        this.limit = limit;
        this.name = cleanName(name);
        this.min = clamp(min);
        this.max = clamp(max);
        this.lamps = lamps.clone();
        this.colours = colours.clone();
    }

    private int clamp(int strength) {
        return Math.max(0, Math.min(limit, strength));
    }

    public static String cleanName(String name) {
        String clean = name == null ? "" : name.strip().replaceAll("[\\p{Cntrl}]", "");
        return clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME) : clean;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = cleanName(name);
    }

    public int min() {
        return min;
    }

    public int max() {
        return max;
    }

    public void setMin(int min) {
        this.min = clamp(min);
        if (this.max < this.min) {
            this.max = this.min;
        }
    }

    public void setMax(int max) {
        this.max = clamp(max);
        if (this.min > this.max) {
            this.min = this.max;
        }
    }

    public boolean matches(int strength) {
        return strength >= min && strength <= max;
    }

    public int lensCount() {
        return lamps.length;
    }

    public Mode lamp(int lens) {
        return lamps[lens];
    }

    public void setLamp(int lens, Mode mode) {
        lamps[lens] = mode;
    }

    /** Index of the colour lens {@code lens} shows, into the head's list for it. */
    public int colour(int lens) {
        return colours[lens];
    }

    public void setColour(int lens, int index) {
        colours[lens] = index;
    }

    public TrainSignalAspect copy() {
        return new TrainSignalAspect(name, min, max, lamps, colours, limit);
    }

    /** The lamp code ({@link TrainSignalHead}) at this moment. */
    public int code(boolean blinkOn) {
        int code = 0;
        for (int i = 0; i < lamps.length; i++) {
            if (lamps[i] == Mode.ON || (lamps[i] == Mode.BLINK && blinkOn)) {
                code = TrainSignalHead.withField(code, i, colours[i] + 1);
            }
        }
        return code;
    }

    /** Format of {@link #write}: 2 since 0.1.287 (Flaresley's lenses all share one colour list). */
    private static final int VERSION = 2;

    public CompoundTag write() {
        CompoundTag tag = new CompoundTag();
        tag.putByte("V", (byte) VERSION);
        tag.putString("Name", name);
        tag.putByte("Min", (byte) min);
        tag.putByte("Max", (byte) max);
        for (int i = 0; i < lamps.length; i++) {
            tag.putByte("L" + i, (byte) lamps[i].ordinal());
            tag.putByte("C" + i, (byte) colours[i]);
        }
        return tag;
    }

    /**
     * Reads an aspect for {@code head}. 0.1.284's Flaresley format kept its top colour in "Colour" (1-3);
     * before version 2 (0.1.285-0.1.286) Flaresley's upper, middle and lower lenses had one colour each,
     * so they come back as their classic yellow / red / yellow.
     */
    public static TrainSignalAspect read(CompoundTag tag, TrainSignalHead head, int limit) {
        int n = head.lensCount();
        Mode[] modes = new Mode[n];
        int[] colours = new int[n];
        for (int i = 0; i < n; i++) {
            int o = tag.getByte("L" + i);
            modes[i] = o >= 0 && o < Mode.values().length ? Mode.values()[o] : Mode.OFF;
            int c = tag.contains("C" + i) ? tag.getByte("C" + i) : (i == 0 && tag.contains("Colour") ? tag.getByte("Colour") - 1 : 0);
            if (head == TrainSignalHead.FLARESLEY && tag.getByte("V") < 2 && i > 0) {
                c = TrainSignalHead.Colours.FLARESLEY_CLASSIC[i];
            }
            colours[i] = c >= 0 && c < head.colours(i).length ? c : 0;
        }
        return new TrainSignalAspect(tag.getString("Name"), tag.getByte("Min"), tag.getByte("Max"), modes, colours, limit);
    }
}
