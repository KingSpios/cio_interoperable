package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.common.world.chunk.TicketHelper;

import java.util.List;

/**
 * A Radio Telephone (or Radio Telephone Interconnect) set to "keep chunk loaded" holds its
 * own chunk loaded and ticking, so it can ring, answer, carry and stay on a call with nobody
 * nearby. The tickets are
 * NeoForge's forced chunks, owned by the phone's position: saved with the world, checked
 * when the world loads ({@link #validate}: dropped for a phone that is gone, unset, or when
 * the server turned {@code radioTelephone.allowChunkLoading} off), released when the phone
 * is broken or the option is unticked.
 */
public final class RadioChunkLoading {
    public static final TicketController CONTROLLER =
            new TicketController(CreateInteroperable.rl("radio_telephone"), RadioChunkLoading::validate);

    private RadioChunkLoading() {
    }

    public static void register(RegisterTicketControllersEvent event) {
        event.register(CONTROLLER);
    }

    /** True when the server lets phones load chunks. */
    public static boolean allowed() {
        return CIOConfig.RADIO_CHUNK_LOADING.get();
    }

    /** Holds (or lets go of) the chunk of the phone at {@code pos}. */
    static void hold(ServerLevel level, BlockPos pos, boolean hold) {
        CONTROLLER.forceChunk(level, pos, pos.getX() >> 4, pos.getZ() >> 4, hold, true);
    }

    private static void validate(ServerLevel level, TicketHelper tickets) {
        for (BlockPos owner : List.copyOf(tickets.getBlockTickets().keySet())) {
            boolean keeps = level.getBlockEntity(owner) instanceof RadioTelephoneBlockEntity phone ? phone.keepsChunkLoaded()
                    : level.getBlockEntity(owner) instanceof CommsRelayBlockEntity relay && relay.keepsChunkLoaded();
            if (!allowed() || !keeps) {
                tickets.removeAllTickets(owner);
            }
        }
    }
}
