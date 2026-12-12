package com.cio.createinteroperable.cee.display;

import com.google.common.collect.ImmutableList;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.source.SingleLineDisplaySource;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import com.simibubi.create.content.trains.display.FlapDisplayBlockEntity;
import com.simibubi.create.content.trains.display.FlapDisplayLayout;
import com.simibubi.create.content.trains.display.FlapDisplaySection;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;
import com.cio.createinteroperable.cee.display.client.AffixedLineDisplaySourceClient;

/**
 * A single-line Display Link source with a label on each side of the value: Create's own label
 * before it ("Label") and one after it ("Suffix"), each separated from the value by a space. The
 * CEE sources send bare numbers, so the suffix is where the player puts "V", "W" or "Hz".
 */
public abstract class AffixedLineDisplaySource extends SingleLineDisplaySource {
    static final String LABEL = "Label";
    static final String SUFFIX = "Suffix";

    @Override
    protected boolean allowsLabeling(DisplayLinkContext context) {
        return true;
    }

    private static String config(DisplayLinkContext context, String key) {
        return context.sourceConfig().getString(key);
    }

    @Override
    public List<MutableComponent> provideText(DisplayLinkContext context, DisplayTargetStats stats) {
        MutableComponent line = provideLine(context, stats);
        if (line == EMPTY_LINE) {
            return EMPTY;
        }
        String label = config(context, LABEL);
        String suffix = config(context, SUFFIX);
        MutableComponent text = label.isEmpty() ? line.copy() : Component.literal(label + " ").append(line);
        if (!suffix.isEmpty()) {
            text.append(Component.literal(" " + suffix));
        }
        return ImmutableList.of(text);
    }

    @Override
    public List<List<MutableComponent>> provideFlapDisplayText(DisplayLinkContext context, DisplayTargetStats stats) {
        String label = config(context, LABEL);
        String suffix = config(context, SUFFIX);
        List<MutableComponent> parts = new ArrayList<>();
        if (!label.isEmpty()) {
            parts.add(Component.literal(label + " "));
        }
        parts.add(provideLine(context, stats));
        if (!suffix.isEmpty()) {
            parts.add(Component.literal(" " + suffix));
        }
        return ImmutableList.of(parts);
    }

    @Override
    public void loadFlapDisplayLayout(DisplayLinkContext context, FlapDisplayBlockEntity flapDisplay,
                                      FlapDisplayLayout layout) {
        String label = config(context, LABEL);
        String suffix = config(context, SUFFIX);
        if (suffix.isEmpty()) {
            super.loadFlapDisplayLayout(context, flapDisplay, layout); // Create's own, with or without a label
            return;
        }
        String name = label.length() + "_" + suffix.length() + "_Affixed_" + getFlapDisplayLayoutName(context);
        if (layout.isLayout(name)) {
            return;
        }
        int maxCharCount = flapDisplay.getMaxCharCount();
        List<FlapDisplaySection> sections = new ArrayList<>();
        int used = 0;
        if (!label.isEmpty()) {
            used = Math.min(maxCharCount, label.length() + 1);
            sections.add(new FlapDisplaySection(used * FlapDisplaySection.MONOSPACE, "alphabet", false, false));
        }
        int suffixSize = suffix.length() + 1;
        int valueSize = maxCharCount - used - suffixSize;
        if (valueSize > 0) {
            sections.add(createSectionForValue(context, valueSize));
            sections.add(new FlapDisplaySection(suffixSize * FlapDisplaySection.MONOSPACE, "alphabet", false, false));
        }
        layout.configure(name, sections);
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void initConfigurationWidgets(DisplayLinkContext context, ModularGuiLineBuilder builder,
                                         boolean isFirstLine) {
        if (isFirstLine) {
            AffixedLineDisplaySourceClient.addLabelInputs(builder, LABEL, SUFFIX);
        }
    }
}
