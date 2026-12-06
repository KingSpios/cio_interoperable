package com.cio.createinteroperable.computer.ccee;

import com.cio.createinteroperable.radio.message.Dfpwm;
import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.microphone.ccee.MicrophoneBlockEntity;
import com.cio.createinteroperable.telephone.SoundPickups;
import com.cio.createinteroperable.voice.CallAudio;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import com.cio.createinteroperable.api.computer.ccee.CioPeripheral;

/**
 * The Microphone as a computer peripheral, type {@code cio_microphone}, cabled from its data
 * pin. It hears what a phone on a call would ({@link MicrophoneBlockEntity}) and hands it to
 * the computer two ways:
 * <ul>
 *     <li><b>voice</b>: {@link #readAudio} gives 48&nbsp;kHz samples from -128 to 127 (what a
 *     speaker's {@code playAudio} takes), {@link #readDfpwm} the same encoded as DFPWM (what
 *     {@code cc.audio.dfpwm} decodes, and what TeleLink carries over the radio). Needs Simple
 *     Voice Chat.</li>
 *     <li><b>sounds</b>: {@link #readSounds} lists the world's sounds it heard, by name, for a
 *     speaker's {@code playSound}: one-offs ({@code play}), and loops and songs as
 *     {@code start} / {@code update} / {@code stop}.</li>
 * </ul>
 *
 * <p>It only listens while a computer is listening: mounted on one (see {@link CceeLink}), or
 * read in the last few seconds. Events, on mounted computers: {@code microphone_audio(name)}
 * when voice arrives (at most every 50 ms), {@code microphone_sound(name)} when sounds do (at
 * most once a tick).</p>
 */
final class MicrophonePeripheral extends CioPeripheral {

    /** Most sounds one {@link #readSounds} call returns. */
    private static final int MAX_SOUNDS_PER_READ = MicrophoneBlockEntity.MAX_SOUNDS;

    private final MicrophoneBlockEntity mic;
    private final String audioKey;
    private final Runnable onAudio = () -> queue("microphone_audio");
    /** {@link #readDfpwm}'s encoder: one stream, so each read carries on from the last. */
    private final Dfpwm.Encoder encoder = new Dfpwm.Encoder();

    MicrophonePeripheral(SmartBlockEntity be, MicrophoneBlockEntity mic) {
        super(be);
        this.mic = mic;
        this.audioKey = mic.audioKey();
        mic.onSounds(() -> queue("microphone_sound"));
    }

    @Override
    public String getType() {
        return "cio_microphone";
    }

    @Override
    protected void onComputersChanged(int count) {
        mic.setComputers(count);
        CallAudio.MIC.unlisten(audioKey, onAudio);
        if (count > 0) {
            CallAudio.MIC.listen(audioKey, onAudio);
        }
    }

    @Override
    protected void unload() {
        CallAudio.MIC.unlisten(audioKey, onAudio);
        mic.onSounds(null);
    }

    // --- settings -------------------------------------------------------------------

    @LuaFunction(mainThread = true)
    public String getLabel() throws LuaException {
        checkPresent();
        return mic.label();
    }

    /** At most 16 characters. */
    @LuaFunction(mainThread = true)
    public void setLabel(String label) throws LuaException {
        checkPresent();
        mic.setLabel(label);
    }

    @LuaFunction(mainThread = true)
    public boolean isEnabled() throws LuaException {
        checkPresent();
        return mic.isEnabled();
    }

    /**
     * Flips its on/off switch (the value box on its indicator light), as a player would:
     * off, it hears nothing. ON only takes while it has power: false, and it stays off, when
     * it has none.
     */
    @LuaFunction(mainThread = true)
    public boolean setEnabled(boolean enabled) throws LuaException {
        checkPresent();
        return mic.setEnabled(enabled);
    }

    // --- state ------------------------------------------------------------------------

    @LuaFunction(mainThread = true)
    public boolean isPowered() throws LuaException {
        checkPresent();
        return mic.isPowered();
    }

    @LuaFunction(mainThread = true)
    public double getVoltage() throws LuaException {
        checkPresent();
        return Math.round(mic.voltage() * 10) / 10.0;
    }

    /** Powered, switched on and listened to: hearing right now. */
    @LuaFunction(mainThread = true)
    public boolean isLive() throws LuaException {
        checkPresent();
        mic.touchRead();
        return mic.isLive();
    }

    /** How far it hears, in blocks: voices, then other sounds. */
    @LuaFunction
    public Object[] getRange() {
        return new Object[]{CIOConfig.VOICE_CAPTURE_RADIUS.get(), 16};
    }

    /** Everything at once (one tick). */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getStatus() throws LuaException {
        checkPresent();
        mic.touchRead();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("label", mic.label());
        out.put("enabled", mic.isEnabled());
        out.put("powered", mic.isPowered());
        out.put("voltage", Math.round(mic.voltage() * 10) / 10.0);
        out.put("live", mic.isLive());
        out.put("voice", CallAudio.available());
        out.put("voiceRange", CIOConfig.VOICE_CAPTURE_RADIUS.get());
        out.put("soundRange", 16);
        out.put("audioWaiting", CallAudio.MIC.waiting(audioKey));
        out.put("soundsWaiting", mic.soundsWaiting());
        return out;
    }

    // --- voice (thread-safe buffers, so not on the main thread) -----------------------

    /** True when voice can be heard: Simple Voice Chat installed and the voice relay on. */
    @LuaFunction
    public boolean hasAudio() {
        return CallAudio.available();
    }

    /**
     * The voices it heard since the last read, every talker mixed, as a table of 48 kHz
     * samples from -128 to 127 (a speaker's {@code playAudio} takes it as is); nil when
     * nothing is waiting. {@code max} caps the count.
     */
    @LuaFunction
    public List<Integer> readAudio(Optional<Integer> max) {
        mic.touchRead();
        short[] pcm = CallAudio.MIC.read(audioKey, limit(max));
        if (pcm == null) {
            return null;
        }
        List<Integer> out = new ArrayList<>(pcm.length);
        for (short sample : pcm) {
            out.add(sample >> 8);
        }
        return out;
    }

    /**
     * The same as {@link #readAudio}, encoded as DFPWM (8 samples a byte, a string of bytes):
     * {@code require("cc.audio.dfpwm").make_decoder()} turns it back into samples, and it is
     * what TeleLink {@code audio} messages carry. One stream: reads carry on from each other,
     * so read it from one program only. nil when nothing is waiting.
     */
    @LuaFunction
    public ByteBuffer readDfpwm(Optional<Integer> max) {
        mic.touchRead();
        short[] pcm = CallAudio.MIC.read(audioKey, limit(max));
        if (pcm == null) {
            return null;
        }
        int[] samples = new int[pcm.length];
        for (int i = 0; i < pcm.length; i++) {
            samples[i] = pcm[i] >> 8;
        }
        synchronized (encoder) {
            return ByteBuffer.wrap(encoder.encode(samples));
        }
    }

    /** Voice samples waiting to be read. */
    @LuaFunction
    public int getAudioWaiting() {
        return CallAudio.MIC.waiting(audioKey);
    }

    // --- sounds -------------------------------------------------------------------------

    /**
     * The world's sounds it heard since the last read, oldest first, each
     * {@code {op=, sound=, category=, volume=, pitch=}}: {@code op} is "play" (a one-off),
     * "start", "update" or "stop" (a loop, or a song when {@code song} is true; {@code id}
     * names it, {@code elapsed} is how many ticks into it a start is, when known);
     * {@code volume} is how loud it is at the microphone, 0-1. At most 256 are kept.
     */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> readSounds() throws LuaException {
        checkPresent();
        mic.touchRead();
        List<Map<String, Object>> out = new ArrayList<>();
        for (SoundPickups.Heard heard : mic.takeSounds(MAX_SOUNDS_PER_READ)) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("op", switch (heard.op()) {
                case SoundPickups.START -> "start";
                case SoundPickups.UPDATE -> "update";
                case SoundPickups.STOP -> "stop";
                default -> "play";
            });
            entry.put("sound", heard.sound().toString());
            entry.put("category", heard.source().getName().toLowerCase(Locale.ROOT));
            entry.put("volume", Math.round(heard.volume() * 1000) / 1000.0);
            entry.put("pitch", Math.round(heard.pitch() * 1000) / 1000.0);
            if (heard.op() != SoundPickups.PLAY) {
                entry.put("id", heard.id());
                entry.put("song", heard.song());
            }
            if (heard.elapsed() >= 0) {
                entry.put("elapsed", heard.elapsed());
            }
            out.add(entry);
        }
        return out;
    }

    /** Sounds waiting for {@link #readSounds}. */
    @LuaFunction(mainThread = true)
    public int getSoundsWaiting() throws LuaException {
        checkPresent();
        return mic.soundsWaiting();
    }

    private static int limit(Optional<Integer> max) {
        return Math.max(1, max.orElse(CallAudio.SAMPLE_RATE * 2));
    }
}
