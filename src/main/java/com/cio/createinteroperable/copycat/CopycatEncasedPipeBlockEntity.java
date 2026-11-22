package com.cio.createinteroperable.copycat;

import com.cio.createinteroperable.pipe.PipeKind;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.fluids.pipes.FluidPipeBlockEntity;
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

/**
 * Create's own pipe block entity (fluid transport, unchanged) that also
 * remembers which {@link PipeKind} is inside, the block the casing copies and
 * the item it was made from, as Create's {@code CopycatBlockEntity} does. Used
 * by the Copycat Encased Pipe, and by the Steam Engine pipe for the pipe kind
 * only. The client model reads {@link #material()} straight from the level when
 * the chunk is meshed, so this class never touches NeoForge's client-side model
 * data types.
 */
public class CopycatEncasedPipeBlockEntity extends FluidPipeBlockEntity implements PipeCasing {
    private PipeKind pipe = PipeKind.COPPER;
    private BlockState material = CopycatPipeBlocks.copycatBase();
    private ItemStack consumedItem = ItemStack.EMPTY;

    public CopycatEncasedPipeBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** The kind of pipe inside: what the casing gives back, and how its openings look. */
    @Override
    public PipeKind pipe() {
        return pipe;
    }

    public void setPipe(PipeKind pipe) {
        this.pipe = pipe;
        notifyUpdate();
    }

    @Override
    public BlockState material() {
        return material;
    }

    public boolean hasCustomMaterial() {
        return !CopycatPipeBlocks.isCopycatBase(material);
    }

    public ItemStack consumedItem() {
        return consumedItem;
    }

    public void setMaterial(BlockState material, ItemStack consumed) {
        this.material = material;
        this.consumedItem = consumed.copyWithCount(1);
        notifyUpdate();
    }

    public void clearMaterial() {
        setMaterial(CopycatPipeBlocks.copycatBase(), ItemStack.EMPTY);
    }

    /** Turns the material the next way round (a log's axis, a furnace's face); false if it has no such property. */
    public boolean cycleMaterial() {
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
        material = cycled;
        notifyUpdate();
        return true;
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        super.transform(be, transform);
        material = transform.apply(material);
        notifyUpdate();
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        BlockState previous = material;
        PipeKind previousPipe = pipe;
        pipe = PipeKind.byName(tag.getString("Pipe"));
        consumedItem = ItemStack.parseOptional(registries, tag.getCompound("Item"));
        material = tag.contains("Material")
                ? NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("Material"))
                : CopycatPipeBlocks.copycatBase();
        if (material.isAir()) {
            material = CopycatPipeBlocks.copycatBase();
        }
        if (clientPacket && (previous != material || previousPipe != pipe) && level != null) {
            // The model reads the material when the chunk is meshed: re-mesh it.
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 8);
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        write(tag, registries, consumedItem);
    }

    @Override
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        super.writeSafe(tag, registries);
        write(tag, registries, new ItemStack(consumedItem.getItemHolder(), consumedItem.getCount(), DataComponentPatch.EMPTY));
    }

    private void write(CompoundTag tag, HolderLookup.Provider registries, ItemStack item) {
        tag.putString("Pipe", pipe.getSerializedName());
        tag.put("Item", item.saveOptional(registries));
        tag.put("Material", NbtUtils.writeBlockState(material));
    }
}
