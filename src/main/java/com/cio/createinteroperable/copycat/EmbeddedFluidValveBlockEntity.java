package com.cio.createinteroperable.copycat;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.pipe.PipeKind;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.fluids.pipes.valve.FluidValveBlock;
import com.simibubi.create.content.fluids.pipes.valve.FluidValveBlockEntity;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Create's Fluid Valve block entity (the pointer, the open/closed state, the flow
 * gate) plus what the casing round it remembers: the pipe kind, the block it
 * copies and the item that block came from, exactly as
 * {@link CopycatEncasedPipeBlockEntity} keeps them.
 */
public class EmbeddedFluidValveBlockEntity extends FluidValveBlockEntity implements PipeCasing, IHaveGoggleInformation {
    private PipeKind pipe = PipeKind.COPPER;
    private BlockState material = CopycatPipeBlocks.copycatBase();
    private ItemStack consumedItem = ItemStack.EMPTY;

    public EmbeddedFluidValveBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public PipeKind pipe() {
        return pipe;
    }

    @Override
    public BlockState material() {
        return material;
    }

    public ItemStack consumedItem() {
        return consumedItem;
    }

    /** Takes over the casing of the pipe this valve replaces. */
    public void adopt(PipeKind pipe, BlockState material, ItemStack consumedItem) {
        this.pipe = pipe;
        this.material = material;
        this.consumedItem = consumedItem.copy();
        notifyUpdate();
    }

    /** The goggle tooltip: the block's name and whether the valve lets fluid through. */
    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean open = getBlockState().getValue(FluidValveBlock.ENABLED);
        CreateLang.builder()
                .add(getBlockState().getBlock().getName().withStyle(ChatFormatting.WHITE))
                .forGoggles(tooltip);
        CreateLang.builder()
                .add(Lang.component(open ? "goggle.embedded_valve.open" : "goggle.embedded_valve.closed")
                        .withStyle(open ? ChatFormatting.GREEN : ChatFormatting.RED))
                .forGoggles(tooltip, 1);
        return true;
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
