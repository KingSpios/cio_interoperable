package com.cio.createinteroperable.thermal.climate;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Drives {@link RoomClimates} from the game's level events. Kept apart from it so this always-loaded subscriber
 * never links against the optional-mod helpers {@link RoomClimates} reaches behind its {@code Mods} checks.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class RoomClimateEvents {
    private RoomClimateEvents() {
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            RoomClimates.tickLevel(level);
            RoomClimateSync.tick(level);
        }
    }

    @SubscribeEvent
    static void onBlockBreak(BlockEvent.BreakEvent event) {
        RoomClimates.noteBlockChange(event.getLevel(), event.getPos());
    }

    @SubscribeEvent
    static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        RoomClimates.noteBlockChange(event.getLevel(), event.getPos());
    }

    /**
     * Any other block change that updates its neighbours (pistons, explosions, Create contraptions, fluids, other mods'
     * machines, commands): the rooms beside it look again within {@link ClimateBalance#PLUG_RESCAN_MIN_TICKS}, so the
     * slow periodic rescan is only a safety net. A handful of map lookups per update, and nothing without rooms.
     */
    @SubscribeEvent
    static void onNeighborNotify(BlockEvent.NeighborNotifyEvent event) {
        if (!event.getLevel().isClientSide()) {
            RoomClimates.noteBlockChange(event.getLevel(), event.getPos());
        }
    }

    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) {
            RoomClimates.forget(level);
        }
    }
}
