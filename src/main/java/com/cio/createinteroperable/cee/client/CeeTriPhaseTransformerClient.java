package com.cio.createinteroperable.cee.client;

import com.cio.createinteroperable.client.CIOClientUtil;
import com.george_vi.electroenergetics.content.ElectricHumSoundInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import com.cio.createinteroperable.cee.CeeTriPhaseTransformerBlockEntity;

/**
 * Client-only half of {@link CeeTriPhaseTransformerBlockEntity}: the electric
 * hum, exactly as CEE's Transformer plays it. Kept out of the block entity so
 * that common class never references a client-only type (see
 * {@link CIOClientUtil}); only ever reached through
 * {@code CatnipServices.PLATFORM.executeOnClientOnly}.
 */
public final class CeeTriPhaseTransformerClient {
    private CeeTriPhaseTransformerClient() {
    }

    public static void tickAudio(CeeTriPhaseTransformerBlockEntity be) {
        double power = be.getPower();
        if (power <= 100.0) {
            return;
        }
        if (!(be.soundInstance instanceof ElectricHumSoundInstance sound) || sound.isStopped()) {
            ElectricHumSoundInstance sound = new ElectricHumSoundInstance(be.getBlockPos());
            be.soundInstance = sound;
            Minecraft.getInstance().getSoundManager().play(sound);
        } else {
            sound.setVolume((float) Mth.clamp(power / 800000.0, 0.02, 0.25));
            sound.keepAlive();
        }
    }
}
