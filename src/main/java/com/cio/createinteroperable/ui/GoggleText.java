package com.cio.createinteroperable.ui;

import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Goggle-readout text that keeps the panel narrow. Create's goggle overlay doesn't wrap, so one
 * long line makes the whole box wide: the short readout keeps to short lines (headlines), and
 * the sentences that explain them go in the sneak view, wrapped here at {@link #WRAP} characters.
 * Common-safe (no client types): it wraps by characters, not pixels.
 */
public final class GoggleText {
    /** About the width of a short readout line ("Out: 520 V between phases, 50.0 Hz"). */
    public static final int WRAP = 36;

    private GoggleText() {
    }

    /** {@code text} split on spaces into lines of at most {@link #WRAP} characters, each a goggle line. */
    public static void wrapped(List<Component> tooltip, Component text, ChatFormatting colour, int indent) {
        StringBuilder line = new StringBuilder();
        for (String word : text.getString().split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > WRAP) {
                CreateLang.builder().text(line.toString()).style(colour).forGoggles(tooltip, indent);
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            CreateLang.builder().text(line.toString()).style(colour).forGoggles(tooltip, indent);
        }
    }
}
