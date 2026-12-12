package com.cio.createinteroperable.telephone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LevelEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Every jukebox-style song playing on the server, wherever it comes from: Minecraft starts
 * and stops them with a level event ({@link LevelEvent#SOUND_PLAY_JUKEBOX_SONG} /
 * {@link LevelEvent#SOUND_STOP_JUKEBOX_SONG}, fed in by {@code mixin.ServerLevelSongMixin}),
 * and other mods' players use the same event: Let's Do Furniture's gramophone, Let's Do
 * Beachparty's radio. The telephone relay plays these at the far phone from the point the
 * listeners near the player are at ({@link TelephoneSoundRelay}).
 *
 * <p>A song is dropped on its stop event, once its length has run out, or when its block is
 * gone (a player broken without a stop event). Server thread only.</p>
 */
public final class SongTracker {
    /** Ticks a song may run past its own length (lag, a slow start) before it counts as over. */
    private static final int GRACE_TICKS = 40;

    /** A song at {@code pos}, started (or restarted: some players resend it) on server tick {@code startTick}. */
    public record Song(ResourceKey<Level> dimension, BlockPos pos, Holder<JukeboxSong> song, long startTick) {
    }

    private record Key(ResourceKey<Level> dimension, BlockPos pos) {
    }

    private static final Map<Key, Song> SONGS = new HashMap<>();

    private SongTracker() {
    }

    public static void onLevelEvent(ServerLevel level, int type, BlockPos pos, int data) {
        Key key = new Key(level.dimension(), pos.immutable());
        if (type == LevelEvent.SOUND_PLAY_JUKEBOX_SONG) {
            level.registryAccess().registryOrThrow(Registries.JUKEBOX_SONG).getHolder(data).ifPresent(song ->
                    SONGS.put(key, new Song(key.dimension(), key.pos(), song, level.getServer().getTickCount())));
        } else if (type == LevelEvent.SOUND_STOP_JUKEBOX_SONG) {
            SONGS.remove(key);
        }
    }

    /** Songs playing within {@code range} of {@code centre} (block centres). */
    static List<Song> near(ServerLevel level, BlockPos centre, double range) {
        List<Song> out = new ArrayList<>();
        long now = level.getServer().getTickCount();
        for (Iterator<Song> it = SONGS.values().iterator(); it.hasNext(); ) {
            Song song = it.next();
            if (song.dimension() != level.dimension()
                    || song.pos().getCenter().distanceToSqr(centre.getCenter()) > range * range) {
                continue;
            }
            if (now - song.startTick() > song.song().value().lengthInTicks() + GRACE_TICKS
                    || (level.isLoaded(song.pos()) && level.getBlockState(song.pos()).isAir())) {
                it.remove();
                continue;
            }
            out.add(song);
        }
        return out;
    }

    static void clear() {
        SONGS.clear();
    }
}
