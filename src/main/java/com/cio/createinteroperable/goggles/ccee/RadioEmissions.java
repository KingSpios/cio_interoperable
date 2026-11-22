package com.cio.createinteroperable.goggles.ccee;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.goggles.RadioEmitter;
import com.cio.createinteroperable.goggles.RadioEmittersPacket;
import com.cio.createinteroperable.goggles.RadioGogglesItem;
import com.newclear.ccceaddon.block.CEERadioDishBlock;
import com.newclear.ccceaddon.block.CEERadioTxAntennaBlock;
import com.newclear.ccceaddon.block.entity.CEERadioAntennaBlockEntity;
import com.newclear.ccceaddon.util.CEEMonitorPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which ComputerCraft CEE Addon antennas are on the air, for Radio Goggles. Every antenna a
 * modem or a Radio Telephone transmits through is driven each tick it is on the air
 * ({@code CEERadioAntennaDriveMixin} notes it here). RX antennas and dishes are noted while
 * they actually catch something: the exact antenna a modem took a message on
 * ({@code CEERadioStationHeardMixin}), a Radio Telephone's RX antennas while it has signal on a
 * call or hears the air, a radio receiver's wired antennas while it hears a station. Every
 * {@value #SEND_EVERY_TICKS} ticks each player wearing the goggles is sent the ones within
 * {@value #RANGE} blocks noted in the last {@value #HOLD_TICKS} ticks (so a short burst still
 * shows a ring or two).
 *
 * <p>A TX mast radiates one ring sized by its height (1 section 1x1, 2 sections 2x2, 3 or more
 * 3x3), centred on the mast; every dish radiates the 3x3 ring. Rings travel toward the block's
 * front ({@code CEEMonitorPlacement.front}, a dish's aim). A receiving RX antenna gets the 1x1
 * ring, a receiving dish the 3x3, closing in on its front instead. Addon calls are fenced: if
 * its shape changes the goggles just stop showing rings.</p>
 */
public final class RadioEmissions {
    static final int HOLD_TICKS = 40;
    static final int SEND_EVERY_TICKS = 10;
    static final double RANGE = 80.0;
    private static final int MAX_MAST_SECTIONS = 8;

    /** Per dimension: antenna position &rarr; game time it was last driven. Drives may come off the server thread. */
    private static final Map<ResourceKey<Level>, Map<Long, Long>> DRIVEN = new ConcurrentHashMap<>();
    /** The same for RX antennas and dishes catching a signal. */
    private static final Map<ResourceKey<Level>, Map<Long, Long>> RECEIVING = new ConcurrentHashMap<>();

    private static boolean broken;

    private RadioEmissions() {
    }

    public static void driven(CEERadioAntennaBlockEntity antenna) {
        if (antenna.getLevel() instanceof ServerLevel level) {
            note(DRIVEN, level, antenna.getBlockPos());
        }
    }

    /** The RX antenna or dish at {@code pos} just caught a signal. */
    public static void received(ServerLevel level, BlockPos pos) {
        note(RECEIVING, level, pos);
    }

    public static void received(ServerLevel level, Collection<BlockPos> antennas) {
        for (BlockPos pos : antennas) {
            note(RECEIVING, level, pos);
        }
    }

    private static void note(Map<ResourceKey<Level>, Map<Long, Long>> map, ServerLevel level, BlockPos pos) {
        map.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>()).put(pos.asLong(), level.getGameTime());
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (broken || DRIVEN.isEmpty() && RECEIVING.isEmpty() || server.getTickCount() % SEND_EVERY_TICKS != 0) {
            return;
        }
        Map<ResourceKey<Level>, List<RadioEmitter>> byLevel = new HashMap<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!RadioGogglesItem.isWorn(player)) {
                continue;
            }
            ServerLevel level = player.serverLevel();
            List<RadioEmitter> all = byLevel.computeIfAbsent(level.dimension(), k -> emitters(level));
            List<RadioEmitter> near = new ArrayList<>();
            for (RadioEmitter emitter : all) {
                if (emitter.pos().closerToCenterThan(player.position(), RANGE)) {
                    near.add(emitter);
                }
            }
            if (near.isEmpty()) {
                continue;
            }
            if (near.size() > RadioEmittersPacket.MAX) {
                near.sort(Comparator.comparingDouble(e -> e.pos().distToCenterSqr(player.position())));
                near = near.subList(0, RadioEmittersPacket.MAX);
            }
            PacketDistributor.sendToPlayer(player, new RadioEmittersPacket(List.copyOf(near)));
        }
        // Forget antennas off the air, also in levels nobody is looking at.
        prune(server, DRIVEN);
        prune(server, RECEIVING);
    }

    private static void prune(MinecraftServer server, Map<ResourceKey<Level>, Map<Long, Long>> map) {
        // removeIf, not map.remove inside the loop: that threw ConcurrentModificationException.
        map.entrySet().removeIf(entry -> {
            ServerLevel level = server.getLevel(entry.getKey());
            if (level == null) {
                return true;
            }
            long cutoff = level.getGameTime() - HOLD_TICKS;
            entry.getValue().values().removeIf(at -> at < cutoff);
            return false;
        });
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        DRIVEN.clear();
        RECEIVING.clear();
    }

    private static List<RadioEmitter> emitters(ServerLevel level) {
        List<RadioEmitter> out = new ArrayList<>();
        long cutoff = level.getGameTime() - HOLD_TICKS;
        try {
            for (Map.Entry<Long, Long> entry : DRIVEN.getOrDefault(level.dimension(), Map.of()).entrySet()) {
                if (entry.getValue() >= cutoff) {
                    emittersAt(level, BlockPos.of(entry.getKey()), out);
                }
            }
            for (Map.Entry<Long, Long> entry : RECEIVING.getOrDefault(level.dimension(), Map.of()).entrySet()) {
                if (entry.getValue() >= cutoff) {
                    receiverAt(level, BlockPos.of(entry.getKey()), out);
                }
            }
        } catch (LinkageError | RuntimeException e) {
            broken = true;
            DRIVEN.clear();
            RECEIVING.clear();
            CreateInteroperable.LOGGER.warn("ComputerCraft CEE Addon changed shape: Radio Goggles can no longer show "
                    + "antennas on the air", e);
        }
        return out;
    }

    private static void emittersAt(ServerLevel level, BlockPos pos, List<RadioEmitter> out) {
        if (!level.isLoaded(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        int phase = Long.hashCode(pos.asLong() * 0x9E3779B97F4A7C15L) & 0xFFFF;
        if (block instanceof CEERadioDishBlock) {
            // Only a small dish (cell 0) or a large dish's core (cell 10) is cabled, so only they get driven.
            // Every dish radiates the 3x3 ring, from its face (a large dish's bowl is the block in front of its core).
            int size = CEERadioDishBlock.size(state);
            Direction aim = CEERadioDishBlock.aim(state);
            if (aim != null && size > 0) {
                float face = size >= 3 ? 1.0f : 0.5f;
                out.add(new RadioEmitter(pos, new Vector3f(aim.step()).mul(face), aim, 3, phase, false));
            }
        } else if (block instanceof CEERadioTxAntennaBlock) {
            Mast mast = mast(level, pos, state);
            out.add(new RadioEmitter(mast.bottom, mast.centre, CEEMonitorPlacement.front(state), Math.min(mast.length, 3), phase, false));
        }
    }

    /** A receiving RX antenna (1x1 ring) or dish (3x3, at its face): rings close in on its front. */
    private static void receiverAt(ServerLevel level, BlockPos pos, List<RadioEmitter> out) {
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof CEERadioAntennaBlockEntity antenna)
                || antenna.isTransmitter()) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        int phase = Long.hashCode(pos.asLong() * 0xC2B2AE3D27D4EB4FL) & 0xFFFF;
        if (antenna.isDirectional()) {
            int size = CEERadioDishBlock.size(state);
            Direction aim = CEERadioDishBlock.aim(state);
            if (aim != null && size > 0) {
                float face = size >= 3 ? 1.0f : 0.5f;
                out.add(new RadioEmitter(pos, new Vector3f(aim.step()).mul(face), aim, 3, phase, true));
            }
        } else {
            out.add(new RadioEmitter(pos, new Vector3f(), CEEMonitorPlacement.front(state), 1, phase, true));
        }
    }

    /** A stacked TX mast: its bottom section, how many sections, and its middle relative to the bottom's centre. */
    private record Mast(BlockPos bottom, int length, Vector3f centre) {
    }

    /**
     * The whole mast {@code pos} belongs to, by its sections' {@code section} property
     * (single / bottom / middle / top; read by name, so no addon enum is needed). The modem
     * drives the bottom section (its signal pin), but any section works.
     */
    private static Mast mast(ServerLevel level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        Direction up = CEERadioTxAntennaBlock.mastUp(state);
        BlockPos bottom = pos;
        for (int i = 0; i < MAX_MAST_SECTIONS && upperSection(level, bottom, block); i++) {
            bottom = bottom.relative(up.getOpposite());
        }
        if (!level.getBlockState(bottom).is(block)) {
            bottom = pos;
        }
        int length = 1;
        if ("bottom".equals(section(level.getBlockState(bottom)))) {
            BlockPos at = bottom.relative(up);
            while (length < MAX_MAST_SECTIONS && upperSection(level, at, block)) {
                length++;
                if ("top".equals(section(level.getBlockState(at)))) {
                    break;
                }
                at = at.relative(up);
            }
        }
        // 2 tall: the 2x2 ring centred between the sections; 3 or more: the 3x3 ring, centred on the mast.
        return new Mast(bottom, length, new Vector3f(up.step()).mul((length - 1) / 2.0f));
    }

    private static boolean upperSection(ServerLevel level, BlockPos at, Block block) {
        if (!level.isLoaded(at)) {
            return false;
        }
        BlockState state = level.getBlockState(at);
        String section = section(state);
        return state.is(block) && ("middle".equals(section) || "top".equals(section));
    }

    private static String section(BlockState state) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty("section");
        return property != null && state.getValue(property) instanceof StringRepresentable value
                ? value.getSerializedName() : "single";
    }
}
