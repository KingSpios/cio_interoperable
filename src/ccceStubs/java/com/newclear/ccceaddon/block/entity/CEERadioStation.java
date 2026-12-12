package com.newclear.ccceaddon.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** COMPILE-ONLY STUB (see CEEPeripheralSource): one half of a Radio Modem. Signatures from its 1.0.0+314b2cb jar. */
public class CEERadioStation {
    private CEERadioStation() {
        throw new AssertionError("stub");
    }

    public int getChannel() {
        throw new AssertionError("stub");
    }

    public int getRfLevel() {
        throw new AssertionError("stub");
    }

    /** Present, live, has a TX antenna and isn't silent. */
    public boolean canTransmitRf() {
        throw new AssertionError("stub");
    }

    public List<Vec3> txWorld(ServerLevel level) {
        throw new AssertionError("stub");
    }

    public int half() {
        throw new AssertionError("stub");
    }

    /** Present, live, has an RX antenna and isn't silent. */
    public boolean canReceiveRf() {
        throw new AssertionError("stub");
    }

    public List<Vec3> rxWorld(ServerLevel level) {
        throw new AssertionError("stub");
    }

    public List<Vec3> rxAxes(ServerLevel level) {
        throw new AssertionError("stub");
    }

    /** Why the last transmit failed ("no_receiver", "rate_limited", ...), or null. */
    public String getLastError() {
        throw new AssertionError("stub");
    }

    public BlockPos getBlockPos() {
        throw new AssertionError("stub");
    }

    public Level level() {
        throw new AssertionError("stub");
    }

    /** Each TX antenna's beam axis, null for an omni antenna. */
    public List<Vec3> txAxes(ServerLevel level) {
        throw new AssertionError("stub");
    }

    /** Powered (feed above its activation voltage) and its switch on. */
    /** RX antennas on its signal in, TX antennas on its signal out, no computer: it relays what it hears. */
    public boolean isRepeater() {
        throw new AssertionError("stub");
    }

    public boolean isLive() {
        throw new AssertionError("stub");
    }

    /** Plays typed radio audio on its Signal pin's Electric Speakers by itself: RX antennas, speakers, no computer, no TX antenna. */
    public boolean isAutoSpeaker() {
        throw new AssertionError("stub");
    }

    public com.newclear.ccceaddon.util.CEERadioAudioSink audioSink() {
        throw new AssertionError("stub");
    }
}
