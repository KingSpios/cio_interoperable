package com.cio.createinteroperable.cee.display;

import com.cio.createinteroperable.CreateInteroperable;
import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.api.registry.CreateRegistries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/**
 * Create Display Link sources for Electro Energetics devices: the Frequency Meter, the
 * transformers (CEE's Transformer and Transformer Core, and CIO's Compact Transformer) and the
 * Voltage Regulator. Registered
 * from {@code ElectroEnergeticsModule}.
 */
public final class CeeDisplaySources {
    private static final DeferredRegister<DisplaySource> SOURCES =
            DeferredRegister.create(CreateRegistries.DISPLAY_SOURCE, CreateInteroperable.ID);

    public static final DeferredHolder<DisplaySource, CeeFrequencyDisplaySource> FREQUENCY =
            SOURCES.register("cee_frequency", CeeFrequencyDisplaySource::new);
    public static final DeferredHolder<DisplaySource, CeeTransformerDisplaySource> TRANSFORMER_VOLTAGE =
            SOURCES.register("cee_transformer_voltage", CeeTransformerDisplaySource::new);
    public static final DeferredHolder<DisplaySource, CeeRegulatorDisplaySource> REGULATOR =
            SOURCES.register("cee_voltage_regulator", CeeRegulatorDisplaySource::new);

    private CeeDisplaySources() {
    }

    /** {@code compactTransformer} is CIO's own block entity type, handed in by the module that registers it. */
    @SafeVarargs
    public static void register(IEventBus modEventBus, Supplier<? extends BlockEntityType<?>>... transformers) {
        SOURCES.register(modEventBus);
        modEventBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(() -> {
            add("frequency_meter", FREQUENCY.get());
            add("transformer", TRANSFORMER_VOLTAGE.get());
            add("transformer_core", TRANSFORMER_VOLTAGE.get());
            add("voltage_regulator", REGULATOR.get());
            for (Supplier<? extends BlockEntityType<?>> transformer : transformers) {
                DisplaySource.BY_BLOCK_ENTITY.add(transformer.get(), TRANSFORMER_VOLTAGE.get());
            }
        }));
    }

    /** CEE registers its block entity types through Registrate, which is not on CIO's compile classpath, so they are found by id. */
    private static void add(String cee, DisplaySource source) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("electroenergetics", cee);
        BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(id).ifPresentOrElse(
                type -> DisplaySource.BY_BLOCK_ENTITY.add(type, source),
                () -> CreateInteroperable.LOGGER.warn("No Electro Energetics block entity {}; no Display Link source for it", id));
    }
}
