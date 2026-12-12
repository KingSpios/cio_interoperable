package com.cio.createinteroperable.mixin.ccee;

import com.newclear.ccceaddon.block.entity.CEERadioStation;
import com.newclear.ccceaddon.util.CEERadioLink;
import dan200.computercraft.shared.computer.core.ServerComputer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;
import java.util.Map;

/**
 * A ComputerCraft CEE Addon Radio Modem half's private parts CIO's stations use to be heard
 * the way the addon's own modems are (read from its 1.0.0+314b2cb jar; {@code radio.ccee.CceeAir}):
 * the computers it hands what it hears to, its own delivery of one transmission (computers,
 * its speakers, its repeater queue) and the transmission ids it already took; its RX antennas,
 * for {@code CEERadioStationHeardMixin}; its speakers, for the radio hiss.
 */
@Mixin(value = CEERadioStation.class, remap = false)
public interface CEERadioStationAccessor {
    @Invoker("listeners")
    List<ServerComputer> cio$listeners(ServerLevel level);

    /**
     * Takes one transmission as heard from {@code from}: hands it to its computers, plays the
     * addon's typed audio on its speakers, queues a repeater's relay. {@code from} is charged the
     * send budget per computer unless {@code audio}; {@code origin} is only passed along.
     * Returns how many took it.
     */
    @Invoker("deliver")
    int cio$deliver(long now, CEERadioStation from, CEERadioStation origin, int senderId, CEERadioLink.Hop hop,
                    Object payload, String key, int kind, long id, int hops, boolean audio);

    /** Transmission ids it already took (id -> game time), so a relayed copy is dropped. */
    @Accessor("heardIds")
    Map<Long, Long> cio$heardIds();

    /** Its RX antennas and dishes, in the order its {@code rxWorld} measures hops against (Radio Goggles). */
    @Accessor("rxAntennas")
    List<BlockPos> cio$rxAntennas();

    /** The Electric Speakers on its Signal pin, as it last found them (radio hiss). */
    @Accessor("speakers")
    List<BlockPos> cio$speakers();
}
