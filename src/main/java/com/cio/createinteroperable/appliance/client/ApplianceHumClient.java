package com.cio.createinteroperable.appliance.client;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.cio.createinteroperable.appliance.Appliances;

/**
 * The hum of a working fridge or freezer (any addon's, through the universal wrapper): a quiet,
 * low compressor rumble, heard only within {@link #RANGE} blocks and fading to nothing at that
 * distance, and only while the server says the appliance is <em>working</em>: running and
 * turning something in it into something else ({@link ApplianceHumPacket}). An idle, empty or
 * switched-off fridge is silent. The server repeats the list every second; one that stops
 * coming ends the hum after {@link #STALE_TICKS}.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID, value = Dist.CLIENT)
public final class ApplianceHumClient {
    /** Blocks: the hum is silent from here out. */
    static final double RANGE = 7.0;
    /** Volume right at the appliance; it falls off linearly to 0 at {@link #RANGE}. */
    private static final float VOLUME = 0.12F;
    private static final float PITCH = 0.5F;
    /** Looping hums at once: the nearest appliances only, so a wall of fridges can never fill the sound slots. */
    private static final int MAX_HUMS = 4;
    private static final int STALE_TICKS = Appliances.INTERVAL * 2 + 5;

    /** Working appliances: position -> client tick the last report came. */
    private static final Map<BlockPos, Integer> WORKING = new HashMap<>();
    private static final Map<BlockPos, Hum> HUMS = new HashMap<>();
    /** Urban Decor's fridges and freezers that are ON and powered, near the player: they hum like an air conditioner, whatever is in them. */
    private static final Set<BlockPos> POWERED = new HashSet<>();
    private static int ticks;

    private ApplianceHumClient() {
    }

    /** From {@link ApplianceHumPacket}: the appliances near this player that are working now. */
    public static void setWorking(List<BlockPos> working) {
        Minecraft.getInstance().execute(() -> {
            Set<BlockPos> now = new HashSet<>(working);
            WORKING.keySet().removeIf(pos -> !now.contains(pos));
            for (BlockPos pos : now) {
                WORKING.put(pos.immutable(), ticks);
            }
        });
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (mc.level == null || mc.player == null) {
            WORKING.clear();
            HUMS.values().forEach(Hum::end);
            HUMS.clear();
            return;
        }
        WORKING.values().removeIf(at -> ticks - at > STALE_TICKS);
        HUMS.values().removeIf(Hum::isStopped);
        POWERED.clear();
        for (net.minecraft.world.level.block.entity.BlockEntity be : Appliances.clientSnapshot()) {
            if (be instanceof com.cio.createinteroperable.urbandecor.UrbanCold cold && !be.isRemoved()
                    && be.getLevel() == mc.level && cold.cio$coldRunning()) {
                POWERED.add(be.getBlockPos().immutable());
            }
        }
        java.util.List<BlockPos> humming = new java.util.ArrayList<>(POWERED);
        for (BlockPos pos : WORKING.keySet()) {
            if (!POWERED.contains(pos)) {
                humming.add(pos);
            }
        }
        List<BlockPos> nearest = humming.stream()
                .filter(pos -> pos.distToCenterSqr(mc.player.position()) < RANGE * RANGE)
                .sorted(java.util.Comparator.comparingDouble(pos -> pos.distToCenterSqr(mc.player.position())))
                .limit(MAX_HUMS)
                .toList();
        HUMS.entrySet().removeIf(e -> {
            if (nearest.contains(e.getKey())) {
                return false;
            }
            e.getValue().end();
            return true;
        });
        for (BlockPos pos : nearest) {
            if (!HUMS.containsKey(pos)) {
                Hum hum = new Hum(pos);
                HUMS.put(pos, hum);
                mc.getSoundManager().play(hum);
            }
        }
    }

    private static boolean isWorking(BlockPos pos) {
        return WORKING.containsKey(pos) || POWERED.contains(pos);
    }

    /**
     * One appliance's loop. Positioned (it pans) but with no built-in fall-off: the volume is
     * set every tick from the distance, so it is quiet and gone at exactly {@link #RANGE}.
     */
    private static final class Hum extends AbstractTickableSoundInstance {
        private final BlockPos pos;

        Hum(BlockPos pos) {
            // An Urban Decor appliance that is ON drums like an air conditioner (the beacon's ambient loop);
            // the rest hum like a minecart while they work.
            super(POWERED.contains(pos) ? SoundEvents.BEACON_AMBIENT : SoundEvents.MINECART_INSIDE, SoundSource.BLOCKS, RandomSource.create());
            this.pos = pos;
            this.looping = true;
            this.delay = 0;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.pitch = POWERED.contains(pos) ? 0.8F : PITCH;
            this.x = pos.getX() + 0.5;
            this.y = pos.getY() + 0.5;
            this.z = pos.getZ() + 0.5;
            this.volume = volumeAt();
        }

        private float volumeAt() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) {
                return 0F;
            }
            double distance = Math.sqrt(pos.distToCenterSqr(mc.player.getEyePosition()));
            return (float) Math.max(0.0, VOLUME * (1.0 - distance / RANGE));
        }

        void end() {
            stop();
        }

        @Override
        public void tick() {
            volume = volumeAt();
            if (volume <= 0.001F || !isWorking(pos)) {
                stop();
            }
        }
    }
}
