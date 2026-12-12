package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CreateInteroperable;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * Exposes each Urban Decor sink / faucet / shower's {@code PipeFluidBuffer} as a
 * fill-only fluid handler on the faces {@link UrbanFixtures#acceptsPipe} allows,
 * so Create's pipes connect and deliver. Nothing is registered unless Urban
 * Decor's blocks exist ({@link CIOBlockEntities#URBAN_FIXTURE} is then empty and
 * never matches).
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class UrbanDecorSupplyCompat {
    private UrbanDecorSupplyCompat() {
    }

    @SubscribeEvent
    static void onRegisterCapabilities(RegisterCapabilitiesEvent event) {
        if (UrbanFixtures.fixtureBlocks().isEmpty() && UrbanFixtures.toiletBlocks().isEmpty()
                && UrbanFixtures.bathtubBlocks().isEmpty() && UrbanFixtures.washerBlocks().isEmpty()
                && UrbanFixtures.radiatorBlocks().isEmpty() && UrbanFixtures.dishwasherBlocks().isEmpty()) {
            return;
        }
        CreateInteroperable.LOGGER.info("Create: Interoperable: enabling pipe water supply on {} Urban Decor fixture block(s)",
                UrbanFixtures.fixtureBlocks().size() + UrbanFixtures.toiletBlocks().size() + UrbanFixtures.bathtubBlocks().size()
                        + UrbanFixtures.washerBlocks().size() + UrbanFixtures.radiatorBlocks().size());
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                CIOBlockEntities.URBAN_FIXTURE.get(),
                (be, side) -> UrbanFixtures.acceptsPipe(be.getBlockState(), side) ? be.supply() : null);
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                CIOBlockEntities.URBAN_TOILET.get(),
                (be, side) -> UrbanFixtures.acceptsPipe(be.getBlockState(), side) ? be.tank() : null);
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                CIOBlockEntities.URBAN_BATHTUB.get(),
                (be, side) -> be.acceptsPipe(side) ? be.tank() : null);
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                CIOBlockEntities.URBAN_WASHER.get(),
                (be, side) -> be.acceptsPipe(side) ? be.tank() : null);
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                CIOBlockEntities.URBAN_DISHWASHER.get(),
                (be, side) -> be.acceptsPipe(side) ? be.tank() : null);
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                CIOBlockEntities.URBAN_RADIATOR.get(),
                (be, side) -> be.steamHandler(side));
    }
}
