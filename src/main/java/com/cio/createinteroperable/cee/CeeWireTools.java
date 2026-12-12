package com.cio.createinteroperable.cee;

import com.george_vi.electroenergetics.content.bundled_wire.BundledWireItem;
import com.george_vi.electroenergetics.content.wire_spool.EmptySpoolItem;
import com.george_vi.electroenergetics.content.wire_spool.HangingWireSpoolItem;
import com.george_vi.electroenergetics.content.wire_spool.WireSpoolItem;
import net.minecraft.world.item.ItemStack;

/** Electro Energetics' wiring tools: a click with one is for a node, never for the block's own use. */
public final class CeeWireTools {

    private CeeWireTools() {
    }

    /** A wire spool (the ComputerCraft CEE Addon's Peripheral Cable spool is one too), an empty spool, hanging wire or bundled wire. */
    public static boolean isWireTool(ItemStack stack) {
        return stack.getItem() instanceof WireSpoolItem || stack.getItem() instanceof EmptySpoolItem
                || stack.getItem() instanceof HangingWireSpoolItem || stack.getItem() instanceof BundledWireItem;
    }
}
