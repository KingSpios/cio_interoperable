package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.grid.GridStandard;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * The Creative Battery's voltage slider (CEE's {@code VoltageScrollValueBehaviour}, value in
 * millivolts) starts at 300 000 for every block using it; on the Creative Battery only, start
 * it at the grid standard's voltage instead. Runs before the block entity's NBT is read, so a
 * saved battery keeps its setting. Pairs with {@link CreativeBatteryDeviceStandardMixin}.
 */
@Mixin(targets = "com.george_vi.electroenergetics.content.creative_battery.CreativeBatteryBlockEntity")
public abstract class CreativeBatteryBlockEntityStandardMixin {

    @Inject(method = "addBehaviours", at = @At("TAIL"))
    private void createinteroperable$standardDefault(List<BlockEntityBehaviour> behaviours, CallbackInfo ci) {
        double volts = GridStandard.creativeBatteryVolts(-1);
        if (volts <= 0) {
            return;
        }
        for (BlockEntityBehaviour b : behaviours) {
            if (b instanceof ScrollValueBehaviour scroll
                    && "VoltageScrollValueBehaviour".equals(scroll.getClass().getSimpleName())) {
                scroll.value = (int) Math.round(volts * 1000.0);
            }
        }
    }
}
