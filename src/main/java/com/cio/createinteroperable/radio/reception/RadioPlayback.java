package com.cio.createinteroperable.radio.reception;

import com.cio.createinteroperable.radio.RadioPlace;
import com.cio.createinteroperable.radio.Reception;
import com.cio.createinteroperable.radio.message.AirContent;
import com.cio.createinteroperable.radio.message.Dfpwm;
import com.cio.createinteroperable.telephone.PhoneLineFilter;
import com.cio.createinteroperable.telephone.TelephoneSoundRelay;
import com.cio.createinteroperable.voice.CallAudio;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where what a listener hears on the air comes out, and the one place its line quality
 * ({@link Reception}) is applied:
 * <ul>
 *     <li>audio: DFPWM decoded per listener and sender, scaled by the gain, through an extra
 *     {@link PhoneLineFilter} when heard a channel off, into the voice relay's queue for the
 *     listener ({@link CallAudio#PLAYED}, one source per sender, so two stations mix); the
 *     voice relay then plays it with the phone line's own filter, as a caller's voice;</li>
 *     <li>a sound station's sounds: played by name at the listener
 *     ({@link TelephoneSoundRelay#cast}), filtered on the clients at the same quality.</li>
 * </ul>
 * Both are played aloud, so phones on a call beside the listener overhear them
 * ({@link CallAudio#overheard}, {@code TelephoneSoundRelay}'s own overhearing): {@code origin}
 * is the phone whose call the sender carries, if any, which never hears itself back.
 * Server thread; one per server, owned by {@link RadioReception}.
 */
final class RadioPlayback {
    /** A sender's DFPWM decoder starts afresh after this gap (its stream broke off). */
    private static final int DECODER_GAP_TICKS = 20;

    private record Stream(RadioPlace listener, int sender) {
    }

    private final Map<Stream, Dfpwm.Decoder> decoders = new HashMap<>();
    private final Map<Stream, Long> lastUsed = new HashMap<>();
    private final Map<Stream, PhoneLineFilter> poorFilters = new HashMap<>();

    /** Plays {@code dfpwm} from {@code sender} (carrying {@code origin}'s call, or null) at {@code listener}. */
    void audio(RadioPlace listener, int sender, @Nullable RadioPlace origin, byte[] dfpwm, Reception reception, long now) {
        Stream stream = new Stream(listener, sender);
        Long used = lastUsed.put(stream, now);
        Dfpwm.Decoder decoder = used != null && now - used <= DECODER_GAP_TICKS ? decoders.get(stream) : null;
        if (decoder == null) {
            decoder = new Dfpwm.Decoder();
            decoders.put(stream, decoder);
        }
        int[] samples = decoder.decode(dfpwm);
        short[] pcm = new short[samples.length];
        for (int i = 0; i < samples.length; i++) {
            pcm[i] = (short) ((samples[i] << 8) * reception.gain());
        }
        if (reception.poor()) {
            poorFilters.computeIfAbsent(stream, k -> new PhoneLineFilter(CallAudio.SAMPLE_RATE, 1, reception.quality()))
                    .process(pcm);
        }
        CallAudio.PLAYED.offer(CallAudio.key(listener.dimension(), listener.pos()), "air|" + sender, pcm);
        CallAudio.overheard(listener.dimension(), listener.pos(), originPos(origin), "air|" + sender, pcm);
    }

    /** Keeps {@code sender}'s songs and loops going at {@code listener}, and plays its one-offs there. */
    void sounds(ServerLevel level, RadioPlace listener, int sender, @Nullable RadioPlace origin,
                Collection<TelephoneSoundRelay.CastSound> playing, List<AirContent.SoundEntry> once, Reception reception) {
        TelephoneSoundRelay.cast(level, listener.pos(), sender, originPos(origin), playing, reception.gain(),
                reception.quality());
        for (AirContent.SoundEntry entry : once) {
            ResourceLocation sound = StationDirectory.sound(entry);
            if (sound != null) {
                TelephoneSoundRelay.castOnce(level, listener.pos(), sender, originPos(origin), sound, StationDirectory.source(entry),
                        entry.volume(), entry.pitch(), reception.gain(), reception.quality());
            }
        }
    }

    @Nullable
    private static BlockPos originPos(@Nullable RadioPlace origin) {
        return origin == null ? null : origin.pos();
    }

    /** Drops everything kept for {@code listener}. */
    void forget(RadioPlace listener) {
        decoders.keySet().removeIf(stream -> stream.listener().equals(listener));
        lastUsed.keySet().removeIf(stream -> stream.listener().equals(listener));
        poorFilters.keySet().removeIf(stream -> stream.listener().equals(listener));
    }

    /** Drops streams that broke off long ago. */
    void cleanup(long now) {
        lastUsed.entrySet().removeIf(entry -> {
            if (now - entry.getValue() <= DECODER_GAP_TICKS * 10) {
                return false;
            }
            decoders.remove(entry.getKey());
            poorFilters.remove(entry.getKey());
            return true;
        });
    }
}
