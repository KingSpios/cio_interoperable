package com.cio.createinteroperable.cee.display.client;

import com.google.common.collect.ImmutableList;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** Client half of {@link AffixedLineDisplaySource}: the two text boxes, one for each side of the value. */
public final class AffixedLineDisplaySourceClient {
    private AffixedLineDisplaySourceClient() {
    }

    public static void addLabelInputs(ModularGuiLineBuilder builder, String labelKey, String suffixKey) {
        builder.addTextInput(0, 66, (box, tooltip) -> {
            box.setValue("");
            tooltip.withTooltip(ImmutableList.of(
                    CreateLang.translateDirect("display_source.label").withStyle(s -> s.withColor(0x5391E1)),
                    CreateLang.translateDirect("gui.schedule.lmb_edit").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC)));
        }, labelKey);
        builder.addTextInput(71, 66, (box, tooltip) -> {
            box.setValue("");
            tooltip.withTooltip(ImmutableList.of(
                    Component.translatable("createinteroperable.display_source.suffix").withStyle(s -> s.withColor(0x5391E1)),
                    CreateLang.translateDirect("gui.schedule.lmb_edit").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC)));
        }, suffixKey);
    }
}
