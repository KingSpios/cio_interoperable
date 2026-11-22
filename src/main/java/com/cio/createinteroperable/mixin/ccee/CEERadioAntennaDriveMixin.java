package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.goggles.ccee.RadioEmissions;
import com.newclear.ccceaddon.block.entity.CEERadioAntennaBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Notes every time a ComputerCraft CEE Addon antenna is driven (a modem or a Radio Telephone
 * transmitting through it, every tick it is on the air), so Radio Goggles can show it
 * radiating ({@link RadioEmissions}). Dishes have no lit state of their own, so this is the
 * one place both masts and dishes say they are on the air.
 */
@Mixin(value = CEERadioAntennaBlockEntity.class, remap = false)
abstract class CEERadioAntennaDriveMixin {

    @Inject(method = "drive", at = @At("HEAD"), require = 0)
    private void cio$onAir(CallbackInfo ci) {
        RadioEmissions.driven((CEERadioAntennaBlockEntity) (Object) this);
    }
}
