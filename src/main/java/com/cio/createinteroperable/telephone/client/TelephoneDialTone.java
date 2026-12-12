package com.cio.createinteroperable.telephone.client;

import com.cio.createinteroperable.CIOSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * A telephone's dial tone, looping at the phone for as long as something keeps
 * asking for it ({@link #keep}): the phone's own client tick while it places a call
 * nobody has answered yet, and its dial screen while that is open. Once nothing has
 * asked for a few ticks it stops. An answered call has no dial tone here; its line
 * noise (with a much fainter tone) comes from the Simple Voice Chat relay.
 */
final class TelephoneDialTone extends AbstractTickableSoundInstance {
    /** Ticks the tone outlives its last {@link #keep}. */
    private static final int GRACE_TICKS = 3;
    private static final float VOLUME = 0.45f;
    private static final Map<BlockPos, TelephoneDialTone> PLAYING = new HashMap<>();

    private final BlockPos pos;
    private int age;
    private int keptAt;

    private TelephoneDialTone(BlockPos pos) {
        super(CIOSounds.TELEPHONE_DIAL_TONE.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.pos = pos;
        this.looping = true;
        this.delay = 0;
        // A phone's speaker: carries 8 blocks by its own fall-off (PhoneLineSound.speakerGain), not Minecraft's 16.
        this.attenuation = Attenuation.NONE;
        this.x = pos.getX() + 0.5;
        this.y = pos.getY() + 0.5;
        this.z = pos.getZ() + 0.5;
        updateVolume();
    }

    private void updateVolume() {
        Vec3 listener = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        volume = VOLUME * PhoneLineSound.speakerGain(listener.distanceTo(new Vec3(x, y, z)));
    }

    /** Keeps going out of earshot, so it is there when the listener walks back. */
    @Override
    public boolean canStartSilent() {
        return true;
    }

    /** Keeps the tone at {@code pos} going (starting it if needed) for another few ticks. */
    static void keep(BlockPos pos) {
        if (TelephoneKeypad.isSounding(pos)) {
            return; // the keypad is sounding: the tone stops for it (the grace runs out) and comes back after
        }
        TelephoneDialTone tone = PLAYING.get(pos);
        if (tone == null || tone.isStopped() || !Minecraft.getInstance().getSoundManager().isActive(tone)) {
            if (tone != null) {
                Minecraft.getInstance().getSoundManager().stop(tone);
            }
            tone = new TelephoneDialTone(pos.immutable());
            PLAYING.put(tone.pos, tone);
            Minecraft.getInstance().getSoundManager().play(tone);
        }
        tone.keptAt = tone.age;
    }

    @Override
    public void tick() {
        updateVolume();
        age++;
        if (age - keptAt > GRACE_TICKS) {
            stop();
            PLAYING.remove(pos, this);
        }
    }
}
