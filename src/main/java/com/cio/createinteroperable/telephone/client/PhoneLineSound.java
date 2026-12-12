package com.cio.createinteroperable.telephone.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.mixin.ChannelAccessor;
import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.SoundBuffer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

import java.util.concurrent.CompletableFuture;
import com.cio.createinteroperable.telephone.PhoneLineFilter;

/**
 * A sound coming out of a phone's earpiece-speaker at the far end of a call (see
 * {@link TelephoneSoundRelay}): the same sound event, played at the phone, through the
 * line's {@link PhoneLineFilter} when the server asks for it.
 *
 * <p>Minecraft plays a sound either from a buffer it loads once and caches (short sounds)
 * or from a stream it decodes as it plays (music, jukebox songs). A streamed one is
 * filtered as it plays ({@link #getStream}, NeoForge's hook), and can start part-way
 * through ({@code offsetTicks}). A buffered one is pointed at a twin file name,
 * {@code createinteroperable:phone_line/<namespace>/<path>}, which
 * {@code mixin.SoundBufferLibraryMixin} answers with a filtered copy of the original
 * (cached beside it, so each sound is filtered once).</p>
 *
 * <p>A phone is a small speaker: it carries {@link #MAX_RANGE} blocks, not a sound's own
 * range. Minecraft's fall-off is switched off and the volume is set from the listener's
 * distance every tick ({@link #speakerGain}): fading gently out to {@link #NEAR_RANGE}
 * blocks, then a much quieter tail that dies away at {@link #MAX_RANGE}.</p>
 */
public final class PhoneLineSound extends AbstractTickableSoundInstance {
    private static final String MARKER = "phone_line/";
    private static final String MARKED_FILE = "sounds/" + MARKER;

    /** Where the speaker's gentle fade ends and its quiet tail begins, and where it falls silent. */
    static final double NEAR_RANGE = 6.0, MAX_RANGE = 8.0;
    /** The fade's level at {@link #NEAR_RANGE}; the tail starts at {@link #TAIL_GAIN} and reaches 0 at {@link #MAX_RANGE}. */
    private static final double NEAR_EDGE_GAIN = 0.35, TAIL_GAIN = 0.1;
    /** Blocks over which the fade's edge drops to the tail, so stepping across it isn't a click. */
    private static final double EDGE_BLEND = 0.5;

    private static final String POOR_MARKER = "phone_line_poor/";
    private static final String POOR_MARKED_FILE = "sounds/" + POOR_MARKER;

    /** The {@link PhoneLineFilter} quality it plays at; 0 = unfiltered. */
    private final float quality;
    private final int offsetTicks;
    private final boolean kept;
    private float baseVolume;
    @Nullable
    private Sound original;

    PhoneLineSound(ResourceLocation event, SoundSource source, float volume, float pitch, long seed, BlockPos phone,
                   boolean looping, int offsetTicks, float quality, boolean kept) {
        super(SoundEvent.createVariableRangeEvent(event), source, RandomSource.create(seed));
        this.baseVolume = volume;
        this.pitch = pitch;
        this.looping = looping;
        this.delay = 0;
        this.offsetTicks = offsetTicks;
        this.quality = quality;
        this.kept = kept;
        this.attenuation = Attenuation.NONE;
        this.x = phone.getX() + 0.5;
        this.y = phone.getY() + 0.5;
        this.z = phone.getZ() + 0.5;
        updateVolume();
    }

    void setLevels(float volume, float pitch) {
        this.baseVolume = volume;
        this.pitch = pitch;
        updateVolume();
    }

    void end() {
        stop();
    }

    @Override
    public void tick() {
        updateVolume();
    }

    /** A song or loop must start even out of earshot: the listener may walk up to it. */
    @Override
    public boolean canStartSilent() {
        return kept;
    }

    private void updateVolume() {
        Vec3 listener = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        volume = baseVolume * speakerGain(listener.distanceTo(new Vec3(x, y, z)));
    }

    /**
     * How loud a phone's speaker is {@code distance} blocks away, 0-1: from full at the
     * phone down to {@link #NEAR_EDGE_GAIN} at {@link #NEAR_RANGE} blocks, then a much
     * quieter tail from {@link #TAIL_GAIN} to silence at {@link #MAX_RANGE}.
     */
    static float speakerGain(double distance) {
        if (distance >= MAX_RANGE) {
            return 0f;
        }
        double tail = TAIL_GAIN * (MAX_RANGE - distance) / (MAX_RANGE - NEAR_RANGE);
        if (distance >= NEAR_RANGE + EDGE_BLEND) {
            return (float) tail;
        }
        double fade = 1.0 - (1.0 - NEAR_EDGE_GAIN) * Math.min(distance, NEAR_RANGE) / NEAR_RANGE;
        if (distance <= NEAR_RANGE) {
            return (float) fade;
        }
        double t = (distance - NEAR_RANGE) / EDGE_BLEND;
        return (float) (fade + (tail - fade) * t);
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        WeighedSoundEvents events = super.resolve(manager);
        Sound picked = sound;
        if (events != null && picked != null && picked != SoundManager.EMPTY_SOUND
                && picked != SoundManager.INTENTIONALLY_EMPTY_SOUND) {
            original = picked;
            // Started part-way: a stream skips to it (getStream), a buffer seeks (seek).
            boolean stream = picked.shouldStream();
            ResourceLocation file = quality > 0f && !stream ? marked(picked.getLocation(), quality) : picked.getLocation();
            sound = new Sound(file, picked.getVolume(), picked.getPitch(), picked.getWeight(), Sound.Type.FILE,
                    stream, false, (int) MAX_RANGE);
        }
        return events;
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
        Sound source = original != null ? original : sound;
        // Skipping to the offset decodes everything before it: off the sound thread.
        return buffers.getStream(source.getPath(), looping)
                .thenApplyAsync(stream -> PhoneLineStream.open(stream, quality, offsetTicks), Util.backgroundExecutor());
    }

    /**
     * The filtered buffer for a twin file name ({@code ns:sounds/phone_line[_poor]/...}),
     * loaded off-thread like Minecraft's own.
     */
    public static CompletableFuture<SoundBuffer> filteredBuffer(ResourceProvider resources, ResourceLocation twin) {
        ResourceLocation original = originalFile(twin);
        float quality = twin.getPath().startsWith(POOR_MARKED_FILE) ? PhoneLineFilter.POOR : PhoneLineFilter.FULL;
        return CompletableFuture.supplyAsync(() -> PhoneLineStream.filteredBuffer(resources, original, quality),
                Util.nonCriticalIoPool());
    }

    int offsetTicks() {
        return offsetTicks;
    }

    /**
     * Moves a just-started buffered sound {@code seconds} in (round its length if it loops;
     * a one-off already over by then is stopped). Sound thread: called from NeoForge's
     * {@code PlaySoundSourceEvent}. A streamed sound doesn't come here: its stream skips.
     */
    static void seek(Channel channel, float seconds, boolean looping) {
        int source = ((ChannelAccessor) channel).cio$source();
        int buffer = AL10.alGetSourcei(source, AL10.AL_BUFFER);
        if (buffer == 0) {
            return;
        }
        int bytesPerFrame = AL10.alGetBufferi(buffer, AL10.AL_CHANNELS) * AL10.alGetBufferi(buffer, AL10.AL_BITS) / 8;
        int rate = AL10.alGetBufferi(buffer, AL10.AL_FREQUENCY);
        if (bytesPerFrame <= 0 || rate <= 0) {
            return;
        }
        float length = AL10.alGetBufferi(buffer, AL10.AL_SIZE) / (float) bytesPerFrame / rate;
        if (length <= 0f) {
            return;
        }
        if (!looping && seconds >= length) {
            channel.stop();
            return;
        }
        AL10.alSourcef(source, AL11.AL_SEC_OFFSET, looping ? seconds % length : seconds);
    }

    /** The twin name of {@code location} that loads filtered at {@code quality} (a phone line, or poor). */
    private static ResourceLocation marked(ResourceLocation location, float quality) {
        String marker = quality < PhoneLineFilter.FULL ? POOR_MARKER : MARKER;
        return CreateInteroperable.rl(marker + location.getNamespace() + "/" + location.getPath());
    }

    /**
     * For a sound file path ({@code ns:sounds/x.ogg}) of a twin name, the original file's
     * path; null for any other file.
     */
    @Nullable
    public static ResourceLocation originalFile(ResourceLocation file) {
        if (!file.getNamespace().equals(CreateInteroperable.ID)) {
            return null;
        }
        String path = file.getPath();
        String prefix = path.startsWith(MARKED_FILE) ? MARKED_FILE : path.startsWith(POOR_MARKED_FILE) ? POOR_MARKED_FILE : null;
        if (prefix == null) {
            return null;
        }
        String rest = path.substring(prefix.length());
        int slash = rest.indexOf('/');
        if (slash <= 0) {
            return null;
        }
        return ResourceLocation.tryBuild(rest.substring(0, slash), "sounds/" + rest.substring(slash + 1));
    }
}
