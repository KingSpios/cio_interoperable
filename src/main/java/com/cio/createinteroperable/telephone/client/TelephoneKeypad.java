package com.cio.createinteroperable.telephone.client;

import com.cio.createinteroperable.CIOSounds;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * A telephone's keypad tones (DTMF: each key a pair of tones, a row tone and a column tone,
 * as on a real touch-tone phone), out of the phone's speaker (the 8-block curve of
 * {@link PhoneLineSound#speakerGain}). Heard as a key is typed into a dial screen's number,
 * and as a phone places a call: the whole number, key by key, then the ringing tone.
 *
 * <p>The tones are made here, not recorded: {@link Tone} streams the two sines itself, so
 * every key sounds exactly right with no sound file per key. The {@code telephone.keypad}
 * sound event is only there to name it (and its subtitle).</p>
 */
final class TelephoneKeypad {
    private static final float VOLUME = 0.4f;
    /** A key's tone and the gap after it, when a number is dialled out. */
    private static final float TONE_SECONDS = 0.11f;
    private static final int TICKS_PER_KEY = 3;
    /** After a key typed by hand: the dial tone stays off this long. */
    private static final int TYPED_QUIET_TICKS = 10;

    private static final double[] ROWS = {697, 770, 852, 941};
    private static final double[] COLUMNS = {1209, 1336, 1477};
    private static final String KEYS = "123456789*0#";

    /** Numbers being dialled out, per phone: the keys still to sound and ticks to the next. */
    private static final Map<BlockPos, Dialling> DIALLING = new HashMap<>();
    /** Ticks left of quiet (no dial tone) after a key, per phone. */
    private static final Map<BlockPos, Integer> QUIET = new HashMap<>();
    /** Whether each phone was placing a call last tick (a call placed = its number dialled out). */
    private static final Map<BlockPos, Boolean> PLACING = new HashMap<>();

    private static final class Dialling {
        final Deque<Character> keys = new ArrayDeque<>();
        int wait;
    }

    private TelephoneKeypad() {
    }

    /** True for the keys a telephone has (digits, {@code *}, {@code #}). */
    static boolean isKey(char c) {
        return KEYS.indexOf(c) >= 0;
    }

    /** A key typed into a dial screen: its tone, now. */
    static void press(BlockPos phone, char key) {
        if (isKey(key)) {
            play(phone, key);
            QUIET.put(phone.immutable(), TYPED_QUIET_TICKS);
        }
    }

    /** From a phone's client tick: when it starts placing a call, its number is dialled out. */
    static void syncPlacing(BlockPos phone, boolean placing, String number) {
        Boolean was = PLACING.put(phone.immutable(), placing);
        if (placing && Boolean.FALSE.equals(was)) {
            Dialling dialling = new Dialling();
            for (char c : number.toCharArray()) {
                if (isKey(c)) {
                    dialling.keys.add(c);
                }
            }
            if (!dialling.keys.isEmpty()) {
                DIALLING.put(phone.immutable(), dialling);
            }
        }
    }

    /** True while the phone's keypad sounds: its dial tone holds off. */
    static boolean isSounding(BlockPos phone) {
        return DIALLING.containsKey(phone) || QUIET.containsKey(phone);
    }

    static void tick() {
        for (Iterator<Map.Entry<BlockPos, Dialling>> it = DIALLING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, Dialling> entry = it.next();
            Dialling dialling = entry.getValue();
            if (--dialling.wait > 0) {
                continue;
            }
            Character key = dialling.keys.poll();
            if (key == null) {
                it.remove();
                continue;
            }
            play(entry.getKey(), key);
            dialling.wait = TICKS_PER_KEY;
        }
        QUIET.replaceAll((phone, left) -> left - 1);
        QUIET.values().removeIf(left -> left <= 0);
        if (PLACING.size() > 256) {
            PLACING.clear();
        }
    }

    static void clear() {
        DIALLING.clear();
        QUIET.clear();
        PLACING.clear();
    }

    private static void play(BlockPos phone, char key) {
        int index = KEYS.indexOf(key);
        Minecraft.getInstance().getSoundManager().play(new Tone(phone, ROWS[index / 3], COLUMNS[index % 3]));
    }

    /** One key's tone at a phone. */
    static final class Tone extends AbstractTickableSoundInstance {
        private final double low;
        private final double high;

        Tone(BlockPos phone, double low, double high) {
            super(CIOSounds.TELEPHONE_KEYPAD.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.low = low;
            this.high = high;
            this.attenuation = Attenuation.NONE;
            this.delay = 0;
            this.x = phone.getX() + 0.5;
            this.y = phone.getY() + 0.5;
            this.z = phone.getZ() + 0.5;
            updateVolume();
        }

        @Override
        public void tick() {
            updateVolume();
        }

        private void updateVolume() {
            Vec3 listener = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            volume = VOLUME * PhoneLineSound.speakerGain(listener.distanceTo(new Vec3(x, y, z)));
        }

        /** Streamed, so {@link #getStream} makes the tone (the event's file is never read). */
        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            WeighedSoundEvents events = super.resolve(manager);
            if (events != null && sound != null && sound != SoundManager.EMPTY_SOUND) {
                sound = new Sound(sound.getLocation(), ConstantFloat.of(1f), ConstantFloat.of(1f), 1, Sound.Type.FILE,
                        true, false, (int) PhoneLineSound.MAX_RANGE);
            }
            return events;
        }

        @Override
        public java.util.concurrent.CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound,
                                                                             boolean looping) {
            return java.util.concurrent.CompletableFuture.supplyAsync(() -> new ToneStream(low, high, TONE_SECONDS),
                    Util.backgroundExecutor());
        }
    }

    /** Two sines summed, with 5 ms fades so the key doesn't click. 16-bit mono, 48 kHz. */
    private static final class ToneStream implements AudioStream {
        private static final float RATE = 48_000f;
        private static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);
        private static final int FADE = (int) (RATE * 0.005f);

        private final double low;
        private final double high;
        private final int total;
        private int written;

        ToneStream(double low, double high, float seconds) {
            this.low = low;
            this.high = high;
            this.total = (int) (RATE * seconds);
        }

        @Override
        public AudioFormat getFormat() {
            return FORMAT;
        }

        @Override
        public ByteBuffer read(int size) {
            int count = Math.max(0, Math.min(size / 2, total - written));
            ByteBuffer out = BufferUtils.createByteBuffer(count * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < count; i++, written++) {
                double t = written / RATE;
                double fade = Math.min(1.0, Math.min(written, total - 1 - written) / (double) FADE);
                double sample = (Math.sin(2 * Math.PI * low * t) + Math.sin(2 * Math.PI * high * t)) * 0.45 * fade;
                out.putShort((short) Math.round(sample * 32767));
            }
            out.flip();
            return out;
        }

        @Override
        public void close() {
        }
    }
}
