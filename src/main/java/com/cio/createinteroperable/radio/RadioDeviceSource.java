package com.cio.createinteroperable.radio;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import com.cio.createinteroperable.radio.RadioPlace;

/**
 * One family of radio devices (radio receivers, Radio Telephones, a modem's speakers): reports
 * its listeners and phones on a call at every scan of the reception engine
 * ({@code radio.reception.RadioReception}), and shows what came of it on its own blocks.
 * Registered once ({@code RadioReception.register}); the engine never needs to know what the
 * devices are.
 */
public interface RadioDeviceSource {

    /** Adds this family's listeners and phones on a call, as they are now. Server thread. */
    void collect(MinecraftServer server, AirBackend air, Scan scan);

    /**
     * The listener at {@code pos} changed channel or stopped listening since the last scan:
     * whatever it was playing from the old channel should stop. Reception's own record of
     * what it heard is already dropped.
     */
    default void retuned(ServerLevel level, BlockPos pos) {
    }

    /**
     * Whether the listener at {@code place} is, right now, still on and tuned to {@code channel}.
     * Checked before anything is played at it, so a receiver that was retuned, turned down,
     * switched off or broken since the last scan hears nothing from a transmission that was already in
     * flight. A device that cannot tell (a speaker fed through its radio) says yes.
     */
    default boolean stillOn(ServerLevel level, RadioPlace place, int channel) {
        return true;
    }

    /** After every scan: show what the listeners hear (block state, a visor, a "Noise" tag). */
    default void scanned(MinecraftServer server, ReceptionView reception) {
    }

    /** The server stopped: drop whatever was kept about its world. */
    default void reset() {
    }

    /** What {@link #collect} adds to. */
    interface Scan {
        void listener(RadioListener listener);

        void transmitter(CallTransmitter transmitter);
    }
}
