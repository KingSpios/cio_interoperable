package com.newclear.ccceaddon.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** COMPILE-ONLY STUB (see CEEPeripheralSource): the addon's dish, for its aim. Signatures from its 1.0.0+314b2cb jar. */
public class CEERadioDishBlock extends Block {
    private CEERadioDishBlock() {
        super(null);
        throw new AssertionError("stub");
    }

    /** Where a dish's beam points; null for a block that isn't an aimed dish cell. */
    public static Direction aim(BlockState state) {
        throw new AssertionError("stub");
    }

    /** 1 for a small dish, 3 for a large one's core, 0 otherwise. */
    public static int size(BlockState state) {
        throw new AssertionError("stub");
    }
}
