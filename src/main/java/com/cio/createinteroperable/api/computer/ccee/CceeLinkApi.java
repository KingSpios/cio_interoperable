package com.cio.createinteroperable.api.computer.ccee;

import com.cio.createinteroperable.api.computer.ComputerLink;
import com.cio.createinteroperable.computer.ccee.CceeComputerLinks;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;
import java.util.function.Function;

/**
 * The ComputerCraft CEE Addon side of computer links: a block becomes a peripheral over a Peripheral
 * Cable. Loads only with CC: Tweaked, the addon and Electro Energetics; call it from code gated on them.
 */
public final class CceeLinkApi {
    private CceeLinkApi() {
    }

    /**
     * Adds a link factory: for a block entity it serves, return {@code new CceeLink(be, peripheral, signalNode)},
     * otherwise null. Register once during mod construction.
     */
    public static void register(Function<SmartBlockEntity, ComputerLink> factory) {
        CceeComputerLinks.register(factory);
    }

    /** The block's peripheral, for a {@code PeripheralSource} mixin; null when it has none. */
    @Nullable
    public static IPeripheral peripheral(BlockEntity be) {
        return CceeComputerLinks.peripheral(be);
    }

    /** Whether the block's link is live (powered and cabled). */
    public static boolean isLive(BlockEntity be) {
        return CceeComputerLinks.isLive(be);
    }

    /** The name the block's peripheral shows on the cable. */
    public static String sourceName(BlockEntity be) {
        return CceeComputerLinks.sourceName(be);
    }
}
