package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.grid.GridStandard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Grid standard on the addon block entities' power gates: each decides "powered" from its device's
 * supply with the inlined ACTIVATION (110 V) / DROPOUT (95 V) constants in its tick. Also the rack
 * bus's assumed 120 V ({@code CEERackBus#refresh}). Those are the only 110 / 95 / 120 literals in
 * these methods (mapped from the decompiled addon); see {@link CceeComputerStandardMixin}.
 */
@Mixin(targets = {
        "com.newclear.ccceaddon.block.entity.CEEComputerBlockEntity",
        "com.newclear.ccceaddon.block.entity.CEEDataHubBlockEntity",
        "com.newclear.ccceaddon.block.entity.CEEDataScriberBlockEntity",
        "com.newclear.ccceaddon.block.entity.CEEMemoryModuleBlockEntity",
        "com.newclear.ccceaddon.block.entity.CEEMonitorBlockEntity",
        "com.newclear.ccceaddon.block.entity.CEEPowerModuleBlockEntity",
        "com.newclear.ccceaddon.block.entity.CEERackBlade",
        "com.newclear.ccceaddon.block.entity.CEERackHub",
        "com.newclear.ccceaddon.block.entity.CEERackMemory",
        "com.newclear.ccceaddon.block.entity.CEERackPsu",
        "com.newclear.ccceaddon.block.entity.CEERadioStation",
        "com.newclear.ccceaddon.block.entity.CEESignalPortBlockEntity",
        "com.newclear.ccceaddon.util.CEERackBus"
}, remap = false)
abstract class CceePowerGateStandardMixin {

    @ModifyConstant(method = {"tick", "serverTick", "updatePowerGate", "hasOwnLiveFeed"},
            constant = {@Constant(doubleValue = 110.0), @Constant(doubleValue = 95.0)}, require = 0)
    private double cio$gate(double volts) {
        return GridStandard.mains(volts);
    }

    @ModifyConstant(method = "refresh", constant = @Constant(doubleValue = 120.0), require = 0)
    private double cio$busNominal(double volts) {
        return GridStandard.mains(volts);
    }
}
