package com.cio.createinteroperable.pole.client;

import com.cio.createinteroperable.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.cio.createinteroperable.pole.PoleFedPacket;

/** Client side of {@link PoleFedPacket}: which devices a Utility Pole is feeding, for the "Energized by the pole" look-at line. */
public final class PoleFedClient {
    private static final long HOLD_TICKS = 60;

    private record Fed(float volts, long at) {
    }

    private static final Map<BlockPos, Fed> FED = new HashMap<>();

    private PoleFedClient() {
    }

    public static void accept(List<PoleFedPacket.Entry> entries) {
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        FED.clear();
        for (PoleFedPacket.Entry entry : entries) {
            FED.put(entry.pos().immutable(), new Fed(entry.volts(), now));
        }
    }

    /** Adds "Energized by the pole (V)" to a look-at tooltip when the block at {@code pos} runs on a pole feed. */
    public static void addLine(Level level, BlockPos pos, List<Component> tooltip) {
        if (level == null) {
            return;
        }
        Fed fed = FED.get(pos);
        if (fed != null && level.getGameTime() - fed.at() <= HOLD_TICKS) {
            tooltip.add(Lang.component("pole.fed", Math.round(fed.volts())).withStyle(ChatFormatting.GOLD));
        }
    }
}
