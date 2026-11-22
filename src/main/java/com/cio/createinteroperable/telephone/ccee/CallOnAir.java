package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.radio.message.SoundCastStream;
import com.cio.createinteroperable.radio.message.TypedAudioStream;
import com.cio.createinteroperable.telephone.SoundPickups;
import com.cio.createinteroperable.voice.CallAudio;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * One phone's side of a call, on the air from the station that carries it on the radio (a Radio
 * Telephone its own; an interconnect a wired phone's), as the network's own receivers take it:
 * <ul>
 *     <li>the voices the phone's mouthpiece picks up, as the addon's typed audio
 *     ({@link TypedAudioStream}, from {@link CallAudio#MIC_ON_AIR}, so a computer reading the
 *     phone's microphone loses nothing), unless the call's audio already goes as TeleLink;</li>
 *     <li>the sounds around the phone (songs, loops, one-offs: what the far phone hears), as a
 *     sound station ({@link SoundCastStream}), through a sounds-only pickup at the phone.</li>
 * </ul>
 * So the addon's computers and speakers hear the call, and its repeaters carry it on to radios out
 * of the station's reach. CIO's own radios that hear the station directly hear the call itself and
 * skip these copies ({@code radio.reception.RadioReception}). Voice needs Simple Voice Chat.
 * Server thread.
 */
final class CallOnAir implements SoundPickups.Pickup {

    /** How the carrying station puts a message on the air ({@code audio}: the network's own audio). */
    @FunctionalInterface
    interface Sender {
        void send(Map<String, Object> payload, boolean audio);
    }

    private final int senderId;
    private final Sender sender;
    @Nullable
    private ServerLevel level;
    @Nullable
    private BlockPos phone;
    @Nullable
    private TypedAudioStream voice;
    @Nullable
    private SoundCastStream sounds;

    /** {@code senderId}: the id the phone's side goes out under. */
    CallOnAir(int senderId, Sender sender) {
        this.senderId = senderId;
        this.sender = sender;
    }

    /**
     * Every tick: while {@code live}, sends what the phone at {@code phone} picked up since
     * ({@code withVoice}: its voices too); otherwise ends the broadcast. {@code label} names it.
     */
    void tick(ServerLevel level, BlockPos phone, @Nullable String label, boolean live, boolean withVoice) {
        if (!live) {
            end();
            return;
        }
        if (!phone.equals(this.phone) || level != this.level) {
            end();
            this.level = level;
            this.phone = phone.immutable();
            sounds = new SoundCastStream(label);
            SoundPickups.setLive(level, this.phone, this);
        }
        long now = level.getGameTime();
        if (withVoice && CallAudio.available()) {
            if (voice == null) {
                voice = new TypedAudioStream("cio-call-" + senderId + "-" + now);
            }
            short[] picked = CallAudio.MIC_ON_AIR.read(CallAudio.key(level.dimension(), this.phone), CallAudio.SAMPLE_RATE);
            for (Map<String, Object> message : voice.push(picked, now)) {
                sender.send(message, true);
            }
        } else {
            endVoice();
        }
        for (Map<String, Object> message : sounds.poll(now)) {
            sender.send(message, false);
        }
    }

    /** The broadcast is over (hung up, off the air, removed): receivers stop what it had playing. */
    void end() {
        endVoice();
        if (sounds != null) {
            Map<String, Object> closing = sounds.end();
            sounds = null;
            if (closing != null) {
                sender.send(closing, false);
            }
        }
        if (level != null && phone != null) {
            SoundPickups.setLive(level, phone, null);
        }
        level = null;
        phone = null;
    }

    private void endVoice() {
        if (voice != null) {
            Map<String, Object> closing = voice.end();
            voice = null;
            if (closing != null) {
                sender.send(closing, true);
            }
        }
    }

    /** A sound around the phone (from the sound relay, as for a Microphone). */
    @Override
    public void hear(SoundPickups.Heard heard) {
        if (sounds == null || level == null) {
            return;
        }
        String sound = heard.sound().toString();
        String category = heard.source().getName();
        switch (heard.op()) {
            case SoundPickups.PLAY -> sounds.play(sound, category, heard.volume(), heard.pitch());
            case SoundPickups.START -> sounds.start(heard.id(), sound, category, heard.volume(), heard.pitch(), heard.song(),
                    heard.elapsed(), level.getGameTime());
            case SoundPickups.UPDATE -> sounds.update(heard.id(), heard.volume(), heard.pitch());
            case SoundPickups.STOP -> sounds.stop(heard.id());
            default -> {
            }
        }
    }

    /** The phone's own call already captures its voices. */
    @Override
    public boolean capturesVoice() {
        return false;
    }

    /** A radio playing beside the phone is part of what is around it. */
    @Override
    public boolean hearsPlayback() {
        return true;
    }
}
