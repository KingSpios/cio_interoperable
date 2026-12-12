package com.cio.createinteroperable.compat;

import com.mrcrayfish.furniture.refurbished.block.BasinBlock;
import com.mrcrayfish.furniture.refurbished.block.KitchenSinkBlock;
import com.mrcrayfish.furniture.refurbished.blockentity.fluid.FluidContainer;
import com.mrcrayfish.furniture.refurbished.blockentity.fluid.IFluidContainerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

/** The Refurbished-typed half of {@link TowntopiaWater}: only called once a Refurbished block id has matched. */
final class TowntopiaRefurbishedSinks {
    private TowntopiaRefurbishedSinks() {
    }

    static boolean isSink(BlockState state) {
        return state.getBlock() instanceof KitchenSinkBlock || state.getBlock() instanceof BasinBlock;
    }

    static long mb(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof IFluidContainerBlock block) {
            FluidContainer tank = block.getFluidContainer();
            if (tank.getStoredFluid() == Fluids.WATER) {
                return tank.getStoredAmount();
            }
        }
        return 0L;
    }

    static boolean draw(Level level, BlockPos pos, int mb) {
        if (mb(level, pos) < mb || !(level.getBlockEntity(pos) instanceof IFluidContainerBlock block)) {
            return false;
        }
        block.getFluidContainer().pull(mb, false);
        return true;
    }
}
