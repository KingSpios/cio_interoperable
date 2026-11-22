package com.cio.createinteroperable.radio;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;

/**
 * One message that went on the air from a transmitter the backend knows (a Radio Modem half,
 * or a repeater passing it on): what {@link RadioAir#heard} hands to every
 * {@link TransmissionHandler}.
 *
 * @param origin   the transmitter's block
 * @param senderId the computer that sent it (a Radio Telephone's own negative station id)
 * @param id       the transmission's id: the same for every relayed copy, 0 when unknown
 * @param payload  the message, as Lua tables arrive in Java
 */
public record Transmission(ServerLevel level, BlockPos origin, int channel, Antennas tx, int rfLevel, int senderId,
                           long id, Map<?, ?> payload) {
}
