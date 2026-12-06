package com.cio.createinteroperable.fairylights.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.fairylights.FairyLightsPower;
import com.cio.createinteroperable.fairylights.FairyLightsReadouts;
import com.simibubi.create.content.equipment.goggles.GogglesItem;
import com.simibubi.create.foundation.item.TooltipHelper;
import net.createmod.catnip.lang.FontHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Look at a fed Fairy Lights string's end (the fence, pole or wall fastener its knot is on) wearing
 * goggles, or holding a wire spool or cord ({@link FairyLightsPower#WIRING_TOOLS}), and a
 * Create-style tooltip by the crosshair says how each string there is wired: which grid, parallel
 * or series, what each lamp gets against its rating, and its flame lanterns. Sneak adds what the
 * wiring means (user rule: short readouts, details behind sneak).
 */
@EventBusSubscriber(modid = CreateInteroperable.ID, value = Dist.CLIENT)
public final class FairyLightsReadoutClient {
    /** At most this many strings per end are described. */
    private static final int MAX_STRINGS = 3;

    private FairyLightsReadoutClient() {
    }

    @SubscribeEvent
    static void registerLayer(RegisterGuiLayersEvent event) {
        event.registerAboveAll(CreateInteroperable.rl("fairy_lights_readout"), (graphics, deltaTracker) -> {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (mc.level == null || player == null || mc.screen != null || mc.options.hideGui
                    || !FairyLightsPower.requirePower() || !(mc.hitResult instanceof BlockHitResult hit)) {
                return;
            }
            if (!GogglesItem.isWearingGoggles(player) && !player.getMainHandItem().is(FairyLightsPower.WIRING_TOOLS)
                    && !player.getOffhandItem().is(FairyLightsPower.WIRING_TOOLS)) {
                return;
            }
            List<FairyLightsReadouts.Readout> readouts = FairyLightsReadouts.at(hit.getBlockPos());
            if (readouts.isEmpty()) {
                return;
            }
            boolean details = player.isShiftKeyDown();
            List<Component> lines = new ArrayList<>();
            lines.add(Lang.component("fairy_lights.readout.title").withStyle(ChatFormatting.WHITE));
            for (int i = 0; i < Math.min(readouts.size(), MAX_STRINGS); i++) {
                describe(lines, readouts.get(i), details);
            }
            if (readouts.size() > MAX_STRINGS) {
                lines.add(Lang.component("fairy_lights.readout.more", readouts.size() - MAX_STRINGS).withStyle(ChatFormatting.DARK_GRAY));
            }
            if (!details) {
                lines.add(Lang.component("tooltip.hold_sneak").withStyle(ChatFormatting.DARK_GRAY));
            }
            graphics.renderTooltip(mc.font, lines, Optional.empty(), graphics.guiWidth() / 2 + 10, graphics.guiHeight() / 2 + 14);
        });
    }

    private static void describe(List<Component> lines, FairyLightsReadouts.Readout r, boolean details) {
        Component grid = Lang.component(r.grid() == FairyLightsReadouts.Grid.CEE ? "fairy_lights.readout.grid.cee" : "fairy_lights.readout.grid.pg");
        String wiring = switch (r.wiring()) {
            case PARALLEL -> "parallel";
            case SERIES -> "series";
            case NONE -> "unwired";
        };
        lines.add(Lang.component("fairy_lights.readout." + wiring, grid)
                .withStyle(r.wiring() == FairyLightsReadouts.Wiring.NONE ? ChatFormatting.GRAY : ChatFormatting.GOLD));
        if (r.lamps() > 0 && r.wiring() != FairyLightsReadouts.Wiring.NONE) {
            boolean low = r.volts() < 0.6f * r.rated(), high = r.volts() > 1.5f * r.rated();
            lines.add(Lang.component("fairy_lights.readout.lamps", r.lamps(), Math.round(r.volts()), Math.round(r.rated()))
                    .withStyle(high ? ChatFormatting.RED : low ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
        }
        if (r.flames() > 0) {
            lines.add(Lang.component("fairy_lights.readout.flames", r.flames()).withStyle(ChatFormatting.GRAY));
        }
        if (details && r.wiring() != FairyLightsReadouts.Wiring.NONE) {
            lines.addAll(TooltipHelper.cutTextComponent(Lang.component("fairy_lights.readout." + wiring + "_detail"), FontHelper.Palette.STANDARD_CREATE));
        }
        if (details && r.wiring() == FairyLightsReadouts.Wiring.NONE) {
            lines.addAll(TooltipHelper.cutTextComponent(Lang.component(r.grid() == FairyLightsReadouts.Grid.CEE
                    ? "fairy_lights.readout.unwired_detail_cee" : "fairy_lights.readout.unwired_detail_pg"), FontHelper.Palette.STANDARD_CREATE));
        }
    }
}
