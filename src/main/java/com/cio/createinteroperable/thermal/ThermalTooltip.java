package com.cio.createinteroperable.thermal;

import com.cio.createinteroperable.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The one style of every thermal goggle tooltip: a white title, then short sentences that say how a thing feels rather
 * than what it measures. Exact figures live on the Thermostat's and the Aircon Motor's screens.
 *
 * <p>Colours: {@link #WARM} heat, {@link #COLD} cold and air, {@link #GOOD} all is well, {@link #CALM} plain state,
 * {@link #HINT} a side note, {@link #BAD} something the player has to fix.</p>
 */
public final class ThermalTooltip {
    public static final ChatFormatting WARM = ChatFormatting.GOLD;
    public static final ChatFormatting COLD = ChatFormatting.AQUA;
    public static final ChatFormatting GOOD = ChatFormatting.GREEN;
    public static final ChatFormatting CALM = ChatFormatting.GRAY;
    public static final ChatFormatting HINT = ChatFormatting.DARK_GRAY;
    public static final ChatFormatting BAD = ChatFormatting.RED;

    private ThermalTooltip() {
    }

    public static void title(List<Component> tooltip, String key, Object... args) {
        Lang.translate(key, args).style(ChatFormatting.WHITE).forGoggles(tooltip);
    }

    /** Longest goggle line, in characters, before it wraps onto the next (the overlay grows with its widest line). */
    public static final int WRAP_CHARS = 40;

    /** A sentence, wrapped at word boundaries to {@link #WRAP_CHARS} so the goggle overlay stays narrow. */
    public static void line(List<Component> tooltip, ChatFormatting colour, String key, Object... args) {
        String text = Lang.component(key, args).getString();
        for (String part : wrap(text, WRAP_CHARS)) {
            Lang.empty().add(Component.literal(part)).style(colour).forGoggles(tooltip, 1);
        }
    }

    /** Splits {@code text} into lines of at most {@code max} characters at spaces (a longer word gets its own line). */
    static List<String> wrap(String text, int max) {
        List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > max) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    public static void problem(List<Component> tooltip, String key, Object... args) {
        line(tooltip, BAD, key, args);
    }

    /** How a heater's metal feels at {@code level}. */
    public static void surface(List<Component> tooltip, HeatLevel level) {
        ChatFormatting colour = switch (level) {
            case FREEZING -> COLD;
            case COLD -> CALM;
            case WARM, HOT, BLAZING -> WARM;
        };
        line(tooltip, colour, "thermal.tip.surface." + level.getSerializedName());
    }

    /** How far a valve is open, 0..1, in words. */
    public static void valve(List<Component> tooltip, float open) {
        line(tooltip, CALM, open < 0.02f ? "thermal.tip.valve.shut" : open < 0.35f ? "thermal.tip.valve.cracked"
                : open < 0.75f ? "thermal.tip.valve.half" : "thermal.tip.valve.wide");
    }

    /** The last line of a short readout: the rest is behind sneak. */
    public static void sneakHint(List<Component> tooltip) {
        line(tooltip, HINT, "tooltip.hold_sneak");
    }

    public static void followingThermostat(List<Component> tooltip) {
        line(tooltip, HINT, "thermal.tip.following_thermostat");
    }
}
