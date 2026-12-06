package com.cio.createinteroperable.appliance.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.simibubi.create.content.equipment.goggles.GogglesItem;
import com.simibubi.create.foundation.item.TooltipHelper;
import net.createmod.catnip.lang.FontHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import com.cio.createinteroperable.appliance.ApplianceTooltips;

/**
 * Sneak-look at an appliance CIO has given a special function and a Create-style
 * tooltip next to the crosshair says what it does: a white title, then the summary
 * (and what it needs, when it needs power) wrapped and highlighted the way Create's
 * own item tooltips are, so {@code _word_} in a lang string lights that word up.
 * Every string is a lang key ({@code appliance.<id>.title / .summary / .needs}, ids
 * from {@link ApplianceTooltips}), so it follows the language.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID, value = Dist.CLIENT)
public final class ApplianceTooltipClient {
    private ApplianceTooltipClient() {
    }

    @SubscribeEvent
    static void registerLayer(RegisterGuiLayersEvent event) {
        event.registerAboveAll(CreateInteroperable.rl("appliance_tooltip"), (graphics, deltaTracker) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null || mc.screen != null || mc.options.hideGui
                    || !mc.player.isShiftKeyDown() || !GogglesItem.isWearingGoggles(mc.player)
                    || !(mc.hitResult instanceof BlockHitResult hit)) {
                return;
            }
            String id = ApplianceTooltips.idFor(mc.level.getBlockState(hit.getBlockPos()));
            if (id == null) {
                return;
            }
            List<Component> lines = new ArrayList<>();
            lines.add(Lang.component("appliance." + id + ".title").withStyle(ChatFormatting.WHITE));
            addWrapped(lines, "appliance." + id + ".summary");
            addWrapped(lines, "appliance." + id + ".needs");
            graphics.renderTooltip(mc.font, lines, Optional.empty(),
                    graphics.guiWidth() / 2 + 10, graphics.guiHeight() / 2 + 14);
        });
    }

    private static void addWrapped(List<Component> lines, String key) {
        if (I18n.exists(CreateInteroperable.ID + "." + key)) {
            lines.addAll(TooltipHelper.cutTextComponent(Lang.component(key), FontHelper.Palette.STANDARD_CREATE));
        }
    }
}
