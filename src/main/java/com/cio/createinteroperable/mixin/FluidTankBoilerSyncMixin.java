package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.thermal.steam.RemoteEngineLedger;
import com.simibubi.create.content.fluids.tank.BoilerData;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carries the server's pipe-fed Steam Engine load (see {@link RemoteEngineLedger})
 * to the client in the tank's own update packet, so the client boiler — its
 * goggle readout and the client-side engine maths — sees the same engines the
 * server counts. Client packets only: never written to the save. The boiler
 * re-sends itself every few ticks while active, which keeps this current.
 */
@Mixin(FluidTankBlockEntity.class)
public abstract class FluidTankBoilerSyncMixin {
    @Shadow
    public BoilerData boiler;

    @Inject(method = "write", at = @At("TAIL"), require = 1)
    private void createinteroperable$writeRemoteEngines(CompoundTag compound, HolderLookup.Provider registries,
                                                        boolean clientPacket, CallbackInfo ci) {
        if (!clientPacket || boiler == null) {
            return;
        }
        RemoteEngineLedger ledger = (RemoteEngineLedger) boiler;
        compound.putFloat("CioRemoteEngineLoad", ledger.createinteroperable$remoteLoad());
        compound.putInt("CioRemoteEngineCount", ledger.createinteroperable$remoteEngineCount());
        compound.putInt("CioPipeEngineCount", ledger.createinteroperable$pipeEngineCount());
    }

    @Inject(method = "read", at = @At("TAIL"), require = 1)
    private void createinteroperable$readRemoteEngines(CompoundTag compound, HolderLookup.Provider registries,
                                                       boolean clientPacket, CallbackInfo ci) {
        if (!clientPacket || boiler == null) {
            return;
        }
        ((RemoteEngineLedger) boiler).createinteroperable$setSyncedRemote(
                compound.getFloat("CioRemoteEngineLoad"), compound.getInt("CioRemoteEngineCount"),
                compound.getInt("CioPipeEngineCount"));
    }
}
