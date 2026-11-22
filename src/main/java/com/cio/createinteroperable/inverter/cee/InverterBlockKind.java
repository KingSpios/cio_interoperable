package com.cio.createinteroperable.inverter.cee;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * What differs between the two inverter blocks that share one device, block entity, panel and
 * peripheral: the CIO Inverter ({@link InverterBlock}, 15 kW, the interconnect's box) and the
 * CEE Inverter ({@link CeeStyleInverterBlock}, 20 kW, the synchroscope's case).
 */
public interface InverterBlockKind {

    /** The rating: the most the three phases together deliver, watts. */
    double maxPower();

    /** What a click at {@code hit} on this block does (wiring, the frequency knob, the button, the panel). */
    InverterBlock.Zone zoneAt(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held);

    /** The rating of the inverter at {@code state}: its block's, else the CIO Inverter's. */
    static double maxPowerOf(BlockState state) {
        return state.getBlock() instanceof InverterBlockKind kind ? kind.maxPower() : InverterDevice.CIO_MAX_POWER;
    }

    /** The click zone at {@code hit}, or {@link InverterBlock.Zone#NONE} for a block that is no inverter. */
    static InverterBlock.Zone zoneOf(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held) {
        return state.getBlock() instanceof InverterBlockKind kind ? kind.zoneAt(state, pos, hit, held) : InverterBlock.Zone.NONE;
    }
}
