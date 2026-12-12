package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.radio.ccee.CceeAir;
import com.newclear.ccceaddon.block.entity.CEERadioStation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * CIO's radios hear the addon's air: after a ComputerCraft CEE Addon Radio Modem half sends
 * (its private {@code radiateOnce}, which also carries a repeater's relays), the message goes
 * on CIO's air as well ({@link CceeAir#modemSent}), and the CIO devices that took it as
 * addressed to them (Radio Telephones) count toward what the computer's {@code transmit} returns.
 */
@Mixin(value = CEERadioStation.class, remap = false)
abstract class CEERadioStationAirMixin {

    @Inject(method = "radiateOnce", at = @At("RETURN"), cancellable = true, require = 0)
    private void cio$onCioAir(int senderId, Object payload, String key, long id, int hops, boolean relay,
                                  CEERadioStation origin, CallbackInfoReturnable<Integer> cir) {
        int sent = cir.getReturnValueI();
        int took = CceeAir.modemSent((CEERadioStation) (Object) this, senderId, payload, key, id, sent);
        if (took > 0) {
            cir.setReturnValue(sent + took);
        }
    }
}
