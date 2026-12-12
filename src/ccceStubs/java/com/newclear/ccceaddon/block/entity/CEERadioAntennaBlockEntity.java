package com.newclear.ccceaddon.block.entity;

import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * COMPILE-ONLY STUB (see CEEPeripheralSource): the addon's radio antenna block entity,
 * shared by its TX antenna, RX antenna and dishes. Signatures from its 1.0.0+314b2cb jar.
 */
public class CEERadioAntennaBlockEntity extends BlockEntity {
    private CEERadioAntennaBlockEntity() {
        super(null, null, null);
        throw new AssertionError("stub");
    }

    public boolean isTransmitter() {
        throw new AssertionError("stub");
    }

    /** A dish: aimed, and a transmitter whichever modem pin it is cabled to. */
    public boolean isDirectional() {
        throw new AssertionError("stub");
    }

    public int dishSize() {
        throw new AssertionError("stub");
    }

    /** Lights a TX antenna for 5 ticks (its POWERED state), as a transmitting modem does every tick. */
    public void drive() {
        throw new AssertionError("stub");
    }
}
