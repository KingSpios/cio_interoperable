package com.cio.createinteroperable.thermal.aircon.client;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client-only: the hum of every aircon block that plays its own sound (venters, motor tops, the CEE motor's
 * bottom). Each asks for a hum every client tick; only the {@link #MAX_LOOPS} nearest ones get a looping
 * sound, so a building full of units can never fill the game's sound slots.
 * Only reached through {@code CatnipServices.PLATFORM.executeOnClientOnly}, so common classes never load it.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID, value = Dist.CLIENT)
public final class AirconHumClient {
    /** Looping aircon sounds at once, for the whole world. */
    private static final int MAX_LOOPS = 4;
    /** Blocks: vanilla's fall-off for a sound of volume 1 or less. */
    private static final double RANGE = 16.0;
    /** Ticks without a request before a source is forgotten. */
    private static final int STALE_TICKS = 5;

    private record Request(float volume, float pitch, int tick) {
    }

    private static final Map<BlockPos, Request> REQUESTS = new HashMap<>();
    private static final Map<BlockPos, Hum> HUMS = new HashMap<>();
    private static ClientLevel level;
    private static int ticks;

    private AirconHumClient() {
    }

    public static void request(BlockPos pos, float volume, float pitch) {
        REQUESTS.put(pos.immutable(), new Request(volume, pitch, ticks));
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (mc.level != level || mc.player == null) {
            level = mc.level;
            REQUESTS.clear();
            HUMS.values().forEach(Hum::end);
            HUMS.clear();
            return;
        }
        REQUESTS.values().removeIf(r -> ticks - r.tick() > STALE_TICKS);
        List<BlockPos> nearest = REQUESTS.keySet().stream()
                .filter(pos -> pos.distToCenterSqr(mc.player.position()) < RANGE * RANGE)
                .sorted(Comparator.comparingDouble(pos -> pos.distToCenterSqr(mc.player.position())))
                .limit(MAX_LOOPS)
                .toList();
        HUMS.entrySet().removeIf(e -> {
            if (nearest.contains(e.getKey()) && !e.getValue().isStopped()) {
                return false;
            }
            e.getValue().end();
            return true;
        });
        for (BlockPos pos : nearest) {
            if (!HUMS.containsKey(pos)) {
                Hum hum = new Hum(pos, REQUESTS.get(pos));
                HUMS.put(pos, hum);
                mc.getSoundManager().play(hum);
            }
        }
    }

    private static final class Hum extends AbstractTickableSoundInstance {
        private final BlockPos pos;

        Hum(BlockPos pos, Request request) {
            super(SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, RandomSource.create());
            this.pos = pos;
            this.looping = true;
            this.delay = 0;
            this.x = pos.getX() + 0.5;
            this.y = pos.getY() + 0.5;
            this.z = pos.getZ() + 0.5;
            this.volume = request.volume();
            this.pitch = request.pitch();
        }

        void end() {
            stop();
        }

        @Override
        public void tick() {
            Request request = REQUESTS.get(pos);
            if (request != null) {
                volume = request.volume();
                pitch = request.pitch();
            }
        }
    }
}
