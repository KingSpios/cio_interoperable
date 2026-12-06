package com.cio.createinteroperable.fairylights.cee;

import com.cio.createinteroperable.CreateInteroperable;
import com.george_vi.electroenergetics.CEEPartialModels;
import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.CEEWireTypes;
import com.george_vi.electroenergetics.simulation.WireType;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The hidden Electro Energetics wires inside a Fairy Lights string. Clients never receive them
 * ({@code mixin.fairylightscee.FairyLightsCeeWireRendererMixin}), so they are neither drawn nor
 * offered to wire cutters; they drop nothing and never overheat.
 * <ul>
 *   <li>{@link #CONDUCTOR}: the string's two conductors, at Electro Energetics' own copper
 *   resistance per metre and the string's real length.</li>
 *   <li>{@link #LAMPS}: the lamps as one resistor, 1 ohm per metre, so its {@code length} is
 *   its resistance in ohms.</li>
 * </ul>
 */
public final class FairyLightsCeeWireTypes {
    private static final DeferredRegister<WireType> WIRE_TYPES = DeferredRegister.create(CEERegistries.WIRE_TYPE, CreateInteroperable.ID);

    public static final DeferredHolder<WireType, WireType> CONDUCTOR = WIRE_TYPES.register("fairy_lights_conductor",
            () -> new WireType.Builder(CEEPartialModels.WIRE_SEGMENT)
                    .resistance(() -> CEEWireTypes.COPPER.get().getResistance())
                    .maxTemperature(() -> Double.MAX_VALUE)
                    .maxInsulationVoltage(() -> CEEWireTypes.STANDARD.get().maxInsulationVoltage())
                    .maxLength(() -> Integer.MAX_VALUE)
                    .droppedItem(() -> Items.AIR)
                    .build());

    public static final DeferredHolder<WireType, WireType> LAMPS = WIRE_TYPES.register("fairy_lights_lamps",
            () -> new WireType.Builder(CEEPartialModels.WIRE_SEGMENT)
                    .resistance(() -> 1.0)
                    .maxTemperature(() -> Double.MAX_VALUE)
                    .maxInsulationVoltage(() -> CEEWireTypes.STANDARD.get().maxInsulationVoltage())
                    .maxLength(() -> Integer.MAX_VALUE)
                    .droppedItem(() -> Items.AIR)
                    .build());

    private FairyLightsCeeWireTypes() {
    }

    public static void register(IEventBus modEventBus) {
        WIRE_TYPES.register(modEventBus);
    }

    public static boolean isInternal(WireType type) {
        return type == CONDUCTOR.get() || type == LAMPS.get();
    }
}
