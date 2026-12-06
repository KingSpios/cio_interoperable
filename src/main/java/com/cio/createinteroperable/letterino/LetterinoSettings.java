package com.cio.createinteroperable.letterino;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;

import java.util.Objects;

/**
 * What a panel of Letterinos shows: text, colour, font, how it glows, how the letters are sized, what
 * happens when the text is too long, what the backing is and whether the panel's length is locked.
 * Pure data (no mod types), saved as NBT and sent whole in one packet; every block of a panel holds a
 * copy, the panel's leftmost block is the master ({@link LetterinoPanels}).
 */
public final class LetterinoSettings {
    public static final int MAX_TEXT = 96;
    public static final int MAX_SIZE = 3;

    /** How the letters glow while powered. */
    public enum Mode { STEADY, BLINK, WAVE }

    /** What the letters are fitted to when the text is longer than the sign. */
    public enum Overflow { SHRINK, SCROLL }

    /** When the sign may be lit: always, only at night, only by day, or never. */
    public enum Switch {
        ON, NIGHT, DAY, OFF;

        /** Whether the sign may light now, given the time of day. */
        public boolean allows(boolean night) {
            return switch (this) {
                case ON -> true;
                case NIGHT -> night;
                case DAY -> !night;
                case OFF -> false;
            };
        }
    }

    /** Where the text sits when it is shorter than the sign. */
    public enum Align { LEFT, CENTER, RIGHT }

    /** The backing behind the letters. */
    public enum Background { TRANSPARENT, PLANKS, WOOL, IRON }

    /**
     * How the letters are sized: BLOCK ("block perfect") gives every letter its own square of blocks;
     * AUTO treats the panel as one surface and fits the whole line into it ({@link LetterinoFlow}).
     */
    public enum Fit { BLOCK, AUTO }

    /** Neon colours in {@link DyeColor} order (black is a dim steel: black would not glow). */
    public static final int[] PALETTE = {
            0xFFFFFF, 0xFF8A1F, 0xFF2EE6, 0x3FB8FF, 0xFFE81F, 0x7CFF2E, 0xFF7AC0, 0xAAAAAA,
            0xD6D6D6, 0x20F0F0, 0xA24BFF, 0x3A5BFF, 0xC27A3A, 0x2EE65A, 0xFF2E2E, 0x6E6E8C};

    public String text = "";
    /** Index into {@link #PALETTE}. */
    public int colour = 14;
    public Mode mode = Mode.STEADY;
    public Overflow overflow = Overflow.SHRINK;
    public Align align = Align.CENTER;
    /** Speed of blinking, waves and scrolling, 1 (slowest) to 4. */
    public int speed = 2;
    /** The letters also show on the back of the sign (readable from behind). */
    public boolean both = false;
    public Switch sw = Switch.ON;
    public Background background = Background.TRANSPARENT;
    /** {@link DyeColor} id of the wool backing. */
    public int wool = 0;
    /** Requested letter size in blocks, 1-3 (AUTO: the sign's height); the real one also depends on the panel and the room above. */
    public int size = 1;
    /** The typeface; a client that cannot draw it uses the Minecraft font. */
    public LetterinoFont font = LetterinoFont.MINECRAFT;
    public boolean bold = false;
    public boolean italic = false;
    public Fit fit = Fit.AUTO;
    /**
     * The panel's length is locked ({@link LetterinoPanels}): blocks added after it start a panel of
     * their own instead of joining it. Every panel but a row's last is locked.
     */
    public boolean locked = false;
    /** The model's base plate (the strip along the letters' feet) is not drawn; its pins and pick box stay. */
    public boolean hidePlate = false;
    /**
     * The neon halo (soft glow copies around each letter) is drawn for the bundled TrueType fonts too; off
     * draws it only for the Minecraft font, where it always shows.
     */
    public boolean neonBlur = true;

    public LetterinoSettings copy() {
        LetterinoSettings c = new LetterinoSettings();
        c.set(this);
        return c;
    }

    public void set(LetterinoSettings o) {
        text = o.text;
        colour = o.colour;
        mode = o.mode;
        overflow = o.overflow;
        align = o.align;
        speed = o.speed;
        both = o.both;
        sw = o.sw;
        background = o.background;
        wool = o.wool;
        size = o.size;
        font = o.font;
        bold = o.bold;
        italic = o.italic;
        fit = o.fit;
        locked = o.locked;
        hidePlate = o.hidePlate;
        neonBlur = o.neonBlur;
    }

    /** Pulls every field into its legal range (packets are not trusted). */
    public LetterinoSettings clamp() {
        if (text == null) {
            text = "";
        }
        if (text.length() > MAX_TEXT) {
            text = text.substring(0, MAX_TEXT);
        }
        colour = Mth.clamp(colour, 0, PALETTE.length - 1);
        wool = Mth.clamp(wool, 0, DyeColor.values().length - 1);
        size = Mth.clamp(size, 1, MAX_SIZE);
        speed = Mth.clamp(speed, 1, 4);
        sw = sw == null ? Switch.ON : sw;
        mode = mode == null ? Mode.STEADY : mode;
        overflow = overflow == null ? Overflow.SHRINK : overflow;
        align = align == null ? Align.CENTER : align;
        background = background == null ? Background.TRANSPARENT : background;
        font = font == null ? LetterinoFont.MINECRAFT : font;
        fit = fit == null ? Fit.AUTO : fit;
        return this;
    }

    public int rgb() {
        return PALETTE[Mth.clamp(colour, 0, PALETTE.length - 1)];
    }

    public void write(CompoundTag tag) {
        tag.putString("Text", text);
        tag.putInt("Colour", colour);
        tag.putInt("Mode", mode.ordinal());
        tag.putInt("Overflow", overflow.ordinal());
        tag.putInt("Align", align.ordinal());
        tag.putInt("Background", background.ordinal());
        tag.putInt("Wool", wool);
        tag.putInt("Size", size);
        tag.putInt("Speed", speed);
        tag.putBoolean("Both", both);
        tag.putInt("Switch", sw.ordinal());
        tag.putString("Font", font.id);
        tag.putBoolean("Bold", bold);
        tag.putBoolean("Italic", italic);
        tag.putInt("Fit", fit.ordinal());
        tag.putBoolean("Locked", locked);
        tag.putBoolean("HidePlate", hidePlate);
        tag.putBoolean("NeonBlur", neonBlur);
    }

    public void read(CompoundTag tag) {
        text = tag.getString("Text");
        colour = tag.contains("Colour") ? tag.getInt("Colour") : 14;
        mode = pick(Mode.values(), tag.getInt("Mode"));
        overflow = pick(Overflow.values(), tag.getInt("Overflow"));
        align = tag.contains("Align") ? pick(Align.values(), tag.getInt("Align")) : Align.LEFT;
        background = pick(Background.values(), tag.getInt("Background"));
        wool = tag.getInt("Wool");
        size = tag.contains("Size") ? tag.getInt("Size") : 1;
        speed = tag.contains("Speed") ? tag.getInt("Speed") : 2;
        both = tag.getBoolean("Both");
        sw = pick(Switch.values(), tag.getInt("Switch"));
        font = LetterinoFont.byId(tag.getString("Font"));
        bold = tag.getBoolean("Bold");
        italic = tag.getBoolean("Italic");
        fit = pick(Fit.values(), tag.getInt("Fit"));
        locked = tag.getBoolean("Locked");
        hidePlate = tag.getBoolean("HidePlate");
        neonBlur = !tag.contains("NeonBlur") || tag.getBoolean("NeonBlur");
        clamp();
    }

    private static <E extends Enum<E>> E pick(E[] all, int ordinal) {
        return all[Mth.clamp(ordinal, 0, all.length - 1)];
    }

    public static final StreamCodec<ByteBuf, LetterinoSettings> STREAM_CODEC = new StreamCodec<>() {
        private final StreamCodec<ByteBuf, String> str = ByteBufCodecs.stringUtf8(MAX_TEXT * 4);

        @Override
        public LetterinoSettings decode(ByteBuf buf) {
            LetterinoSettings s = new LetterinoSettings();
            s.text = str.decode(buf);
            s.colour = ByteBufCodecs.VAR_INT.decode(buf);
            s.mode = pick(Mode.values(), ByteBufCodecs.VAR_INT.decode(buf));
            s.overflow = pick(Overflow.values(), ByteBufCodecs.VAR_INT.decode(buf));
            s.align = pick(Align.values(), ByteBufCodecs.VAR_INT.decode(buf));
            s.background = pick(Background.values(), ByteBufCodecs.VAR_INT.decode(buf));
            s.wool = ByteBufCodecs.VAR_INT.decode(buf);
            s.size = ByteBufCodecs.VAR_INT.decode(buf);
            s.speed = ByteBufCodecs.VAR_INT.decode(buf);
            s.both = ByteBufCodecs.BOOL.decode(buf);
            s.sw = pick(Switch.values(), ByteBufCodecs.VAR_INT.decode(buf));
            s.font = pick(LetterinoFont.values(), ByteBufCodecs.VAR_INT.decode(buf));
            s.bold = ByteBufCodecs.BOOL.decode(buf);
            s.italic = ByteBufCodecs.BOOL.decode(buf);
            s.fit = pick(Fit.values(), ByteBufCodecs.VAR_INT.decode(buf));
            s.locked = ByteBufCodecs.BOOL.decode(buf);
            s.hidePlate = ByteBufCodecs.BOOL.decode(buf);
            s.neonBlur = ByteBufCodecs.BOOL.decode(buf);
            return s.clamp();
        }

        @Override
        public void encode(ByteBuf buf, LetterinoSettings s) {
            str.encode(buf, s.text);
            ByteBufCodecs.VAR_INT.encode(buf, s.colour);
            ByteBufCodecs.VAR_INT.encode(buf, s.mode.ordinal());
            ByteBufCodecs.VAR_INT.encode(buf, s.overflow.ordinal());
            ByteBufCodecs.VAR_INT.encode(buf, s.align.ordinal());
            ByteBufCodecs.VAR_INT.encode(buf, s.background.ordinal());
            ByteBufCodecs.VAR_INT.encode(buf, s.wool);
            ByteBufCodecs.VAR_INT.encode(buf, s.size);
            ByteBufCodecs.VAR_INT.encode(buf, s.speed);
            ByteBufCodecs.BOOL.encode(buf, s.both);
            ByteBufCodecs.VAR_INT.encode(buf, s.sw.ordinal());
            ByteBufCodecs.VAR_INT.encode(buf, s.font.ordinal());
            ByteBufCodecs.BOOL.encode(buf, s.bold);
            ByteBufCodecs.BOOL.encode(buf, s.italic);
            ByteBufCodecs.VAR_INT.encode(buf, s.fit.ordinal());
            ByteBufCodecs.BOOL.encode(buf, s.locked);
            ByteBufCodecs.BOOL.encode(buf, s.hidePlate);
            ByteBufCodecs.BOOL.encode(buf, s.neonBlur);
        }
    };

    @Override
    public boolean equals(Object o) {
        return o instanceof LetterinoSettings s && text.equals(s.text) && colour == s.colour && mode == s.mode
                && overflow == s.overflow && align == s.align && background == s.background && wool == s.wool && size == s.size && speed == s.speed && both == s.both && sw == s.sw
                && font == s.font && bold == s.bold && italic == s.italic && fit == s.fit && locked == s.locked && hidePlate == s.hidePlate
                && neonBlur == s.neonBlur;
    }

    @Override
    public int hashCode() {
        return Objects.hash(text, colour, mode, overflow, align, background, wool, size, speed, both, sw, font, bold, italic, fit, locked, hidePlate, neonBlur);
    }
}
