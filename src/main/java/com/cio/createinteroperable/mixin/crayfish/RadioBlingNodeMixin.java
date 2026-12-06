package com.cio.createinteroperable.mixin.crayfish;

import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.radio.receiver.ReceiverDevice;
import com.mrcrayfish.furniture.refurbished.electricity.Connection;
import com.mrcrayfish.furniture.refurbished.electricity.IModuleNode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Implements;
import org.spongepowered.asm.mixin.Interface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;
import java.util.Set;

/**
 * Re-attaches MrCrayfish's {@code IModuleNode} to CIO's Bling Radio when Refurbished Furniture is
 * installed, forwarding power to its {@link ApplianceNode} half (the shape of
 * {@link IdenTelephoneNodeMixin}). Its links live here then, so {@code kitLinked} (whether the
 * radio is on a Power Kit network, which hides its supply pins) is answered from them. Named by
 * string: the radio only exists with the ComputerCraft CEE addon.
 */
@Mixin(targets = "com.cio.createinteroperable.radio.bling.ccee.RadioBlingBlockEntity")
@Implements(@Interface(iface = IModuleNode.class, prefix = "imn$"))
public abstract class RadioBlingNodeMixin {

    @Unique
    private final Set<Connection> cio$connections = new HashSet<>();
    @Unique
    private final Set<BlockPos> cio$powerSources = new HashSet<>();

    @Unique
    private BlockEntity cio$be() {
        return (BlockEntity) (Object) this;
    }

    @Unique
    private ApplianceNode cio$node() {
        return (ApplianceNode) (Object) this;
    }

    @Unique
    private IModuleNode cio$imn() {
        return (IModuleNode) (Object) this;
    }

    public BlockPos imn$getNodePosition() { return cio$be().getBlockPos(); }
    public Level imn$getNodeLevel() { return cio$be().getLevel(); }
    public BlockEntity imn$getNodeOwner() { return cio$be(); }
    public Set<Connection> imn$getNodeConnections() { return this.cio$connections; }
    public Set<BlockPos> imn$getPowerSources() { return this.cio$powerSources; }
    public void imn$setNodeReceivingPower(boolean state) { cio$node().setApplianceReceivingPower(state); }
    public boolean imn$isNodeReceivingPower() { return cio$node().applianceReceivingPower(); }
    public boolean imn$isNodePowered() { return cio$node().appliancePowered(); }
    public void imn$setNodePowered(boolean powered) { cio$node().setAppliancePowered(powered); }
    public AABB imn$getNodeInteractBox() { return cio$node().applianceNodeBox(); }

    /**
     * Client-side overlay check: "Missing power" only when the radio has none at all. Wired power
     * counts as much as a kit's (the block entity syncs its answer for the client).
     */
    public boolean imn$isNodeInPowerableNetwork() {
        return ((ReceiverDevice) (Object) this).receiverPowered();
    }

    public void imn$moduleTick(Level level) {
        if (level.isClientSide) {
            return;
        }
        cio$node().reconcileAppliancePower();
        cio$node().setApplianceReceivingPower(false);
    }

    @Inject(method = "kitLinked", at = @At("HEAD"), cancellable = true, remap = false)
    private void cio$kitLinked(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(!this.cio$connections.isEmpty());
    }

    @Inject(method = "read", at = @At("TAIL"))
    private void cio$readNode(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        cio$imn().readNodeNbt(tag);
    }

    @Inject(method = "write", at = @At("TAIL"))
    private void cio$writeNode(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        cio$imn().writeNodeNbt(tag);
    }
}
