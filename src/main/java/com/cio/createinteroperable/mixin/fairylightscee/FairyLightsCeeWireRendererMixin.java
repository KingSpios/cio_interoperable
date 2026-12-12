package com.cio.createinteroperable.mixin.fairylightscee;

import com.cio.createinteroperable.fairylights.cee.FairyLightsCeeWireTypes;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNodeConnection;
import com.george_vi.electroenergetics.simulation.infrastructure.WireData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The hidden wires inside a Fairy Lights string never reach the client's wire list, so they are
 * not drawn and no wire tool (cutters, clamp meter, dye) can hover or cut them. Fairy Lights draws
 * the string itself; a wire cutter on the string cuts the string.
 */
@Mixin(targets = "com.george_vi.electroenergetics.client.WireRenderer", remap = false)
abstract class FairyLightsCeeWireRendererMixin {
    @Inject(method = "addConnection", at = @At("HEAD"), cancellable = true, remap = false)
    private static void cio$hideStringInternals(InWorldNodeConnection connection, WireData data, CallbackInfo ci) {
        if (data != null && FairyLightsCeeWireTypes.isInternal(data.wireType())) {
            ci.cancel();
        }
    }
}
