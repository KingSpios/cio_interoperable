package com.cio.createinteroperable.embedded;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The block an Embedded Connector's walls copy, and the item it was given as,
 * held by both grids' block entities (they can't share a base class: the CPG
 * one must be a Power Grid block entity). Polished andesite until a block is
 * used on it; that one is returned when another replaces it or it's wrenched off.
 */
public final class EmbeddedCasing {
    private BlockState material = defaultMaterial();
    private ItemStack consumedItem = ItemStack.EMPTY;

    /** What the block entities holding a casing provide. */
    public interface Holder {
        EmbeddedCasing casing();

        /** Saves and syncs the block entity after its casing changed. */
        void casingChanged();
    }

    public static BlockState defaultMaterial() {
        return Blocks.POLISHED_ANDESITE.defaultBlockState();
    }

    public BlockState material() {
        return material;
    }

    public ItemStack consumedItem() {
        return consumedItem;
    }

    public boolean hasCustomMaterial() {
        return material != defaultMaterial();
    }

    public void set(BlockState material, ItemStack consumed) {
        this.material = material;
        this.consumedItem = consumed.copyWithCount(1);
    }

    public void clear() {
        set(defaultMaterial(), ItemStack.EMPTY);
    }

    /** Turns the material the next way round (a log's axis, a furnace's face); false if it has no such property. */
    public boolean cycle() {
        if (material.hasProperty(BlockStateProperties.FACING)) {
            material = material.cycle(BlockStateProperties.FACING);
        } else if (material.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            material = material.setValue(BlockStateProperties.HORIZONTAL_FACING,
                    material.getValue(BlockStateProperties.HORIZONTAL_FACING).getClockWise());
        } else if (material.hasProperty(BlockStateProperties.AXIS)) {
            material = material.cycle(BlockStateProperties.AXIS);
        } else if (material.hasProperty(BlockStateProperties.HORIZONTAL_AXIS)) {
            material = material.cycle(BlockStateProperties.HORIZONTAL_AXIS);
        } else {
            return false;
        }
        return true;
    }

    /** Reads the casing; true if the material changed (the client then re-meshes the block). */
    public boolean read(CompoundTag tag, HolderLookup.Provider registries) {
        BlockState previous = material;
        consumedItem = ItemStack.parseOptional(registries, tag.getCompound("Item"));
        material = tag.contains("Material")
                ? NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("Material"))
                : defaultMaterial();
        if (material.isAir()) {
            material = defaultMaterial();
        }
        return previous != material;
    }

    public void write(CompoundTag tag, HolderLookup.Provider registries) {
        write(tag, registries, consumedItem);
    }

    /** For schematics: the item without its components. */
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        write(tag, registries, new ItemStack(consumedItem.getItemHolder(), consumedItem.getCount(), DataComponentPatch.EMPTY));
    }

    private void write(CompoundTag tag, HolderLookup.Provider registries, ItemStack item) {
        tag.put("Item", item.saveOptional(registries));
        tag.put("Material", NbtUtils.writeBlockState(material));
    }
}
