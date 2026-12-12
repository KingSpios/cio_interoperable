package com.cio.createinteroperable.radio.ccee;

import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.Antennas;
import com.cio.createinteroperable.radio.ContentKind;
import com.cio.createinteroperable.radio.RadioDeviceSource;
import com.cio.createinteroperable.radio.RadioListener;
import com.cio.createinteroperable.radio.RadioPlace;
import com.cio.createinteroperable.radio.Selectivity;
import com.cio.createinteroperable.telephone.TelephoneListeners;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Electric Speakers a stand-alone ComputerCraft CEE Addon Radio Modem half plays radio on
 * by itself (no computer: the addon's {@code isAutoSpeaker}), as one family of radio devices.
 * The addon plays its own typed audio there; through CIO they also play everything else on the
 * modem's channel that its RX antennas hear: stations' music and sounds, Radio Telephone calls,
 * TeleLink audio. They don't take typed audio ({@link ContentKind#TYPED_AUDIO}), which the addon
 * already plays: this is the seam where more of the addon's native audio is taken up as it comes.
 *
 * <p>Each half reports its speakers from its own tick ({@link RadioHiss}, every 10 ticks); a half
 * that stops reporting (switched off, unpowered, cabled away) stops feeding them, and a speaker
 * its modem retuned or dropped stops what it was playing at once.</p>
 */
public final class ModemSpeakers implements RadioDeviceSource {
    public static final ModemSpeakers INSTANCE = new ModemSpeakers();
    /** How loud a modem's speakers play what CIO adds. */
    private static final float GAIN = 0.8f;
    /** A modem not reporting for this long no longer feeds its speakers (it reports every 10 ticks). */
    private static final int FEED_TTL_TICKS = 25;

    private record Half(ResourceKey<Level> dimension, BlockPos pos, int half) {
    }

    private record Feed(int channel, Antennas rx, List<BlockPos> speakers, long seen) {
    }

    /** Server thread. */
    private final Map<Half, Feed> feeds = new HashMap<>();

    private ModemSpeakers() {
    }

    /** The modem half at {@code modem} plays radio on {@code speakers}, on {@code channel}, through {@code rx}. */
    void feed(ServerLevel level, BlockPos modem, int half, int channel, Antennas rx, List<BlockPos> speakers) {
        feeds.put(new Half(level.dimension(), modem.immutable(), half),
                new Feed(channel, rx, List.copyOf(speakers), level.getServer().getTickCount()));
    }

    @Override
    public void collect(MinecraftServer server, AirBackend air, Scan scan) {
        long now = server.getTickCount();
        feeds.values().removeIf(feed -> now - feed.seen() > FEED_TTL_TICKS || now < feed.seen());
        for (Map.Entry<Half, Feed> entry : feeds.entrySet()) {
            Feed feed = entry.getValue();
            for (BlockPos speaker : feed.speakers()) {
                scan.listener(new RadioListener(new RadioPlace(entry.getKey().dimension(), speaker), feed.channel(),
                        Selectivity.EXACT, GAIN, feed.rx(), Set.of(), RadioListener.allBut(ContentKind.TYPED_AUDIO), false, this));
            }
        }
    }

    /** A speaker its modem retuned or stopped feeding: what it played stops now. */
    @Override
    public void retuned(ServerLevel level, BlockPos pos) {
        TelephoneListeners.silence(level, pos);
    }

    @Override
    public void reset() {
        feeds.clear();
    }
}
