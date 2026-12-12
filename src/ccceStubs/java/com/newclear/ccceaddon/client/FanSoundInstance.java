package com.newclear.ccceaddon.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * COMPILE-ONLY STUB (see CEEPeripheralSource): the addon's computer fan / startup / shutdown
 * sound (client). It plays while {@link #keepAlive} is called every tick and fades out
 * on its own when that stops. Signatures from its 1.0.0+314b2cb jar.
 */
public class FanSoundInstance extends AbstractTickableSoundInstance {
    public static final float FAN_VOLUME = 0.28f;
    public static final float STARTUP_VOLUME = 0.3f;
    public static final float SHUTDOWN_VOLUME = 0.238f;

    /** The fan loop. */
    public FanSoundInstance(BlockPos pos) {
        super(null, SoundSource.BLOCKS, RandomSource.create());
        throw new AssertionError("stub");
    }

    /** {@code sound} at {@code pos}, looping when {@code looping}, at {@code volume}. */
    public FanSoundInstance(SoundEvent sound, BlockPos pos, boolean looping, float volume) {
        super(sound, SoundSource.BLOCKS, RandomSource.create());
        throw new AssertionError("stub");
    }

    public void keepAlive() {
        throw new AssertionError("stub");
    }

    public void cutShort() {
        throw new AssertionError("stub");
    }

    public void crossFadeIn(int ticks) {
        throw new AssertionError("stub");
    }

    public void setLoad(float load) {
        throw new AssertionError("stub");
    }

    @Override
    public void tick() {
        throw new AssertionError("stub");
    }
}
