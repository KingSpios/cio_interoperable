package com.cio.createinteroperable.mixin.ccee;

import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Registers the Beachparty Radio's antenna pin ({@link BeachpartyRadioPinMixin}) with Electro
 * Energetics once per loaded radio, from its own ticker: CEE only learns a block's nodes from
 * a block tick scheduled on placement, which this block doesn't schedule (registering twice is
 * harmless, as for the CPG Telephone's tap).
 */
@Mixin(targets = "net.satisfy.beachparty.core.block.entity.RadioBlockEntity")
abstract class BeachpartyRadioNodesMixin {

    @Unique
    private static final Set<BlockEntity> CIO$ENSURED = Collections.newSetFromMap(new WeakHashMap<>());

    @Inject(method = "tick", at = @At("HEAD"), require = 0)
    private static void cio$ensurePin(Level level, BlockPos pos, @Coerce BlockEntity be, CallbackInfo ci) {
        if (!(level instanceof ServerLevel server) || CIO$ENSURED.contains(be)) {
            return;
        }
        BlockState state = be.getBlockState();
        if (state.getBlock() instanceof ElectricalDeviceBlock<?> device) {
            device.ensureNodesExist(server, pos, state);
            CIO$ENSURED.add(be);
        }
    }
}
