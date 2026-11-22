package com.cio.createinteroperable.modules;

import com.cio.createinteroperable.CIOCreativeTab;
import com.cio.createinteroperable.CIOItems;
import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.thermal.cee.CeeAirconMotorBottom240Block;
import com.cio.createinteroperable.thermal.cee.CeeAirconMotorBottomBlock;
import com.cio.createinteroperable.thermal.cee.CeeAirconMotorBottomBlockEntity;
import com.cio.createinteroperable.cee.CeeCompactTransformerBlock;
import com.cio.createinteroperable.cee.display.CeeDisplaySources;
import com.cio.createinteroperable.cee.CeeCompactTransformerBlockEntity;
import com.cio.createinteroperable.cee.CeeTriPhaseTransformerBlock;
import com.cio.createinteroperable.cee.CeeTriPhaseTransformerBlockEntity;
import com.cio.createinteroperable.cee.CeeMiniConnectorBlock;
import com.cio.createinteroperable.inverter.cee.CeeStyleInverterBlock;
import com.cio.createinteroperable.inverter.cee.InverterBlock;
import com.cio.createinteroperable.inverter.cee.InverterBlockEntity;
import com.cio.createinteroperable.inverter.cee.InverterSettingsPacket;
import com.cio.createinteroperable.inverter.cee.CeeRectifierBlock;
import com.cio.createinteroperable.inverter.cee.RectifierBlockEntity;
import com.cio.createinteroperable.inverter.cee.RectifierSettingsPacket;
import com.cio.createinteroperable.embedded.cee.CeeEmbeddedConnectorBlock;
import com.cio.createinteroperable.embedded.cee.CeeEmbeddedConnectorBlockEntity;
import com.cio.createinteroperable.embedded.EmbeddedLayout;
import com.cio.createinteroperable.letterino.cee.LetterinoBlock;
import com.cio.createinteroperable.letterino.LetterinoBlockEntity;
import com.cio.createinteroperable.streetlight.StreetlightLightBlock;
import com.cio.createinteroperable.streetlight.cee.CeeStreetlightBlock;
import com.cio.createinteroperable.streetlight.cee.CeeStreetlightBlockEntity;
import com.cio.createinteroperable.trafficsignal.cee.FlaresleyBlock;
import com.cio.createinteroperable.trafficsignal.cee.TrainSignalBlockEntity;
import com.cio.createinteroperable.trafficsignal.cee.FlaresleyTopBlock;
import com.cio.createinteroperable.trafficsignal.cee.SearchsleyBlock;
import com.cio.createinteroperable.trafficsignal.cee.TopsleyBlock;
import com.cio.createinteroperable.trafficsignal.cee.CrossingsleyBlock;
import com.cio.createinteroperable.trafficsignal.cee.CrossingsleyTopBlock;
import com.cio.createinteroperable.trafficsignal.cee.TrainSignalHead;
import com.cio.createinteroperable.trafficsignal.cee.TrafficSignalBlock;
import com.cio.createinteroperable.trafficsignal.cee.TrafficSignalBlockEntity;
import com.cio.createinteroperable.trafficsignal.cee.TrafficSignalTopBlock;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlock;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlockEntity;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.powerkit.cee.CeeDebRectifierBlock;
import com.cio.createinteroperable.powerkit.cee.CeePowerKitTier1Block;
import com.cio.createinteroperable.powerkit.cee.CeePowerKitTier1BlockEntity;
import com.cio.createinteroperable.powerkit.cee.CeePowerKitTier2BlockEntity;
import com.cio.createinteroperable.powerkit.cee.CeePowerKitTier3Block;
import com.cio.createinteroperable.powerkit.cee.CeePowerKitTier3BlockEntity;
import com.cio.createinteroperable.powerkit.cee.CeePowerKitTier4Block;
import com.cio.createinteroperable.powerkit.cee.CeePowerKitTier4BlockEntity;
import com.cio.createinteroperable.pole.PoleInsulators;
import com.cio.createinteroperable.pole.UtilityPoleBlockEntity;
import com.cio.createinteroperable.pole.cee.CeeUtilityPoleArmBlock;
import com.cio.createinteroperable.pole.cee.CeeUtilityPoleBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Electro Energetics content: the CEE Aircon motor bottoms, the CEE
 * Telephone, the Compact Transformer, the CIO and CEE Inverters, the Streetlight, the Mini Double
 * Connector, the Embedded Connector and the CEE Power Kits (the experimental CEE Redstone Switch is
 * in {@link RedstoneSwitchModule}), plus CIO's
 * SimulatedDevice types ({@link CIODevices}). Touched only after
 * {@link CIOModules} has checked {@link #REQUIRES}.
 */
public final class ElectroEnergeticsModule {
    public static final String REQUIRES = Mods.Id.ELECTRO_ENERGETICS;

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateInteroperable.ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreateInteroperable.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreateInteroperable.ID);

    private ElectroEnergeticsModule() {
    }

    // --- Blocks ---

    public static final DeferredBlock<CeeTelephoneBlock> CEE_TELEPHONE = BLOCKS.register("cee_telephone",
            () -> new CeeTelephoneBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    ));

    /** CEE-only Compact Transformer — no CPG equivalent. */
    public static final DeferredBlock<CeeCompactTransformerBlock> CEE_COMPACT_TRANSFORMER = BLOCKS.register("cee_mini_transformer",
            () -> new CeeCompactTransformerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** CEE-only Compact 3-Phase Transformer: delta primary on top, star secondary + neutral on the front, 15 kW. */
    public static final DeferredBlock<CeeTriPhaseTransformerBlock> CEE_TRI_PHASE_TRANSFORMER = BLOCKS.register("cee_tri_phase_transformer",
            () -> new CeeTriPhaseTransformerBlock(CeeTriPhaseTransformerBlock.Size.COMPACT, BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** CEE-only 3-Phase Transformer: the Compact one's bigger tank, 30 kW. */
    public static final DeferredBlock<CeeTriPhaseTransformerBlock> CEE_TRI_PHASE_TRANSFORMER_LARGE = BLOCKS.register("cee_tri_phase_transformer_large",
            () -> new CeeTriPhaseTransformerBlock(CeeTriPhaseTransformerBlock.Size.LARGE, BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(2.0f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** CEE-only CEE 3-Phase Transformer: the Compact one in Electro Energetics' synchroscope case, 15 kW. */
    public static final DeferredBlock<CeeTriPhaseTransformerBlock> CEE_STYLE_TRI_PHASE_TRANSFORMER = BLOCKS.register("cee_style_tri_phase_transformer",
            () -> new CeeTriPhaseTransformerBlock(CeeTriPhaseTransformerBlock.Size.CEE_STYLE, BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** CEE-only DC to AC Inverter: DC in, three phases + neutral out, 15 kW, a computer's data pin. */
    public static final DeferredBlock<InverterBlock> CEE_INVERTER = BLOCKS.register("cee_inverter",
            () -> new InverterBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** CEE-only CEE Inverter: the CIO Inverter's device in the synchroscope's case, 20 kW. */
    public static final DeferredBlock<CeeStyleInverterBlock> CEE_STYLE_INVERTER = BLOCKS.register("cee_style_inverter",
            () -> new CeeStyleInverterBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** CEE-only CEE Rectifier: three-phase AC in, DC out, the inverse of the CEE Inverter, 20 kW. */
    public static final DeferredBlock<CeeRectifierBlock> CEE_RECTIFIER = BLOCKS.register("cee_rectifier",
            () -> new CeeRectifierBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** CEE Streetlight — its CPG twin is PowerGridModule.CPG_STREETLIGHT. */
    public static final DeferredBlock<CeeStreetlightBlock> CEE_STREETLIGHT = BLOCKS.register("cee_streetlight",
            () -> new CeeStreetlightBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.LANTERN)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** Letterino: a modular neon letter sign block, chained up to 32 (see letterino/). */
    public static final DeferredBlock<LetterinoBlock> LETTERINO = BLOCKS.register("letterino",
            () -> new LetterinoBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()));

    /** CEE Traffic Signal (lower block, placed by the player): pins, device, controller. */
    public static final DeferredBlock<TrafficSignalBlock> CEE_TRAFFIC_SIGNAL = BLOCKS.register("cee_traffic_signal",
            () -> new TrafficSignalBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** The Traffic Signal's upper block (no item; placed and removed with the lower one). */
    public static final DeferredBlock<TrafficSignalTopBlock> CEE_TRAFFIC_SIGNAL_TOP = BLOCKS.register("cee_traffic_signal_top",
            () -> new TrafficSignalTopBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .noLootTable()
                    ));

    /** CEE-wired Train Signal (Flaresley, lower block, placed by the player): pins, device, aspects. */
    public static final DeferredBlock<FlaresleyBlock> CEE_FLARESLEY_SIGNAL = BLOCKS.register("cee_flaresley_signal",
            () -> new FlaresleyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** The Train Signal's upper block (no item; placed and removed with the lower one). */
    public static final DeferredBlock<FlaresleyTopBlock> CEE_FLARESLEY_SIGNAL_TOP = BLOCKS.register("cee_flaresley_signal_top",
            () -> new FlaresleyTopBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .noLootTable()
                    ));

    /** CEE-wired Searchlight Signal (Searchsley): one block, one lens in four colours. */
    public static final DeferredBlock<SearchsleyBlock> CEE_SEARCHSLEY_SIGNAL = BLOCKS.register("cee_searchsley_signal",
            () -> new SearchsleyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** CEE-wired Indicator Signal (Topsley): one block, one lens with fifteen displays (colours and lit symbols). */
    public static final DeferredBlock<TopsleyBlock> CEE_TOPSLEY_SIGNAL = BLOCKS.register("cee_topsley_signal",
            () -> new TopsleyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** CEE-wired Crossing Light (Crossingsley, lower block, placed by the player): two lamps, red / yellow / white. */
    public static final DeferredBlock<CrossingsleyBlock> CEE_CROSSINGSLEY_SIGNAL = BLOCKS.register("cee_crossingsley_signal",
            () -> new CrossingsleyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** The Crossing Light's upper block (no item; placed and removed with the lower one). */
    public static final DeferredBlock<CrossingsleyTopBlock> CEE_CROSSINGSLEY_SIGNAL_TOP = BLOCKS.register("cee_crossingsley_signal_top",
            () -> new CrossingsleyTopBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .noLootTable()
                    ));

    /** CEE-only Mini Double Connector — two separate pins, no CPG equivalent. */
    public static final DeferredBlock<CeeMiniConnectorBlock> CEE_MINI_CONNECTOR = BLOCKS.register("cee_mini_connector",
            () -> new CeeMiniConnectorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(1.0f, 6.0f)
                    .sound(SoundType.COPPER)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    ));

    /** CEE Embedded Connector &mdash; two pins in a hollow, wall-copying block with a lid; its CPG twin is in PowerGridModule. */
    public static final DeferredBlock<CeeEmbeddedConnectorBlock> CEE_EMBEDDED_CONNECTOR = BLOCKS.register("cee_embedded_connector",
            () -> new CeeEmbeddedConnectorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(1.5f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion(),
                    EmbeddedLayout.SMALL, CIODevices.EMBEDDED_CONNECTOR::get, () -> ElectroEnergeticsModule.CEE_EMBEDDED_CONNECTOR_BE.get()));

    /** CEE Large Embedded Panel &mdash; the Embedded Connector's big brother: twenty pins on five walls; its CPG twin is in PowerGridModule. */
    public static final DeferredBlock<CeeEmbeddedConnectorBlock> CEE_LARGE_EMBEDDED_PANEL = BLOCKS.register("cee_large_embedded_panel",
            () -> new CeeEmbeddedConnectorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(1.5f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion(),
                    EmbeddedLayout.LARGE, CIODevices.LARGE_EMBEDDED_PANEL::get, () -> ElectroEnergeticsModule.CEE_LARGE_EMBEDDED_PANEL_BE.get()));

    /** Utility Pole &mdash; a wooden fence post whose pins carry CEE wires; one item builds the whole column. */
    public static final DeferredBlock<CeeUtilityPoleBlock> UTILITY_POLE = BLOCKS.register("utility_pole",
            () -> new CeeUtilityPoleBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .forceSolidOn()
                    .instrument(NoteBlockInstrument.BASS)
                    .strength(2.0f, 3.0f)
                    .sound(SoundType.WOOD)
                    ));

    /** A Utility Pole's extended arm (no item: a fence on a pole mount places it, and it drops what it was made of). */
    public static final DeferredBlock<CeeUtilityPoleArmBlock> UTILITY_POLE_ARM = BLOCKS.register("utility_pole_arm",
            () -> new CeeUtilityPoleArmBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .instrument(NoteBlockInstrument.BASS)
                    .strength(2.0f, 3.0f)
                    .sound(SoundType.WOOD)
                    .noOcclusion()
                    .pushReaction(PushReaction.BLOCK)
                    .noLootTable()
                    ));

    /** The Streetlight's projected light (invisible, air-like, no item). */
    public static final DeferredBlock<StreetlightLightBlock> CEE_STREETLIGHT_LIGHT = BLOCKS.register("cee_streetlight_light",
            () -> new StreetlightLightBlock(BlockBehaviour.Properties.of()));

    public static final DeferredBlock<CeeAirconMotorBottomBlock> CEE_AIRCON_MOTOR_BOTTOM = BLOCKS.register("cee_aircon_motor_bottom",
            () -> new CeeAirconMotorBottomBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    ));

    public static final DeferredBlock<CeeAirconMotorBottom240Block> CEE_AIRCON_MOTOR_BOTTOM_240 = BLOCKS.register("cee_aircon_motor_bottom_240",
            () -> new CeeAirconMotorBottom240Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    ));

    /** CEE Duct Heater: auxiliary resistive heat on an HVAC unit's supply duct (thermal/DuctHeaterCore). */
    public static final DeferredBlock<com.cio.createinteroperable.thermal.cee.CeeDuctHeaterBlock> CEE_DUCT_HEATER = BLOCKS.register("cee_duct_heater",
            () -> new com.cio.createinteroperable.thermal.cee.CeeDuctHeaterBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    ));

    public static final DeferredBlock<CeeDebRectifierBlock> CEE_DEB_RECTIFIER = BLOCKS.register("cee_deb_rectifier",
            () -> new CeeDebRectifierBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    .noOcclusion()));

    public static final DeferredBlock<CeePowerKitTier1Block> CEE_DEB_RECTIFIER_TIER1 = BLOCKS.register("cee_deb_rectifier_tier1",
            () -> new CeePowerKitTier1Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    .noOcclusion()));

    public static final DeferredBlock<CeePowerKitTier3Block> CEE_DEB_RECTIFIER_TIER3 = BLOCKS.register("cee_deb_rectifier_tier3",
            () -> new CeePowerKitTier3Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.5f, 8.0f)
                    .noOcclusion()));

    public static final DeferredBlock<CeePowerKitTier4Block> CEE_DEB_RECTIFIER_TIER4 = BLOCKS.register("cee_deb_rectifier_tier4",
            () -> new CeePowerKitTier4Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(3.0f, 10.0f)
                    .noOcclusion()));

    // --- Block entities ---

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeeTelephoneBlockEntity>> CEE_TELEPHONE_BE =
            BLOCK_ENTITIES.register("cee_telephone", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeeTelephoneBlockEntity(ElectroEnergeticsModule.CEE_TELEPHONE_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_TELEPHONE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeeTriPhaseTransformerBlockEntity>> CEE_TRI_PHASE_TRANSFORMER_BE =
            BLOCK_ENTITIES.register("cee_tri_phase_transformer", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeeTriPhaseTransformerBlockEntity(ElectroEnergeticsModule.CEE_TRI_PHASE_TRANSFORMER_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_TRI_PHASE_TRANSFORMER.get(),
                    ElectroEnergeticsModule.CEE_TRI_PHASE_TRANSFORMER_LARGE.get(),
                    ElectroEnergeticsModule.CEE_STYLE_TRI_PHASE_TRANSFORMER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeeCompactTransformerBlockEntity>> CEE_COMPACT_TRANSFORMER_BE =
            BLOCK_ENTITIES.register("cee_mini_transformer", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeeCompactTransformerBlockEntity(ElectroEnergeticsModule.CEE_COMPACT_TRANSFORMER_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_COMPACT_TRANSFORMER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<InverterBlockEntity>> CEE_INVERTER_BE =
            BLOCK_ENTITIES.register("cee_inverter", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new InverterBlockEntity(ElectroEnergeticsModule.CEE_INVERTER_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_INVERTER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<InverterBlockEntity>> CEE_STYLE_INVERTER_BE =
            BLOCK_ENTITIES.register("cee_style_inverter", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new InverterBlockEntity(ElectroEnergeticsModule.CEE_STYLE_INVERTER_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_STYLE_INVERTER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RectifierBlockEntity>> CEE_RECTIFIER_BE =
            BLOCK_ENTITIES.register("cee_rectifier", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new RectifierBlockEntity(ElectroEnergeticsModule.CEE_RECTIFIER_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_RECTIFIER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LetterinoBlockEntity>> LETTERINO_BE =
            BLOCK_ENTITIES.register("letterino", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new LetterinoBlockEntity(ElectroEnergeticsModule.LETTERINO_BE.get(), pos, state),
                    ElectroEnergeticsModule.LETTERINO.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeeStreetlightBlockEntity>> CEE_STREETLIGHT_BE =
            BLOCK_ENTITIES.register("cee_streetlight", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeeStreetlightBlockEntity(ElectroEnergeticsModule.CEE_STREETLIGHT_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_STREETLIGHT.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrafficSignalBlockEntity>> CEE_TRAFFIC_SIGNAL_BE =
            BLOCK_ENTITIES.register("cee_traffic_signal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TrafficSignalBlockEntity(ElectroEnergeticsModule.CEE_TRAFFIC_SIGNAL_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_TRAFFIC_SIGNAL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrainSignalBlockEntity>> CEE_FLARESLEY_SIGNAL_BE =
            BLOCK_ENTITIES.register("cee_flaresley_signal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TrainSignalBlockEntity(ElectroEnergeticsModule.CEE_FLARESLEY_SIGNAL_BE.get(), pos, state, TrainSignalHead.FLARESLEY),
                    ElectroEnergeticsModule.CEE_FLARESLEY_SIGNAL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrainSignalBlockEntity>> CEE_SEARCHSLEY_SIGNAL_BE =
            BLOCK_ENTITIES.register("cee_searchsley_signal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TrainSignalBlockEntity(ElectroEnergeticsModule.CEE_SEARCHSLEY_SIGNAL_BE.get(), pos, state, TrainSignalHead.SEARCHSLEY),
                    ElectroEnergeticsModule.CEE_SEARCHSLEY_SIGNAL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrainSignalBlockEntity>> CEE_TOPSLEY_SIGNAL_BE =
            BLOCK_ENTITIES.register("cee_topsley_signal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TrainSignalBlockEntity(ElectroEnergeticsModule.CEE_TOPSLEY_SIGNAL_BE.get(), pos, state, TrainSignalHead.TOPSLEY),
                    ElectroEnergeticsModule.CEE_TOPSLEY_SIGNAL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrainSignalBlockEntity>> CEE_CROSSINGSLEY_SIGNAL_BE =
            BLOCK_ENTITIES.register("cee_crossingsley_signal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TrainSignalBlockEntity(ElectroEnergeticsModule.CEE_CROSSINGSLEY_SIGNAL_BE.get(), pos, state, TrainSignalHead.CROSSINGSLEY),
                    ElectroEnergeticsModule.CEE_CROSSINGSLEY_SIGNAL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeeEmbeddedConnectorBlockEntity>> CEE_EMBEDDED_CONNECTOR_BE =
            BLOCK_ENTITIES.register("cee_embedded_connector", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeeEmbeddedConnectorBlockEntity(ElectroEnergeticsModule.CEE_EMBEDDED_CONNECTOR_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_EMBEDDED_CONNECTOR.get()).build(null));

    /** The Embedded Connector's block entity (just the casing) serves the Large Panel too. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeeEmbeddedConnectorBlockEntity>> CEE_LARGE_EMBEDDED_PANEL_BE =
            BLOCK_ENTITIES.register("cee_large_embedded_panel", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeeEmbeddedConnectorBlockEntity(ElectroEnergeticsModule.CEE_LARGE_EMBEDDED_PANEL_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_LARGE_EMBEDDED_PANEL.get()).build(null));

    // CEE-wired Power Kit tiers — own BlockEntity family, CEE-only.
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeePowerKitTier2BlockEntity>> CEE_DEB_RECTIFIER_BE =
            BLOCK_ENTITIES.register("cee_deb_rectifier", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeePowerKitTier2BlockEntity(ElectroEnergeticsModule.CEE_DEB_RECTIFIER_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_DEB_RECTIFIER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeePowerKitTier1BlockEntity>> CEE_DEB_RECTIFIER_TIER1_BE =
            BLOCK_ENTITIES.register("cee_deb_rectifier_tier1", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeePowerKitTier1BlockEntity(ElectroEnergeticsModule.CEE_DEB_RECTIFIER_TIER1_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_DEB_RECTIFIER_TIER1.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeePowerKitTier3BlockEntity>> CEE_DEB_RECTIFIER_TIER3_BE =
            BLOCK_ENTITIES.register("cee_deb_rectifier_tier3", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeePowerKitTier3BlockEntity(ElectroEnergeticsModule.CEE_DEB_RECTIFIER_TIER3_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_DEB_RECTIFIER_TIER3.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeePowerKitTier4BlockEntity>> CEE_DEB_RECTIFIER_TIER4_BE =
            BLOCK_ENTITIES.register("cee_deb_rectifier_tier4", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeePowerKitTier4BlockEntity(ElectroEnergeticsModule.CEE_DEB_RECTIFIER_TIER4_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_DEB_RECTIFIER_TIER4.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<UtilityPoleBlockEntity>> UTILITY_POLE_BE =
            BLOCK_ENTITIES.register("utility_pole", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new UtilityPoleBlockEntity(ElectroEnergeticsModule.UTILITY_POLE_BE.get(), pos, state),
                    ElectroEnergeticsModule.UTILITY_POLE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CeeAirconMotorBottomBlockEntity>> CEE_AIRCON_MOTOR_BOTTOM_BE =
            BLOCK_ENTITIES.register("cee_aircon_motor_bottom", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CeeAirconMotorBottomBlockEntity(ElectroEnergeticsModule.CEE_AIRCON_MOTOR_BOTTOM_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_AIRCON_MOTOR_BOTTOM.get(), ElectroEnergeticsModule.CEE_AIRCON_MOTOR_BOTTOM_240.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.cio.createinteroperable.thermal.cee.CeeDuctHeaterBlockEntity>> CEE_DUCT_HEATER_BE =
            BLOCK_ENTITIES.register("cee_duct_heater", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new com.cio.createinteroperable.thermal.cee.CeeDuctHeaterBlockEntity(ElectroEnergeticsModule.CEE_DUCT_HEATER_BE.get(), pos, state),
                    ElectroEnergeticsModule.CEE_DUCT_HEATER.get()).build(null));

    // --- Items ---

    public static final DeferredItem<BlockItem> CEE_TELEPHONE_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_telephone", ElectroEnergeticsModule.CEE_TELEPHONE);

    public static final DeferredItem<BlockItem> CEE_TRI_PHASE_TRANSFORMER_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_tri_phase_transformer", ElectroEnergeticsModule.CEE_TRI_PHASE_TRANSFORMER);
    public static final DeferredItem<BlockItem> CEE_TRI_PHASE_TRANSFORMER_LARGE_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_tri_phase_transformer_large", ElectroEnergeticsModule.CEE_TRI_PHASE_TRANSFORMER_LARGE);
    public static final DeferredItem<BlockItem> CEE_STYLE_TRI_PHASE_TRANSFORMER_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_style_tri_phase_transformer", ElectroEnergeticsModule.CEE_STYLE_TRI_PHASE_TRANSFORMER);
    public static final DeferredItem<BlockItem> CEE_COMPACT_TRANSFORMER_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_mini_transformer", ElectroEnergeticsModule.CEE_COMPACT_TRANSFORMER);

    public static final DeferredItem<BlockItem> LETTERINO_ITEM = ITEMS.registerSimpleBlockItem(
            "letterino", ElectroEnergeticsModule.LETTERINO);
    public static final DeferredItem<BlockItem> CEE_STREETLIGHT_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_streetlight", ElectroEnergeticsModule.CEE_STREETLIGHT);

    public static final DeferredItem<BlockItem> CEE_TRAFFIC_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_traffic_signal", ElectroEnergeticsModule.CEE_TRAFFIC_SIGNAL);

    public static final DeferredItem<BlockItem> CEE_FLARESLEY_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_flaresley_signal", ElectroEnergeticsModule.CEE_FLARESLEY_SIGNAL);

    public static final DeferredItem<BlockItem> CEE_SEARCHSLEY_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_searchsley_signal", ElectroEnergeticsModule.CEE_SEARCHSLEY_SIGNAL);

    public static final DeferredItem<BlockItem> CEE_TOPSLEY_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_topsley_signal", ElectroEnergeticsModule.CEE_TOPSLEY_SIGNAL);

    public static final DeferredItem<BlockItem> CEE_CROSSINGSLEY_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_crossingsley_signal", ElectroEnergeticsModule.CEE_CROSSINGSLEY_SIGNAL);

    public static final DeferredItem<BlockItem> CEE_INVERTER_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_inverter", ElectroEnergeticsModule.CEE_INVERTER);

    public static final DeferredItem<BlockItem> CEE_STYLE_INVERTER_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_style_inverter", ElectroEnergeticsModule.CEE_STYLE_INVERTER);

    public static final DeferredItem<BlockItem> CEE_RECTIFIER_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_rectifier", ElectroEnergeticsModule.CEE_RECTIFIER);

    public static final DeferredItem<BlockItem> CEE_MINI_CONNECTOR_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_mini_connector", ElectroEnergeticsModule.CEE_MINI_CONNECTOR);

    public static final DeferredItem<BlockItem> CEE_EMBEDDED_CONNECTOR_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_embedded_connector", ElectroEnergeticsModule.CEE_EMBEDDED_CONNECTOR);

    public static final DeferredItem<BlockItem> CEE_LARGE_EMBEDDED_PANEL_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_large_embedded_panel", ElectroEnergeticsModule.CEE_LARGE_EMBEDDED_PANEL);

    public static final DeferredItem<BlockItem> UTILITY_POLE_ITEM = ITEMS.registerSimpleBlockItem(
            "utility_pole", ElectroEnergeticsModule.UTILITY_POLE);


    // CEE-wired Power Kits (CEE-only).
    public static final DeferredItem<BlockItem> CEE_DEB_RECTIFIER_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_deb_rectifier", ElectroEnergeticsModule.CEE_DEB_RECTIFIER);

    public static final DeferredItem<BlockItem> CEE_DEB_RECTIFIER_TIER1_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_deb_rectifier_tier1", ElectroEnergeticsModule.CEE_DEB_RECTIFIER_TIER1);

    public static final DeferredItem<BlockItem> CEE_DEB_RECTIFIER_TIER3_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_deb_rectifier_tier3", ElectroEnergeticsModule.CEE_DEB_RECTIFIER_TIER3);

    public static final DeferredItem<BlockItem> CEE_DEB_RECTIFIER_TIER4_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_deb_rectifier_tier4", ElectroEnergeticsModule.CEE_DEB_RECTIFIER_TIER4);

    public static final DeferredItem<BlockItem> CEE_AIRCON_MOTOR_BOTTOM_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_aircon_motor_bottom", ElectroEnergeticsModule.CEE_AIRCON_MOTOR_BOTTOM);

    public static final DeferredItem<BlockItem> CEE_AIRCON_MOTOR_BOTTOM_240_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_aircon_motor_bottom_240", ElectroEnergeticsModule.CEE_AIRCON_MOTOR_BOTTOM_240);

    public static final DeferredItem<BlockItem> CEE_DUCT_HEATER_ITEM = ITEMS.registerSimpleBlockItem(
            "cee_duct_heater", ElectroEnergeticsModule.CEE_DUCT_HEATER);

    static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        ITEMS.register(modEventBus);
        // Against CEE's own SIMULATED_DEVICE_TYPE registry.
        CIODevices.register(modEventBus);
        modEventBus.addListener(RegisterCapabilitiesEvent.class, ElectroEnergeticsModule::registerCapabilities);
        modEventBus.addListener(RegisterPayloadHandlersEvent.class, ElectroEnergeticsModule::registerPayloads);
        // Display Link sources: Frequency Meter and the transformers.
        CeeDisplaySources.register(modEventBus, CEE_COMPACT_TRANSFORMER_BE, CEE_TRI_PHASE_TRANSFORMER_BE);
        // CEE's own Connector sits flush on a Utility Pole MID (see PoleInsulators).
        modEventBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(PoleInsulators::install));

        CIOCreativeTab.add(CIOCreativeTab.Section.CLIMATE, CEE_AIRCON_MOTOR_BOTTOM_ITEM, CIOCreativeTab.CLIMATE_BLOCKS);
        CIOCreativeTab.add(CIOCreativeTab.Section.CLIMATE, CEE_DUCT_HEATER_ITEM, CIOCreativeTab.CLIMATE_BLOCKS);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_DEB_RECTIFIER_TIER1_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_DEB_RECTIFIER_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_DEB_RECTIFIER_TIER3_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_DEB_RECTIFIER_TIER4_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_TELEPHONE_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_COMPACT_TRANSFORMER_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.EXPERIMENTAL, CEE_TRI_PHASE_TRANSFORMER_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.EXPERIMENTAL, CEE_TRI_PHASE_TRANSFORMER_LARGE_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_STYLE_TRI_PHASE_TRANSFORMER_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_STYLE_INVERTER_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_RECTIFIER_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_STREETLIGHT_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, LETTERINO_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.TEXEL_UTOPIA, CEE_TRAFFIC_SIGNAL_ITEM, CIOCreativeTab.TEXEL_UTOPIA);
        CIOCreativeTab.add(CIOCreativeTab.Section.TEXEL_UTOPIA, CEE_FLARESLEY_SIGNAL_ITEM, CIOCreativeTab.TEXEL_UTOPIA);
        CIOCreativeTab.add(CIOCreativeTab.Section.TEXEL_UTOPIA, CEE_SEARCHSLEY_SIGNAL_ITEM, CIOCreativeTab.TEXEL_UTOPIA);
        CIOCreativeTab.add(CIOCreativeTab.Section.TEXEL_UTOPIA, CEE_TOPSLEY_SIGNAL_ITEM, CIOCreativeTab.TEXEL_UTOPIA);
        CIOCreativeTab.add(CIOCreativeTab.Section.TEXEL_UTOPIA, CEE_CROSSINGSLEY_SIGNAL_ITEM, CIOCreativeTab.TEXEL_UTOPIA);
        CIOCreativeTab.add(CIOCreativeTab.Section.EXPERIMENTAL, CEE_INVERTER_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_MINI_CONNECTOR_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_EMBEDDED_CONNECTOR_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_LARGE_EMBEDDED_PANEL_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, UTILITY_POLE_ITEM);
        CIOCreativeTab.offerIcon(1, CIOItems.TAB_ICON);

        if (FMLEnvironment.dist.isClient()) {
            ElectroEnergeticsModuleClient.register(modEventBus);
        }
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(CreateInteroperable.ID);
        registrar.playToServer(InverterSettingsPacket.TYPE, InverterSettingsPacket.STREAM_CODEC, InverterSettingsPacket::handle);
        registrar.playToServer(RectifierSettingsPacket.TYPE, RectifierSettingsPacket.STREAM_CODEC, RectifierSettingsPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.trafficsignal.cee.TrafficSignalEditPacket.TYPE,
                com.cio.createinteroperable.trafficsignal.cee.TrafficSignalEditPacket.STREAM_CODEC,
                com.cio.createinteroperable.trafficsignal.cee.TrafficSignalEditPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.trafficsignal.cee.TrainSignalEditPacket.TYPE,
                com.cio.createinteroperable.trafficsignal.cee.TrainSignalEditPacket.STREAM_CODEC,
                com.cio.createinteroperable.trafficsignal.cee.TrainSignalEditPacket::handle);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, CEE_AIRCON_MOTOR_BOTTOM_BE.get(),
                (be, side) -> be.getFluidHandler(side));
    }
}
