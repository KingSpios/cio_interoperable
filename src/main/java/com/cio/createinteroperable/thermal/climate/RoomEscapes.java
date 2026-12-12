package com.cio.createinteroperable.thermal.climate;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Where a room's heat (or cold) gets away to, as a thermostat tells it: through what and into what. Read straight off
 * the room: its {@linkplain RoomScan.Hole holes} (a gap to the outside: an open window, a hole in the roof) and its
 * {@linkplain ClimateRoom.DoorLink doors} passing air (open past their grace), each to the outside or into the space
 * past it (a <b>sealed</b> neighbour: it warms up too, then stops taking much heat).
 * A thermostat warns red for anything reaching the outside and yellow for spills into the space next door.
 */
public final class RoomEscapes {
    public enum Passage { DOOR, GAP }

    public enum Destination { SEALED, OUTSIDE }

    /** One kind of escape: through what, into what, and how big (air blocks past a door, or open faces outside). */
    public record Escape(Passage passage, Destination destination, int size) {
        /** Lang key suffix, e.g. {@code door_sealed}. */
        public String key() {
            return passage.name().toLowerCase(Locale.ROOT) + "_" + destination.name().toLowerCase(Locale.ROOT);
        }

        /** The thermostat's sentence for this escape, of heat or of cold. */
        public String langKey(boolean heat) {
            return "thermostat.tip.escape." + (heat ? "heat" : "cold") + "_" + key();
        }
    }

    public static final List<Escape> NONE = List.of();

    private RoomEscapes() {
    }

    /**
     * The escapes of {@code room}, worst first. A door into a space {@code wanted} accepts (a room of the same network:
     * heat going there is wanted there) is left out.
     */
    public static List<Escape> of(ClimateRoom room, Predicate<ClimateRoom> wanted) {
        if (room == null || room.isRemoved()) {
            return NONE;
        }
        Map<Passage, Map<Destination, Integer>> found = new EnumMap<>(Passage.class);
        if (room.leakFaces() > 0) {
            add(found, Passage.GAP, Destination.OUTSIDE, room.leakFaces());
        }
        Set<ClimateRoom> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (ClimateRoom.DoorLink link : room.links()) {
            if (!link.isFlowing()) {
                continue;
            }
            if (link.target() == ClimateRoom.DoorLink.Target.OUTSIDE) {
                add(found, Passage.DOOR, Destination.OUTSIDE, 1); // one face per door block
            } else if (link.farRoom() != null && !wanted.test(link.farRoom()) && seen.add(link.farRoom())) {
                add(found, Passage.DOOR, Destination.SEALED, link.farRoom().airBlocks());
            }
        }
        List<Escape> out = new ArrayList<>();
        for (Destination destination : new Destination[] {Destination.OUTSIDE, Destination.SEALED}) {
            for (Passage passage : Passage.values()) {
                Integer size = found.getOrDefault(passage, Map.of()).get(destination);
                if (size != null) {
                    out.add(new Escape(passage, destination, size));
                }
            }
        }
        return List.copyOf(out);
    }

    private static void add(Map<Passage, Map<Destination, Integer>> found, Passage passage, Destination destination, int size) {
        found.computeIfAbsent(passage, p -> new EnumMap<>(Destination.class)).merge(destination, size, Integer::sum);
    }

    // --- sync ---

    public static void write(CompoundTag tag, List<Escape> escapes) {
        ListTag list = new ListTag();
        for (Escape e : escapes) {
            CompoundTag t = new CompoundTag();
            t.putByte("P", (byte) e.passage().ordinal());
            t.putByte("D", (byte) e.destination().ordinal());
            t.putInt("S", e.size());
            list.add(t);
        }
        tag.put("Escapes", list);
    }

    public static List<Escape> read(CompoundTag tag) {
        if (!tag.contains("Escapes")) {
            return NONE;
        }
        List<Escape> out = new ArrayList<>();
        for (Tag t : tag.getList("Escapes", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Passage[] ps = Passage.values();
            Destination[] ds = Destination.values();
            out.add(new Escape(ps[Math.min(c.getByte("P"), ps.length - 1)], ds[Math.min(c.getByte("D"), ds.length - 1)], c.getInt("S")));
        }
        return List.copyOf(out);
    }

    public static boolean anyOutside(List<Escape> escapes) {
        for (Escape e : escapes) {
            if (e.destination() == Destination.OUTSIDE) {
                return true;
            }
        }
        return false;
    }

    public static boolean anySealed(List<Escape> escapes) {
        for (Escape e : escapes) {
            if (e.destination() == Destination.SEALED) {
                return true;
            }
        }
        return false;
    }
}
