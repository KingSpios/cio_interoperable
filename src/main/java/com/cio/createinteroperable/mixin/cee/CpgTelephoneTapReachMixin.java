package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.telephone.cee.TelephoneDevice;
import com.cio.createinteroperable.telephone.cpg.CpgTelephoneBlockEntity;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The call-line half of the CPG Telephone's interoperable tap pin (the node itself is
 * {@link CpgTelephoneTapNodeMixin}): the phone reaches other phones over Electro Energetics
 * wire from tap node 2, exactly as the CEE and Interoperable phones do, besides over its
 * Power Grid tap.
 */
@Mixin(CpgTelephoneBlockEntity.class)
abstract class CpgTelephoneTapReachMixin {

    @Unique
    private boolean cio$nodesEnsured;

    @Inject(method = "ceeTapReaches", at = @At("HEAD"), cancellable = true, remap = false)
    private void cio$ceeTapReaches(BlockPos otherPos, CallbackInfoReturnable<Boolean> cir) {
        BlockEntity be = (BlockEntity) (Object) this;
        cir.setReturnValue(be.getLevel() instanceof ServerLevel server
                && TelephoneDevice.tapReaches(server, be.getBlockPos(), otherPos));
    }

    /**
     * CEE only learns a block's nodes from a block tick scheduled on placement, which
     * this Power Grid block doesn't schedule, so the phone registers its tap once itself
     * (as the computer link does for the signal nub; registering twice is harmless).
     */
    @Inject(method = "electricalTick", at = @At("TAIL"), remap = false)
    private void cio$ensureTapNode(CallbackInfo ci) {
        if (cio$nodesEnsured) {
            return;
        }
        BlockEntity be = (BlockEntity) (Object) this;
        if (be.getLevel() instanceof ServerLevel server) {
            BlockState state = be.getBlockState();
            if (state.getBlock() instanceof ElectricalDeviceBlock<?> device) {
                device.ensureNodesExist(server, be.getBlockPos(), state);
                cio$nodesEnsured = true;
            }
        }
    }
}
