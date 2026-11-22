package com.cio.createinteroperable.computer.ccee;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.GridStandard;
import com.george_vi.electroenergetics.client.ElectricStatsTooltipModifier;
import com.simibubi.create.foundation.item.TooltipModifier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * Under a grid standard ({@link GridStandard#active()}), the C:EE addon's powered items state their
 * rated voltage in the item tooltip the way Electro Energetics' own blocks do: CEE's
 * {@link ElectricStatsTooltipModifier} "Voltage" line (bar + value), fed from its
 * {@code ALL_ENTRIES} registry. CEE only attaches that modifier to items its own Registrate made,
 * so the addon's items also get one in Create's {@link TooltipModifier#REGISTRY}.
 *
 * <p>Every powered addon device is a mains device (see {@code mixin.ccee.Ccee*StandardMixin}), so
 * the rating is {@link GridStandard#mainsVolts()}. Keyboard, mouse and the radio antennas / dish
 * draw no supply and get no line. With the standard OFF nothing is registered, as shipped.</p>
 *
 * <p>Client only; called from {@code ComputerModuleClient} at client setup, after the addon's
 * items exist.</p>
 */
public final class CceeRatedVoltageTooltips {

    /** Addon block items with a supply rating (ids under {@link Mods.Id#CC_CEE_ADDON}). */
    static final List<String> RATED_ITEMS = List.of(
            "cee_computer", "cee_monitor", "cee_signal_port", "cee_speaker", "cee_server_rack",
            "cee_computer_module", "cee_data_hub", "cee_power_module", "cee_memory_module",
            "cee_data_scriber", "cee_radio_modem");

    private CceeRatedVoltageTooltips() {
    }

    public static void register() {
        if (!GridStandard.active()) {
            return;
        }
        for (String path : RATED_ITEMS) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(Mods.Id.CC_CEE_ADDON, path));
            if (item == Items.AIR) {
                continue; // an addon build without this block
            }
            try {
                if (ElectricStatsTooltipModifier.ALL_ENTRIES.get(item) == null) {
                    ElectricStatsTooltipModifier.ALL_ENTRIES.register(item,
                            new ElectricStatsTooltipModifier.ElectricStatSet().addVoltage(GridStandard::mainsVolts));
                }
                if (TooltipModifier.REGISTRY.get(item) == null) {
                    TooltipModifier.REGISTRY.register(item, new ElectricStatsTooltipModifier(item));
                }
            } catch (RuntimeException e) {
                CreateInteroperable.LOGGER.warn("Could not add the rated voltage tooltip to {}", path, e);
            }
        }
    }
}
