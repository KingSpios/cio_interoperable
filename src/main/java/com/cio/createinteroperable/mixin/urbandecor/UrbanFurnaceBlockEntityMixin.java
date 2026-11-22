package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.grid.ForeignNodeNbt;
import com.mrcrayfish.furniture.refurbished.electricity.Connection;
import com.mrcrayfish.furniture.refurbished.electricity.IModuleNode;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Implements;
import org.spongepowered.asm.mixin.Interface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.HashSet;
import java.util.Set;

/**
 * Crayfish adapter for Urban Decor's microwave and stove &mdash; bolts {@code IModuleNode} onto
 * {@link UrbanFurnaceNodeMixin} and forwards power state to it, as {@code RadioBlockEntityMixin}
 * does for Beachparty's radio. The node's links are saved by {@link UrbanFurnaceNodeMixin}
 * through {@link ForeignNodeNbt} (its smoker block entity declares no node save method to inject into).
 * Applied only with Refurbished Furniture installed.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block_entity.entity.FurnaceDecorBlockEntity")
@Implements(@Interface(iface = IModuleNode.class, prefix = "imn$"))
public abstract class UrbanFurnaceBlockEntityMixin implements ForeignNodeNbt {

    @Unique private final Set<Connection> cioCf$conns = new HashSet<>();
    @Unique private final Set<BlockPos> cioCf$sources = new HashSet<>();

    @Unique
    private BlockEntity cioCf$be() {
        return (BlockEntity) (Object) this;
    }

    @Unique
    private ApplianceNode cioCf$node() {
        return (ApplianceNode) (Object) this;
    }

    @Unique
    private IModuleNode cioCf$imn() {
        return (IModuleNode) (Object) this;
    }

    public BlockPos imn$getNodePosition() { return cioCf$be().getBlockPos(); }
    public Level imn$getNodeLevel() { return cioCf$be().getLevel(); }
    public BlockEntity imn$getNodeOwner() { return cioCf$be(); }
    public Set<Connection> imn$getNodeConnections() { return this.cioCf$conns; }
    public Set<BlockPos> imn$getPowerSources() { return this.cioCf$sources; }
    public void imn$setNodeReceivingPower(boolean state) { cioCf$node().setApplianceReceivingPower(state); }
    public boolean imn$isNodeReceivingPower() { return cioCf$node().applianceReceivingPower(); }
    public boolean imn$isNodePowered() { return cioCf$node().appliancePowered(); }
    public void imn$setNodePowered(boolean powered) { cioCf$node().setAppliancePowered(powered); }
    /** A microwave sharing the block entity class is never a node. */
    public boolean imn$isNodeValid() { return cioCf$node().applianceValid(); }

    @Override
    public void cio$writeNodeNbt(CompoundTag tag) {
        cioCf$imn().writeNodeNbt(tag);
    }

    @Override
    public void cio$readNodeNbt(CompoundTag tag) {
        cioCf$imn().readNodeNbt(tag);
    }
}
