package com.newclear.ccceaddon.util;

import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.Collection;
import java.util.function.Supplier;

/**
 * COMPILE-ONLY STUB (see CEEPeripheralSource): mounts one peripheral on a free side of
 * every computer it is given, the way the addon's own speakers appear in
 * {@code peripheral.getNames()}.
 */
public final class CEEPeripheralAttachments {
    public CEEPeripheralAttachments(Supplier<BlockPos> owner) {
        throw new AssertionError("stub");
    }

    public void reconcile(ServerLevel level, IPeripheral peripheral, Collection<CEEHostRef> hosts) {
        throw new AssertionError("stub");
    }

    public void detachAll() {
        throw new AssertionError("stub");
    }
}
