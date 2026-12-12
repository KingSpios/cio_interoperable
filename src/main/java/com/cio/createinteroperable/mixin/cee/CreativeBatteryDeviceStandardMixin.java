package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.grid.GridStandard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Constant;

/**
 * CEE's Creative Battery device falls back to 300 V when its saved data carries no
 * {@code Voltage} (a freshly placed battery; read from the decompiled CEE 1.1.1
 * {@code CreativeBatteryDevice#read}). Under the 120 V / 240 V grid standards it falls
 * back to that voltage instead. Saved batteries keep their own setting.
 */
@Mixin(targets = "com.george_vi.electroenergetics.content.creative_battery.CreativeBatteryDevice")
public abstract class CreativeBatteryDeviceStandardMixin {

    @ModifyConstant(method = "read", constant = @Constant(doubleValue = 300.0))
    private double createinteroperable$standardDefault(double shipped) {
        return GridStandard.creativeBatteryVolts(shipped);
    }
}
