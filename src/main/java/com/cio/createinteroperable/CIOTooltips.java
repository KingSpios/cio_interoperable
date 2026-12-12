package com.cio.createinteroperable;

import com.simibubi.create.foundation.item.TooltipHelper;
import net.createmod.catnip.lang.FontHelper;
import net.minecraft.network.chat.Component;

import java.util.List;
import com.cio.createinteroperable.client.CIOClientUtil;

/**
 * The one shape every CIO item tooltip takes (creative tab, JEI, inventory), so they read alike
 * and stay short:
 * <ol>
 *   <li>{@link #summary} - one or two sentences on what it is, always shown;</li>
 *   <li>headline numbers (a gold rating line), always shown, added by the caller;</li>
 *   <li>{@link #details} - Create's own "Hold [Shift] for Summary" line, and while Shift is held
 *       everything else: how to build it, pins, controls, the wrench, limits.</li>
 * </ol>
 * Lines are wrapped and {@code _highlighted_} like Create's item descriptions. Common classes may
 * call this: the Shift check goes through {@link CIOClientUtil} and nothing here runs on a server.
 * (Goggle readouts are a separate thing: those gate on sneaking, see {@code tooltip.hold_sneak}.)
 */
public final class CIOTooltips {
    private CIOTooltips() {
    }

    /** The always-visible description, wrapped grey. */
    public static void summary(List<Component> tooltip, Component text) {
        wrap(tooltip, text);
    }

    /** The Shift hint, then - only while Shift is held - each line, wrapped grey. */
    public static void details(List<Component> tooltip, Component... lines) {
        boolean shift = CIOClientUtil.hasShiftDown();
        tooltip.add(TooltipHelper.holdShift(FontHelper.Palette.GRAY_AND_WHITE, shift));
        if (!shift) {
            return;
        }
        for (Component line : lines) {
            wrap(tooltip, line);
        }
    }

    /**
     * The orange "Experimental (WIP)" label, first under the item name, for blocks in the tab's Experimental
     * section that testers are still trying out (inverters, rectifiers).
     */
    public static void experimental(List<Component> tooltip) {
        tooltip.add(Lang.component("tooltip.experimental_wip").withStyle(net.minecraft.ChatFormatting.GOLD));
    }

    public static void wrap(List<Component> tooltip, Component text) {
        tooltip.addAll(TooltipHelper.cutTextComponent(text, FontHelper.Palette.GRAY_AND_WHITE));
    }
}
