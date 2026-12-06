package com.cio.createinteroperable.fairylights.cee;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Per level, which Electro Energetics detached nodes CIO made for Fairy Lights string ends, and
 * which hidden wires it laid inside each string. Electro Energetics saves the nodes and wires
 * themselves; this keeps CIO's side of the bookkeeping so that after a restart the same nodes
 * (with the players' wires on them) are found again instead of new ones being made.
 */
public final class FairyLightsCeeData extends SavedData {
    private static final String NAME = "createinteroperable_fairy_lights_cee";

    /** A string end: its two detached nodes (Electro Energetics detached ids). */
    public static final class End {
        /** Current node layout: L and N side by side, 1 px each with a 1 px gap. */
        public static final int LAYOUT = 1;

        public final int live;
        public final int neutral;
        public long lastUsed;
        /** The Utility Pole BASE whose streetlighting pins feed this end (a string's origin knotted to that column); null if none. */
        @org.jetbrains.annotations.Nullable
        public BlockPos feedBase;
        /** Node layout: 0 = the first, stacked L over N (0.1.429-0.1.435); {@link #LAYOUT} = side by side. */
        public int layout = LAYOUT;

        End(int live, int neutral, long lastUsed) {
            this.live = live;
            this.neutral = neutral;
            this.lastUsed = lastUsed;
        }
    }

    /** One hidden wire CIO laid: between two detached nodes. */
    public record Internal(int a, int b) {
        public boolean joins(int x, int y) {
            return (a == x && b == y) || (a == y && b == x);
        }
    }

    /** A string's wiring as last laid. */
    public static final class Wiring {
        public BlockPos end1;
        public BlockPos end2;
        public FairyLightsCee.Mode mode = FairyLightsCee.Mode.NONE;
        /** Series only: the wired node at each end. */
        public int terminal1 = -1;
        public int terminal2 = -1;
        /** Lamps the load was laid for (0 = none, switched off). */
        public int lamps;
        /** What the current wires were laid from, to tell when they need relaying. */
        public String signature = "";
        public final List<Internal> internal = new ArrayList<>();
        public long seen;
        /** Transient: ticks spent over the burn-out voltage. */
        public transient int overVolted;
        public transient boolean burnt;
    }

    public final Map<BlockPos, End> ends = new HashMap<>();
    public final Map<UUID, Wiring> strings = new HashMap<>();

    public boolean isEmpty() {
        return ends.isEmpty() && strings.isEmpty();
    }

    public static FairyLightsCeeData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(FairyLightsCeeData::new, FairyLightsCeeData::load, null), NAME);
    }

    public End newEnd(BlockPos pos, int live, int neutral, long now) {
        End end = new End(live, neutral, now);
        ends.put(pos.immutable(), end);
        setDirty();
        return end;
    }

    private static FairyLightsCeeData load(CompoundTag tag, HolderLookup.Provider registries) {
        FairyLightsCeeData data = new FairyLightsCeeData();
        for (Tag t : tag.getList("Ends", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            NbtUtils.readBlockPos(e, "Pos").ifPresent(pos -> {
                End end = new End(e.getInt("Live"), e.getInt("Neutral"), e.getLong("Used"));
                end.feedBase = NbtUtils.readBlockPos(e, "Feed").orElse(null);
                end.layout = e.getInt("Layout");
                data.ends.put(pos, end);
            });
        }
        for (Tag t : tag.getList("Strings", Tag.TAG_COMPOUND)) {
            CompoundTag s = (CompoundTag) t;
            Wiring w = new Wiring();
            w.end1 = NbtUtils.readBlockPos(s, "End1").orElse(null);
            w.end2 = NbtUtils.readBlockPos(s, "End2").orElse(null);
            try {
                w.mode = FairyLightsCee.Mode.valueOf(s.getString("Mode"));
            } catch (IllegalArgumentException e) {
                w.mode = FairyLightsCee.Mode.NONE;
            }
            w.terminal1 = s.getInt("T1");
            w.terminal2 = s.getInt("T2");
            w.lamps = s.getInt("Lamps");
            w.signature = s.getString("Signature");
            w.seen = s.getLong("Seen");
            int[] pairs = s.getIntArray("Internal");
            for (int i = 0; i + 1 < pairs.length; i += 2) {
                w.internal.add(new Internal(pairs[i], pairs[i + 1]));
            }
            if (w.end1 != null && w.end2 != null) {
                data.strings.put(s.getUUID("Id"), w);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag ends = new ListTag();
        this.ends.forEach((pos, end) -> {
            CompoundTag e = new CompoundTag();
            e.put("Pos", NbtUtils.writeBlockPos(pos));
            e.putInt("Live", end.live);
            e.putInt("Neutral", end.neutral);
            e.putLong("Used", end.lastUsed);
            e.putInt("Layout", end.layout);
            if (end.feedBase != null) {
                e.put("Feed", NbtUtils.writeBlockPos(end.feedBase));
            }
            ends.add(e);
        });
        tag.put("Ends", ends);
        ListTag strings = new ListTag();
        this.strings.forEach((id, w) -> {
            CompoundTag s = new CompoundTag();
            s.putUUID("Id", id);
            s.put("End1", NbtUtils.writeBlockPos(w.end1));
            s.put("End2", NbtUtils.writeBlockPos(w.end2));
            s.putString("Mode", w.mode.name());
            s.putInt("T1", w.terminal1);
            s.putInt("T2", w.terminal2);
            s.putInt("Lamps", w.lamps);
            s.putString("Signature", w.signature);
            s.putLong("Seen", w.seen);
            int[] pairs = new int[w.internal.size() * 2];
            for (int i = 0; i < w.internal.size(); i++) {
                pairs[2 * i] = w.internal.get(i).a();
                pairs[2 * i + 1] = w.internal.get(i).b();
            }
            s.putIntArray("Internal", pairs);
            strings.add(s);
        });
        tag.put("Strings", strings);
        return tag;
    }
}
