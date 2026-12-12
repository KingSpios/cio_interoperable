package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.thermal.climate.ClimateRoom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Thermostat's AUTO DOORS (MAP tab, on by default): every door, trapdoor and gate on the edge of the zone's rooms
 * that has stood open for {@link #CLOSE_AFTER_TICKS} closes by itself, so a door left open doesn't drain the zone.
 * Doors held open by redstone are left alone. Server only; one per thermostat. It reports how many doors it watches
 * and how long until the next one shuts ({@link #watched}, {@link #nextCloseTicks}), so the panel shows what it does.
 */
public final class AutoDoors {
    /** How long a door may stand open, ticks (4 s). */
    public static final int CLOSE_AFTER_TICKS = 80;
    /** How often the doors are looked at, ticks. */
    static final int POLL_TICKS = 5;

    /** When each open door was first seen open (game time). */
    private final Map<BlockPos, Long> openSince = new HashMap<>();
    private int watched;
    private int nextCloseTicks;

    /** Looks at the zone's doors; closes those open for long enough. Returns how many it closed. */
    int tick(ServerLevel level, List<ClimateRoom> zone, long now) {
        int closed = 0;
        Set<BlockPos> seen = new HashSet<>();
        int soonest = Integer.MAX_VALUE;
        for (ClimateRoom room : zone) {
            for (ClimateRoom.DoorLink link : room.links()) {
                BlockPos door = link.door();
                if (!seen.add(door) || !level.isLoaded(door)) {
                    continue;
                }
                BlockState state = level.getBlockState(door);
                if (!standsOpen(state)) {
                    openSince.remove(door);
                    continue;
                }
                long since = openSince.computeIfAbsent(door, d -> now);
                long left = CLOSE_AFTER_TICKS - (now - since);
                if (left <= 0) {
                    close(level, door, state);
                    openSince.remove(door);
                    closed++;
                } else {
                    soonest = (int) Math.min(soonest, left);
                }
            }
        }
        openSince.keySet().retainAll(seen);
        watched = seen.size();
        nextCloseTicks = soonest == Integer.MAX_VALUE ? 0 : soonest;
        return closed;
    }

    void clear() {
        openSince.clear();
        nextCloseTicks = 0;
    }

    /** Door blocks on the zone's edges at the last look (both halves of a door count). */
    int watched() {
        return watched;
    }

    /** Ticks until the next open door shuts, 0 when none is open. */
    int nextCloseTicks() {
        return nextCloseTicks;
    }

    /** Open, and not held open by redstone. */
    private static boolean standsOpen(BlockState state) {
        if (!state.hasProperty(BlockStateProperties.OPEN) || !state.getValue(BlockStateProperties.OPEN)) {
            return false;
        }
        return !state.hasProperty(BlockStateProperties.POWERED) || !state.getValue(BlockStateProperties.POWERED);
    }

    /**
     * Closes it as a hand would. Vanilla-style doors close both halves themselves; anything else with an {@code open}
     * property (trapdoors, gates, mods' doors and hatches) is set shut, the other half of a two-block one with it.
     */
    private static void close(ServerLevel level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof DoorBlock door) {
            door.setOpen(null, level, state, pos, false);
            return;
        }
        level.setBlock(pos, state.setValue(BlockStateProperties.OPEN, false), Block.UPDATE_ALL);
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            BlockPos other = pos.relative(state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER
                    ? Direction.UP : Direction.DOWN);
            BlockState otherState = level.getBlockState(other);
            if (otherState.is(block) && otherState.hasProperty(BlockStateProperties.OPEN)
                    && otherState.getValue(BlockStateProperties.OPEN)) {
                level.setBlock(other, otherState.setValue(BlockStateProperties.OPEN, false), Block.UPDATE_ALL);
            }
        }
        SoundEvent sound;
        if (block instanceof TrapDoorBlock) {
            sound = state.getSoundType() == SoundType.METAL ? SoundEvents.IRON_TRAPDOOR_CLOSE : SoundEvents.WOODEN_TRAPDOOR_CLOSE;
        } else if (block instanceof FenceGateBlock) {
            sound = SoundEvents.FENCE_GATE_CLOSE;
        } else {
            sound = state.getSoundType() == SoundType.METAL ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.WOODEN_DOOR_CLOSE;
        }
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 1.0f, level.getRandom().nextFloat() * 0.1f + 0.9f);
        level.gameEvent(null, GameEvent.BLOCK_CLOSE, pos);
    }
}
