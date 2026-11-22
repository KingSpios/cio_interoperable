package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.goggles.ccee.RadioEmissions;
import com.newclear.ccceaddon.block.entity.CEERadioStation;
import com.newclear.ccceaddon.util.CEERadioLink;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Radio Goggles see a ComputerCraft CEE Addon Radio Modem's RX antenna catch a message: the
 * sending half calls the private {@code deliver} on every listening half it reaches, on that
 * listener, with the hop whose {@code rx} indexes the listener's own {@code rxAntennas} (its
 * {@code rxWorld}, which the hop was measured against, maps that list one to one; read from
 * its 1.0.0+314b2cb jar). That one antenna is noted as receiving ({@link RadioEmissions}).
 */
@Mixin(value = CEERadioStation.class, remap = false)
abstract class CEERadioStationHeardMixin {

    @Inject(method = "deliver", at = @At("HEAD"), require = 0)
    private void cio$antennaCaughtIt(long now, CEERadioStation from, CEERadioStation origin, int senderId,
                                     CEERadioLink.Hop hop, Object payload, String key, int kind, long id, int hops,
                                     boolean multicast, CallbackInfoReturnable<Integer> cir) {
        CEERadioStation self = (CEERadioStation) (Object) this;
        if (hop == null || !(self.level() instanceof ServerLevel level)) {
            return;
        }
        List<BlockPos> antennas = ((CEERadioStationAccessor) self).cio$rxAntennas();
        if (antennas != null && hop.rx() >= 0 && hop.rx() < antennas.size()) {
            RadioEmissions.received(level, antennas.get(hop.rx()));
        }
    }
}
