package com.cio.createinteroperable.radio.receiver;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Every radio receiver's tuning in one level, by position (level saved data
 * {@code createinteroperable_radio_receivers}): the blocks are someone else's, so CIO keeps
 * their settings here. An entry is dropped when its block is gone ({@link ReceiverBlocks}).
 */
public final class ReceiverSettings extends SavedData {
    public static final int MAX_VOLUME = 10;
    public static final int DEFAULT_VOLUME = 5;
    private static final String NAME = CreateInteroperable.ID + "_radio_receivers";
    private static final Factory<ReceiverSettings> FACTORY = new Factory<>(ReceiverSettings::new, ReceiverSettings::load);

    /** A receiver's tuning: channel 0-6000, volume 0-10 (0 = off). */
    public record Tuning(int channel, int volume) {
        public Tuning {
            channel = Math.max(0, Math.min(6000, channel));
            volume = Math.max(0, Math.min(MAX_VOLUME, volume));
        }

        public float gain() {
            return volume / (float) MAX_VOLUME;
        }

        /** The channel as the radio shows it: BAND.CH. */
        public String frequency() {
            return String.format("%02d.%02d", channel / 100, channel % 100);
        }
    }

    final Map<BlockPos, Tuning> tunings = new HashMap<>();

    private ReceiverSettings() {
    }

    static ReceiverSettings of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** The level's settings, or null when no receiver was ever tuned there. */
    @Nullable
    static ReceiverSettings existing(ServerLevel level) {
        return level.getDataStorage().get(FACTORY, NAME);
    }

    static Tuning tuning(ServerLevel level, BlockPos pos) {
        return of(level).tunings.getOrDefault(pos, new Tuning(0, DEFAULT_VOLUME));
    }

    private static ReceiverSettings load(CompoundTag tag, HolderLookup.Provider registries) {
        ReceiverSettings settings = new ReceiverSettings();
        for (Tag entry : tag.getList("Receivers", Tag.TAG_COMPOUND)) {
            CompoundTag receiver = (CompoundTag) entry;
            settings.tunings.put(BlockPos.of(receiver.getLong("Pos")),
                    new Tuning(receiver.getInt("Channel"), receiver.getInt("Volume")));
        }
        return settings;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        tunings.forEach((pos, tuning) -> {
            CompoundTag receiver = new CompoundTag();
            receiver.putLong("Pos", pos.asLong());
            receiver.putInt("Channel", tuning.channel());
            receiver.putInt("Volume", tuning.volume());
            list.add(receiver);
        });
        tag.put("Receivers", list);
        return tag;
    }
}
