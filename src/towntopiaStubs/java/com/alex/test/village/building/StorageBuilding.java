package com.alex.test.village.building;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Compile-only signature stub (never packaged). */
public class StorageBuilding extends Building {

    public List<BlockPos> findChestsWithItem(ServerLevel level, ItemStack wanted) {
        throw new AssertionError("stub");
    }

    public ItemStack peekItemFromChest(ServerLevel level, BlockPos pos, ItemStack wanted) {
        throw new AssertionError("stub");
    }

    public ItemStack withdrawItemFromChest(ServerLevel level, BlockPos pos, ItemStack wanted, int maxAmount) {
        throw new AssertionError("stub");
    }

    public boolean depositItems(ServerLevel level, ItemStack stack) {
        throw new AssertionError("stub");
    }
}
