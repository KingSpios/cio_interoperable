package com.cio.createinteroperable;

import com.cio.createinteroperable.displaylink.MiniDisplayLinkBlock;
import com.cio.createinteroperable.copycat.CopycatEncasedPipeBlock;
import com.cio.createinteroperable.copycat.EmbeddedFluidValveBlock;
import com.cio.createinteroperable.thermal.aircon.AirconMotorTopBlock;
import com.cio.createinteroperable.thermal.aircon.AirconIntakeBlock;
import com.cio.createinteroperable.thermal.aircon.AirconVenterBlock;
import com.cio.createinteroperable.thermal.radiator.RadiatorMiddleBlock;
import com.cio.createinteroperable.thermal.radiator.RadiatorValveNorthBlock;
import com.cio.createinteroperable.thermal.radiator.RadiatorValveSouthBlock;
import com.cio.createinteroperable.thermal.steam.SteamEnginePipeBlock;
import com.cio.createinteroperable.thermal.steam.SteamOutletBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Blocks that exist on every install, whatever else is loaded. Everything
 * that needs Power Grid, Electro Energetics or another optional mod is
 * registered by its module instead (see
 * {@link com.cio.createinteroperable.modules.CIOModules}).
 */
public class CIOBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateInteroperable.ID);

    // --- Steam heating loop (Create Boiler -> Steam Outlet -> pipes -> Brass Heater / Steam Hearth).
    // None of these needs a temperature mod; one (Cold Sweat) only adds their effect on temperature. ---

    public static final DeferredBlock<SteamOutletBlock> STEAM_OUTLET = BLOCKS.register("steam_outlet",
            () -> new SteamOutletBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    ));

    // A Fluid Pipe with a Steam Engine on it turns into this (no item: it only
    // ever comes from placing the engine, and drops a Fluid Pipe).
    public static final DeferredBlock<SteamEnginePipeBlock> STEAM_ENGINE_PIPE = BLOCKS.register("steam_engine_pipe",
            () -> new SteamEnginePipeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.COPPER_BLOCK)
                    .noOcclusion()
                    .mapColor(MapColor.TERRACOTTA_LIGHT_GRAY)));

    // A Fluid Pipe in a Copycat Pipe Casing (no item: made by using the casing
    // on a pipe; drops the pipe and the casing). Mining speed, tool and sound
    // follow the block the casing copies.
    public static final DeferredBlock<CopycatEncasedPipeBlock> COPYCAT_ENCASED_PIPE = BLOCKS.register("copycat_encased_pipe",
            () -> new CopycatEncasedPipeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.COPPER_BLOCK)
                    .noOcclusion()
                    .mapColor(MapColor.GLOW_LICHEN)));

    // A straight Copycat Encased Pipe with a Valve Handle placed on it (no item: made by
    // placing the handle; drops the casing and the pipe) - see EmbeddedValves.
    public static final DeferredBlock<EmbeddedFluidValveBlock> EMBEDDED_FLUID_VALVE = BLOCKS.register("embedded_fluid_valve",
            () -> new EmbeddedFluidValveBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.COPPER_BLOCK)
                    .noOcclusion()
                    .mapColor(MapColor.GLOW_LICHEN)));

    // Flooring Copycat: a full-block copycat whose top and bottom halves copy
    // different blocks. Mining speed, tool and sound follow the copied blocks.
    // noOcclusion: neighbours never hide their faces against it (no x-ray through
    // a see-through or partial half); the block still stops light (getLightBlock).
    public static final DeferredBlock<com.cio.createinteroperable.copycat.FlooringCopycatBlock> FLOORING_COPYCAT = BLOCKS.register("flooring_copycat",
            () -> new com.cio.createinteroperable.copycat.FlooringCopycatBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.COPPER_BLOCK)
                    .noOcclusion()
                    .mapColor(MapColor.GLOW_LICHEN)));

    // --- Multi Radiator — extendable steam->water multiblock (scaffold, see
    // RadiatorAssembly). North/South are player-placed end caps; middle is
    // only ever produced by wrenching a valid run (see RadiatorMiddleBlock's
    // own TODO on why it has no loot table yet). ---

    public static final DeferredBlock<RadiatorValveNorthBlock> RADIATOR_VALVE_NORTH = BLOCKS.register("multi_radiator_north",
            () -> new RadiatorValveNorthBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    .lightLevel(state -> state.getValue(RadiatorValveNorthBlock.HEAT_LEVEL).lightLevel())));

    public static final DeferredBlock<RadiatorValveSouthBlock> RADIATOR_VALVE_SOUTH = BLOCKS.register("multi_radiator_south",
            () -> new RadiatorValveSouthBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    .lightLevel(state -> state.getValue(RadiatorValveSouthBlock.HEAT_LEVEL).lightLevel())));

    public static final DeferredBlock<RadiatorMiddleBlock> RADIATOR_MIDDLE = BLOCKS.register("multi_radiator_middle",
            () -> new RadiatorMiddleBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    .noLootTable()
                    .lightLevel(state -> state.getValue(RadiatorMiddleBlock.HEAT_LEVEL).lightLevel())));

    // --- Aircon — gas-mechanics phase. The motor bottom needs real electrical
    // terminals, so it comes in a Power Grid variant (PowerGridModule) and an
    // Electro Energetics variant (ElectroEnergeticsModule) — see
    // AirconMotorBottomInfo's own doc. The top (fan) and the venter are both
    // electrical-backend-agnostic (see AirconMotorTopBlockEntity/
    // AirconVenterBlockEntity's own docs) and register unconditionally, so
    // either bottom variant — or neither, on an install with neither mod —
    // can pair with the exact same top half. ---

    public static final DeferredBlock<AirconMotorTopBlock> AIRCON_MOTOR_TOP = BLOCKS.register("aircon_motor_top",
            () -> new AirconMotorTopBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    ));

    public static final DeferredBlock<AirconIntakeBlock> AIRCON_INTAKE = BLOCKS.register("aircon_intake",
            () -> new AirconIntakeBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    ));

    /** Wall thermostat: controls every heater and air conditioner of its room (thermal/ThermostatBlockEntity). */
    public static final DeferredBlock<com.cio.createinteroperable.thermal.thermostat.ThermostatBlock> THERMOSTAT = BLOCKS.register("thermostat",
            () -> new com.cio.createinteroperable.thermal.thermostat.ThermostatBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.0f, 3.0f)
                    .noOcclusion()
                    ));

    public static final DeferredBlock<AirconVenterBlock> AIRCON_VENTER = BLOCKS.register("aircon_venter",
            () -> new AirconVenterBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    ));

    // Create's Display Link in a small body with an antenna that shows once it is linked — see MiniDisplayLinkBlock.
    public static final DeferredBlock<MiniDisplayLinkBlock> MINI_DISPLAY_LINK = BLOCKS.register("mini_display_link",
            () -> new MiniDisplayLinkBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_BROWN)
                    .sound(SoundType.NETHERITE_BLOCK)
                    .strength(1.5f, 6.0f)
                    .noOcclusion()));

    /**
     * A Utility Pole's metal arm (either grid's pole): Iron Bars on a free side put it up, Iron Bars again
     * lengthen it to two blocks. No item; each block drops its Iron Bars. See UtilityPoleMetalArmBlock.
     */
    public static final DeferredBlock<com.cio.createinteroperable.pole.UtilityPoleMetalArmBlock> UTILITY_POLE_METAL_ARM =
            BLOCKS.register("utility_pole_metal_arm", () -> new com.cio.createinteroperable.pole.UtilityPoleMetalArmBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(3.0f, 6.0f)
                            .requiresCorrectToolForDrops()
                            .sound(SoundType.METAL)
                            .noOcclusion()
                            .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                            .noLootTable()));

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
    }
}
