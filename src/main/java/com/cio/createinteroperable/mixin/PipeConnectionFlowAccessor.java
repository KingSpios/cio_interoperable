package com.cio.createinteroperable.mixin;

import com.simibubi.create.content.fluids.PipeConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Optional;

/** Lets {@code thermal.GasCollisions} drop one connection's flow (Create keeps it package-private). */
@Mixin(value = PipeConnection.class, remap = false)
public interface PipeConnectionFlowAccessor {
    @Accessor("flow")
    void cio$setFlow(Optional<PipeConnection.Flow> flow);
}
