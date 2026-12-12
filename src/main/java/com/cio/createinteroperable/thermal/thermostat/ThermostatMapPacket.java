package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import com.cio.createinteroperable.thermal.thermostat.client.ThermostatMapClient;

/**
 * Server &rarr; client: the floor plan a Thermostat's MAP tab draws ({@link ThermostatMapClient}). Its own room, the
 * rooms of its zone, and the spaces its doors open onto (and theirs, a few doors deep), each with its cells, what it
 * is to this thermostat, its size and temperature; the doors between them; the climate devices in them. Sent while the
 * tab is open (asked for by {@link ThermostatMapRequestPacket}) and right after a room is joined or left.
 *
 * @param notice a lang key to show for a moment (why a join was refused), or empty
 */
public record ThermostatMapPacket(BlockPos pos, List<Room> rooms, List<Door> doors, List<Device> devices, List<Leak> leaks,
                                  Analysis analysis, String notice)
        implements CustomPacketPayload {

    /** What a room is to the thermostat looking at it. */
    public enum Kind {
        /** Its own room. */
        HOME,
        /** A room joined to its zone. */
        ZONE,
        /** A room another thermostat runs. */
        OTHER,
        /** A room with devices nobody runs: it can be joined. */
        FREE,
        /** A space with no devices (a hallway): nothing to run. */
        PASSIVE
    }

    /**
     * One room: its cells as a bit set over its bounds (x fastest, then z, then y), from {@code min}, {@code sx} x
     * {@code sy} x {@code sz}.
     */
    public record Room(Kind kind, String owner, int air, float temperatureC, BlockPos min, int sx, int sy, int sz,
                       long[] bits) {
        public boolean has(int x, int y, int z) {
            int dx = x - min.getX(), dy = y - min.getY(), dz = z - min.getZ();
            if (dx < 0 || dy < 0 || dz < 0 || dx >= sx || dy >= sy || dz >= sz) {
                return false;
            }
            int index = dx + sx * (dz + sz * dy);
            int word = index >> 6;
            return word < bits.length && (bits[word] & (1L << (index & 63))) != 0;
        }

        /** Packs {@code cells} (all inside the given bounds). */
        public static long[] pack(Iterable<BlockPos> cells, BlockPos min, int sx, int sz) {
            BitSet set = new BitSet();
            for (BlockPos c : cells) {
                set.set((c.getX() - min.getX()) + sx * ((c.getZ() - min.getZ()) + sz * (c.getY() - min.getY())));
            }
            return set.toLongArray();
        }
    }

    /** A door between rooms (or onto the outside): shut, open inside its grace, or passing air. */
    public enum DoorState { SHUT, GRACE, FLOWING }

    public record Door(BlockPos pos, DoorState state) {
    }

    /** What kind of climate device sits at a cell. */
    public enum DeviceType { THERMOSTAT, THERMOMETER, VENTER, HEARTH, OTHER }

    public record Device(BlockPos pos, DeviceType type) {
    }

    /**
     * Where the zone's air gets out: the cell past the room's edge, the way it leaves the room ({@code from}, a
     * {@link net.minecraft.core.Direction} index, or -1 when the room just runs on past what a scan follows), and
     * whether it is open sky ({@code sky}) or a huge space (a cave, the world past the reach).
     */
    public record Leak(BlockPos cell, int from, boolean sky) {
    }

    /** One HVAC unit serving the zone, as the EFFICIENCY tab weighs it. */
    public record Unit(int tier, int motors, int valves, float coolHU, float heatHU, float auxHU, float maxWatts, float share) {
    }

    /**
     * What the EFFICIENCY tab works from: the zone's outside and target temperature, reading, air volume, its load
     * per degree (heated and cooled) and how much of it leaks, what holding the target takes (the model's hold plus
     * what the controller has learned), the zone's open venters, its Steam Hearths' top heat, its time constant, and
     * the units serving it with their share of this zone ({@link ThermostatAdvice}).
     */
    public record Analysis(float outsideC, float targetC, float readingC, int volume, float loadHeat, float loadCool,
                           float leakHeat, float leakCool, float holdHU, float trimHU, int venters, float hearthHU,
                           int tauTicks, List<Unit> units) {
        public static final Analysis NONE = new Analysis(Float.NaN, Float.NaN, Float.NaN, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
    }

    public static final Type<ThermostatMapPacket> TYPE = new Type<>(CreateInteroperable.rl("thermostat_map"));

    public static final StreamCodec<FriendlyByteBuf, ThermostatMapPacket> STREAM_CODEC =
            StreamCodec.of(ThermostatMapPacket::write, ThermostatMapPacket::read);

    private static void write(FriendlyByteBuf buf, ThermostatMapPacket p) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.rooms.size());
        for (Room r : p.rooms) {
            buf.writeEnum(r.kind);
            buf.writeUtf(r.owner, ThermostatBlockEntity.MAX_LABEL * 4);
            buf.writeVarInt(r.air);
            buf.writeFloat(r.temperatureC);
            buf.writeBlockPos(r.min);
            buf.writeVarInt(r.sx);
            buf.writeVarInt(r.sy);
            buf.writeVarInt(r.sz);
            buf.writeLongArray(r.bits);
        }
        buf.writeVarInt(p.doors.size());
        for (Door d : p.doors) {
            buf.writeBlockPos(d.pos);
            buf.writeEnum(d.state);
        }
        buf.writeVarInt(p.devices.size());
        for (Device d : p.devices) {
            buf.writeBlockPos(d.pos);
            buf.writeEnum(d.type);
        }
        buf.writeVarInt(p.leaks.size());
        for (Leak leak : p.leaks) {
            buf.writeBlockPos(leak.cell);
            buf.writeByte(leak.from);
            buf.writeBoolean(leak.sky);
        }
        Analysis a = p.analysis;
        buf.writeFloat(a.outsideC());
        buf.writeFloat(a.targetC());
        buf.writeFloat(a.readingC());
        buf.writeVarInt(a.volume());
        buf.writeFloat(a.loadHeat());
        buf.writeFloat(a.loadCool());
        buf.writeFloat(a.leakHeat());
        buf.writeFloat(a.leakCool());
        buf.writeFloat(a.holdHU());
        buf.writeFloat(a.trimHU());
        buf.writeVarInt(a.venters());
        buf.writeFloat(a.hearthHU());
        buf.writeVarInt(a.tauTicks());
        buf.writeVarInt(a.units().size());
        for (Unit u : a.units()) {
            buf.writeVarInt(u.tier());
            buf.writeVarInt(u.motors());
            buf.writeVarInt(u.valves());
            buf.writeFloat(u.coolHU());
            buf.writeFloat(u.heatHU());
            buf.writeFloat(u.auxHU());
            buf.writeFloat(u.maxWatts());
            buf.writeFloat(u.share());
        }
        buf.writeUtf(p.notice, 128);
    }

    private static ThermostatMapPacket read(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int n = buf.readVarInt();
        List<Room> rooms = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            rooms.add(new Room(buf.readEnum(Kind.class), buf.readUtf(ThermostatBlockEntity.MAX_LABEL * 4), buf.readVarInt(),
                    buf.readFloat(), buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readLongArray()));
        }
        n = buf.readVarInt();
        List<Door> doors = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            doors.add(new Door(buf.readBlockPos(), buf.readEnum(DoorState.class)));
        }
        n = buf.readVarInt();
        List<Device> devices = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            devices.add(new Device(buf.readBlockPos(), buf.readEnum(DeviceType.class)));
        }
        n = buf.readVarInt();
        List<Leak> leaks = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            leaks.add(new Leak(buf.readBlockPos(), buf.readByte(), buf.readBoolean()));
        }
        float outsideC = buf.readFloat(), targetC = buf.readFloat(), readingC = buf.readFloat();
        int volume = buf.readVarInt();
        float loadHeat = buf.readFloat(), loadCool = buf.readFloat(), leakHeat = buf.readFloat(), leakCool = buf.readFloat();
        float holdHU = buf.readFloat(), trimHU = buf.readFloat();
        int venters = buf.readVarInt();
        float hearthHU = buf.readFloat();
        int tau = buf.readVarInt();
        n = buf.readVarInt();
        List<Unit> units = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            units.add(new Unit(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat()));
        }
        Analysis analysis = new Analysis(outsideC, targetC, readingC, volume, loadHeat, loadCool, leakHeat, leakCool, holdHU,
                trimHU, venters, hearthHU, tau, units);
        return new ThermostatMapPacket(pos, rooms, doors, devices, leaks, analysis, buf.readUtf(128));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ThermostatMapPacket packet, IPayloadContext context) {
        ThermostatMapClient.accept(packet);
    }
}
