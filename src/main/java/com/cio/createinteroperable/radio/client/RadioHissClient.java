package com.cio.createinteroperable.radio.client;

import com.cio.createinteroperable.CIOSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plays the open-receiver hiss ({@code radio.hiss}, a seamless 4 s loop of band-limited noise
 * with faint crackle, 8 blocks' reach) at the Electric Speakers the server lists
 * ({@code RadioHissPacket}); a speaker left off a list stops, and so does one not listed
 * for {@value Loop#GRACE_TICKS} ticks (the packets stopped coming: out of range, another
 * dimension).
 */
public final class RadioHissClient {
    private static final Map<BlockPos, Loop> PLAYING = new HashMap<>();

    private RadioHissClient() {
    }

    public static void accept(List<BlockPos> speakers) {
        Set<BlockPos> keep = new HashSet<>(speakers);
        PLAYING.entrySet().removeIf(entry -> {
            if (!keep.contains(entry.getKey())) {
                entry.getValue().end();
                return true;
            }
            return false;
        });
        for (BlockPos pos : keep) {
            Loop loop = PLAYING.get(pos);
            if (loop == null || loop.isStopped() || !Minecraft.getInstance().getSoundManager().isActive(loop)) {
                if (loop != null) {
                    Minecraft.getInstance().getSoundManager().stop(loop);
                }
                loop = new Loop(pos.immutable());
                PLAYING.put(loop.pos, loop);
                Minecraft.getInstance().getSoundManager().play(loop);
            }
            loop.keptAt = loop.age;
        }
    }

    /** One speaker's hiss. */
    private static final class Loop extends AbstractTickableSoundInstance {
        static final int GRACE_TICKS = 30;
        private static final float VOLUME = 0.3f;

        private final BlockPos pos;
        private int age;
        private int keptAt;

        private Loop(BlockPos pos) {
            super(CIOSounds.RADIO_HISS.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.pos = pos;
            this.looping = true;
            this.delay = 0;
            this.volume = VOLUME;
            this.x = pos.getX() + 0.5;
            this.y = pos.getY() + 0.5;
            this.z = pos.getZ() + 0.5;
        }

        /** Keeps going out of earshot, so it is there when the listener walks back. */
        @Override
        public boolean canStartSilent() {
            return true;
        }

        void end() {
            stop();
        }

        @Override
        public void tick() {
            age++;
            if (age - keptAt > GRACE_TICKS) {
                stop();
                PLAYING.remove(pos, this);
            }
        }
    }
}
