package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.radio.ccee.RadioHiss;
import com.newclear.ccceaddon.block.entity.CEERadioStation;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A ComputerCraft CEE Addon Radio Modem half playing radio on its speakers by itself hisses
 * between transmissions ({@link RadioHiss}), checked from its own server tick (package-private
 * {@code serverTick}, read from its 1.0.0+314b2cb jar).
 */
@Mixin(value = CEERadioStation.class, remap = false)
abstract class CEERadioStationHissMixin {

    @Unique
    private long cio$lastAudio = Long.MIN_VALUE / 2;

    @Inject(method = "serverTick", at = @At("TAIL"), require = 0)
    private void cio$hiss(ServerLevel level, CallbackInfo ci) {
        cio$lastAudio = RadioHiss.stationTick(level, (CEERadioStation) (Object) this, cio$lastAudio);
    }
}
