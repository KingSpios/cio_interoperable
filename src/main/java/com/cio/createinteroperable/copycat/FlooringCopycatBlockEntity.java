package com.cio.createinteroperable.copycat;

import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;

/**
 * The Flooring Copycat's two copied blocks, one per half, each with the item it
 * was made from (as Create's {@code CopycatBlockEntity} keeps one). The client
 * model reads {@link #material} straight from the level when the chunk is
 * meshed, so this class never touches NeoForge's client-side model data types.
 */
public class FlooringCopycatBlockEntity extends SmartBlockEntity implements TransformableBlockEntity {
    /** The two halves of the block: y 0..8 px and y 8..16 px. */
    public enum Half {
        BOTTOM("Bottom"), TOP("Top");

        private final String tag;

        Half(String tag) {
            this.tag = tag;
        }

        /** The half a point at {@code y} (block-relative, 0..1) lies in. */
        public static Half at(double y) {
            return y >= 0.5 ? TOP : BOTTOM;
        }
    }

    private final BlockState[] materials = {CopycatPipeBlocks.copycatBase(), CopycatPipeBlocks.copycatBase()};
    private final ItemStack[] consumed = {ItemStack.EMPTY, ItemStack.EMPTY};

    public FlooringCopycatBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public BlockState material(Half half) {
        return materials[half.ordinal()];
    }

    public boolean hasCustomMaterial(Half half) {
        return !CopycatPipeBlocks.isCopycatBase(material(half));
    }

    public ItemStack consumedItem(Half half) {
        return consumed[half.ordinal()];
    }

    public void setMaterial(Half half, BlockState material, ItemStack item) {
        materials[half.ordinal()] = material;
        consumed[half.ordinal()] = item.copyWithCount(1);
        notifyUpdate();
    }

    /** Takes the half's block off; returns the item it was made from (may be empty). */
    public ItemStack clearMaterial(Half half) {
        ItemStack item = consumed[half.ordinal()];
        setMaterial(half, CopycatPipeBlocks.copycatBase(), ItemStack.EMPTY);
        return item;
    }

    /** Turns the half's block the next way round (a log's axis); false if it has no such property. */
    public boolean cycleMaterial(Half half) {
        BlockState material = material(half);
        BlockState cycled;
        if (material.hasProperty(BlockStateProperties.FACING)) {
            cycled = material.cycle(BlockStateProperties.FACING);
        } else if (material.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            cycled = material.setValue(BlockStateProperties.HORIZONTAL_FACING,
                    material.getValue(BlockStateProperties.HORIZONTAL_FACING).getClockWise());
        } else if (material.hasProperty(BlockStateProperties.AXIS)) {
            cycled = material.cycle(BlockStateProperties.AXIS);
        } else if (material.hasProperty(BlockStateProperties.HORIZONTAL_AXIS)) {
            cycled = material.cycle(BlockStateProperties.HORIZONTAL_AXIS);
        } else {
            return false;
        }
        materials[half.ordinal()] = cycled;
        notifyUpdate();
        return true;
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        for (int i = 0; i < materials.length; i++) {
            materials[i] = transform.apply(materials[i]);
        }
        notifyUpdate();
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        boolean changed = false;
        for (Half half : Half.values()) {
            int i = half.ordinal();
            BlockState previous = materials[i];
            consumed[i] = ItemStack.parseOptional(registries, tag.getCompound(half.tag + "Item"));
            BlockState material = tag.contains(half.tag + "Material")
                    ? NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound(half.tag + "Material"))
                    : CopycatPipeBlocks.copycatBase();
            materials[i] = material.isAir() ? CopycatPipeBlocks.copycatBase() : material;
            changed |= previous != materials[i];
        }
        if (clientPacket && changed && level != null) {
            // The model reads the materials when the chunk is meshed: re-mesh it.
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 8);
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        for (Half half : Half.values()) {
            write(tag, registries, half, consumed[half.ordinal()]);
        }
    }

    @Override
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        super.writeSafe(tag, registries);
        for (Half half : Half.values()) {
            ItemStack item = consumed[half.ordinal()];
            write(tag, registries, half, new ItemStack(item.getItemHolder(), item.getCount(), DataComponentPatch.EMPTY));
        }
    }

    private void write(CompoundTag tag, HolderLookup.Provider registries, Half half, ItemStack item) {
        tag.put(half.tag + "Item", item.saveOptional(registries));
        tag.put(half.tag + "Material", NbtUtils.writeBlockState(materials[half.ordinal()]));
    }
}
