package com.cio.createinteroperable.telephone.client;

import com.mojang.blaze3d.audio.SoundBuffer;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.FiniteAudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.jetbrains.annotations.Nullable;

import javax.sound.sampled.AudioFormat;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.concurrent.CompletionException;
import com.cio.createinteroperable.telephone.PhoneLineFilter;

/**
 * A sound stream as heard down a telephone line ({@link PhoneLineSound}): the decoded
 * 16-bit samples go through a {@link PhoneLineFilter} as they are read, and the stream can
 * start some way in. Also builds the filtered buffers of short sounds.
 */
final class PhoneLineStream implements AudioStream {
    private static final int SKIP_CHUNK = 64 * 1024;

    private final AudioStream inner;
    @Nullable
    private final PhoneLineFilter filter;
    /** What was read past the skipped part, returned first. */
    @Nullable
    private ByteBuffer pending;

    private PhoneLineStream(AudioStream inner, float quality) {
        this.inner = inner;
        AudioFormat format = inner.getFormat();
        this.filter = quality > 0f && format.getSampleSizeInBits() == 16
                ? new PhoneLineFilter(format.getSampleRate(), format.getChannels(), quality) : null;
    }

    /** {@code inner}, filtered at {@code quality} (0 = not at all), started {@code offsetTicks} in. Blocks while it skips. */
    static AudioStream open(AudioStream inner, float quality, int offsetTicks) {
        PhoneLineStream stream = new PhoneLineStream(inner, quality);
        if (offsetTicks > 0) {
            try {
                stream.skip(offsetTicks);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return stream;
    }

    private void skip(int ticks) throws IOException {
        AudioFormat format = inner.getFormat();
        int frame = Math.max(1, format.getChannels() * format.getSampleSizeInBits() / 8);
        long remaining = (long) (ticks / 20.0 * format.getSampleRate()) * frame;
        while (remaining > 0) {
            ByteBuffer chunk = inner.read(SKIP_CHUNK);
            if (!chunk.hasRemaining()) {
                return; // past the end: nothing left to play
            }
            if (chunk.remaining() > remaining) {
                chunk.position(chunk.position() + (int) remaining);
                pending = chunk;
                return;
            }
            remaining -= chunk.remaining();
        }
    }

    @Override
    public AudioFormat getFormat() {
        return inner.getFormat();
    }

    @Override
    public ByteBuffer read(int size) throws IOException {
        ByteBuffer out;
        if (pending != null) {
            out = pending.slice();
            pending = null;
        } else {
            out = inner.read(size);
        }
        if (filter != null) {
            filter(out, filter);
        }
        return out;
    }

    @Override
    public void close() throws IOException {
        inner.close();
    }

    /** Filters the 16-bit little-endian samples between {@code data}'s position and limit in place. */
    static void filter(ByteBuffer data, PhoneLineFilter filter) {
        ShortBuffer samples = data.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        short[] block = new short[samples.remaining()];
        samples.get(block);
        filter.process(block);
        samples.rewind();
        samples.put(block);
    }

    /** A short sound's whole buffer, filtered at {@code quality} (see {@link PhoneLineSound}); {@code file} is the original's. */
    static SoundBuffer filteredBuffer(ResourceProvider resources, ResourceLocation file, float quality) {
        try (InputStream input = resources.open(file); FiniteAudioStream stream = new JOrbisAudioStream(input)) {
            ByteBuffer data = stream.readAll();
            AudioFormat format = stream.getFormat();
            filter(data, new PhoneLineFilter(format.getSampleRate(), format.getChannels(), quality));
            return new SoundBuffer(data, format);
        } catch (IOException e) {
            throw new CompletionException(e);
        }
    }
}
