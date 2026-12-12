package com.cio.createinteroperable.trafficsignal;

import com.cio.createinteroperable.trafficsignal.client.CIOSignalsClient;
import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.cio.createinteroperable.CIOCreativeTab;
import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The CEE-wired signals (Traffic Light, Flaresley train signal, Searchsley searchlight, Topsley indicator,
 * Crossingsley crossing light, Tpsley TPS Signal monitor). They lived here until 0.1.472, moved to Texel Utopia
 * 0.1.47, and are back since 0.1.481 (a copy of Texel Utopia's package) so servers without Texel Utopia keep their
 * placed signals. Registered only when {@link SignalGate#cioOwnsSignals()}: with Texel Utopia 0.1.47+ installed it
 * owns them (and aliases the {@code createinteroperable:*} ids to its own), so they are never registered twice.
 */
public final class CIOSignals {
    private CIOSignals() {
    }

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateInteroperable.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreateInteroperable.ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreateInteroperable.ID);
    private static final DeferredRegister<SimulatedDeviceType<?>> DEVICES =
            DeferredRegister.create(CEERegistries.SIMULATED_DEVICE_TYPE, CreateInteroperable.ID);

    private static BlockBehaviour.Properties lower() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f, 6.0f).sound(SoundType.METAL)
                .requiresCorrectToolForDrops().noOcclusion();
    }

    private static BlockBehaviour.Properties upper() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f, 6.0f).sound(SoundType.METAL)
                .noOcclusion().noLootTable();
    }

    // --- Blocks (a lower block placed by the player; the two-tall ones add an upper block with no item) ---
    public static final DeferredBlock<TrafficSignalBlock> CEE_TRAFFIC_SIGNAL =
            BLOCKS.register("cee_traffic_signal", () -> new TrafficSignalBlock(lower()));
    public static final DeferredBlock<TrafficSignalTopBlock> CEE_TRAFFIC_SIGNAL_TOP =
            BLOCKS.register("cee_traffic_signal_top", () -> new TrafficSignalTopBlock(upper()));
    public static final DeferredBlock<FlaresleyBlock> CEE_FLARESLEY_SIGNAL =
            BLOCKS.register("cee_flaresley_signal", () -> new FlaresleyBlock(lower()));
    public static final DeferredBlock<FlaresleyTopBlock> CEE_FLARESLEY_SIGNAL_TOP =
            BLOCKS.register("cee_flaresley_signal_top", () -> new FlaresleyTopBlock(upper()));
    public static final DeferredBlock<SearchsleyBlock> CEE_SEARCHSLEY_SIGNAL =
            BLOCKS.register("cee_searchsley_signal", () -> new SearchsleyBlock(lower()));
    public static final DeferredBlock<TopsleyBlock> CEE_TOPSLEY_SIGNAL =
            BLOCKS.register("cee_topsley_signal", () -> new TopsleyBlock(lower()));
    public static final DeferredBlock<CrossingsleyBlock> CEE_CROSSINGSLEY_SIGNAL =
            BLOCKS.register("cee_crossingsley_signal", () -> new CrossingsleyBlock(lower()));
    public static final DeferredBlock<CrossingsleyTopBlock> CEE_CROSSINGSLEY_SIGNAL_TOP =
            BLOCKS.register("cee_crossingsley_signal_top", () -> new CrossingsleyTopBlock(upper()));
    public static final DeferredBlock<TpsleyBlock> CEE_TPSLEY_SIGNAL =
            BLOCKS.register("cee_tpsley_signal", () -> new TpsleyBlock(lower()));

    // --- Block entities ---
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrafficSignalBlockEntity>> CEE_TRAFFIC_SIGNAL_BE =
            BLOCK_ENTITIES.register("cee_traffic_signal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TrafficSignalBlockEntity(CIOSignals.CEE_TRAFFIC_SIGNAL_BE.get(), pos, state),
                    CEE_TRAFFIC_SIGNAL.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrainSignalBlockEntity>> CEE_FLARESLEY_SIGNAL_BE =
            BLOCK_ENTITIES.register("cee_flaresley_signal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TrainSignalBlockEntity(CIOSignals.CEE_FLARESLEY_SIGNAL_BE.get(), pos, state, TrainSignalHead.FLARESLEY),
                    CEE_FLARESLEY_SIGNAL.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrainSignalBlockEntity>> CEE_SEARCHSLEY_SIGNAL_BE =
            BLOCK_ENTITIES.register("cee_searchsley_signal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TrainSignalBlockEntity(CIOSignals.CEE_SEARCHSLEY_SIGNAL_BE.get(), pos, state, TrainSignalHead.SEARCHSLEY),
                    CEE_SEARCHSLEY_SIGNAL.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrainSignalBlockEntity>> CEE_TOPSLEY_SIGNAL_BE =
            BLOCK_ENTITIES.register("cee_topsley_signal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TrainSignalBlockEntity(CIOSignals.CEE_TOPSLEY_SIGNAL_BE.get(), pos, state, TrainSignalHead.TOPSLEY),
                    CEE_TOPSLEY_SIGNAL.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrainSignalBlockEntity>> CEE_CROSSINGSLEY_SIGNAL_BE =
            BLOCK_ENTITIES.register("cee_crossingsley_signal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TrainSignalBlockEntity(CIOSignals.CEE_CROSSINGSLEY_SIGNAL_BE.get(), pos, state, TrainSignalHead.CROSSINGSLEY),
                    CEE_CROSSINGSLEY_SIGNAL.get()).build(null));

    // --- Items ---
    public static final DeferredItem<BlockItem> CEE_TRAFFIC_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem("cee_traffic_signal", CEE_TRAFFIC_SIGNAL);
    public static final DeferredItem<BlockItem> CEE_FLARESLEY_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem("cee_flaresley_signal", CEE_FLARESLEY_SIGNAL);
    public static final DeferredItem<BlockItem> CEE_SEARCHSLEY_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem("cee_searchsley_signal", CEE_SEARCHSLEY_SIGNAL);
    public static final DeferredItem<BlockItem> CEE_TOPSLEY_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem("cee_topsley_signal", CEE_TOPSLEY_SIGNAL);
    public static final DeferredItem<BlockItem> CEE_CROSSINGSLEY_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem("cee_crossingsley_signal", CEE_CROSSINGSLEY_SIGNAL);
    public static final DeferredItem<BlockItem> CEE_TPSLEY_SIGNAL_ITEM = ITEMS.registerSimpleBlockItem("cee_tpsley_signal", CEE_TPSLEY_SIGNAL);

    // --- Electro Energetics devices (a 120 V load sized for the lamps each head lights) ---
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> TRAFFIC_SIGNAL_DEVICE = device("traffic_signal");
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> FLARESLEY_SIGNAL_DEVICE = device("flaresley_signal");
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> SEARCHSLEY_SIGNAL_DEVICE = device("searchsley_signal");
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> TOPSLEY_SIGNAL_DEVICE = device("topsley_signal");
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> CROSSINGSLEY_SIGNAL_DEVICE = device("crossingsley_signal");

    private static DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> device(String id) {
        return DEVICES.register(id, () -> new SimulatedDeviceType<>(CreateInteroperable.rl(id),
                ((type, level, pos, sd) -> new TrafficSignalDevice(level, pos, sd, type))));
    }

    private static final String[] BLOCK_IDS = {"cee_traffic_signal", "cee_traffic_signal_top", "cee_flaresley_signal",
            "cee_flaresley_signal_top", "cee_searchsley_signal", "cee_topsley_signal", "cee_crossingsley_signal",
            "cee_crossingsley_signal_top", "cee_tpsley_signal"};
    private static final String[] ITEM_IDS = {"cee_traffic_signal", "cee_flaresley_signal", "cee_searchsley_signal",
            "cee_topsley_signal", "cee_crossingsley_signal", "cee_tpsley_signal"};
    private static final String[] BLOCK_ENTITY_IDS = {"cee_traffic_signal", "cee_flaresley_signal", "cee_searchsley_signal",
            "cee_topsley_signal", "cee_crossingsley_signal"};
    private static final String[] DEVICE_IDS = {"traffic_signal", "flaresley_signal", "searchsley_signal", "topsley_signal",
            "crossingsley_signal"};

    private static ResourceLocation tu(String id) {
        return ResourceLocation.fromNamespaceAndPath("texelutopia", id);
    }

    /** Called from {@code CIOModules} only when {@link SignalGate#cioOwnsSignals()}. */
    public static void register(IEventBus modEventBus) {
        // A world that ran Texel Utopia 0.1.47+ and dropped it holds these under texelutopia:* ids.
        for (String id : BLOCK_IDS) {
            BLOCKS.addAlias(tu(id), CreateInteroperable.rl(id));
        }
        for (String id : ITEM_IDS) {
            ITEMS.addAlias(tu(id), CreateInteroperable.rl(id));
        }
        for (String id : BLOCK_ENTITY_IDS) {
            BLOCK_ENTITIES.addAlias(tu(id), CreateInteroperable.rl(id));
        }
        for (String id : DEVICE_IDS) {
            DEVICES.addAlias(tu(id), CreateInteroperable.rl(id));
        }
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_TRAFFIC_SIGNAL_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_FLARESLEY_SIGNAL_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_SEARCHSLEY_SIGNAL_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_TOPSLEY_SIGNAL_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_CROSSINGSLEY_SIGNAL_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.ELECTRO_ENERGETICS, CEE_TPSLEY_SIGNAL_ITEM);
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        DEVICES.register(modEventBus);
        modEventBus.addListener(CIOSignals::registerPayloads);
        modEventBus.addListener(CIOSignals::checkGridStandard);
        ServerTps.register(net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
        if (ModList.get().isLoaded("computercraft_cee_addon")) {
            com.cio.createinteroperable.trafficsignal.ccee.SignalComputerLinks.install();
        }
        if (FMLEnvironment.dist.isClient()) {
            CIOSignalsClient.register(modEventBus);
        }
    }

    /**
     * Logs the signals' supply rating once CIO's Grid Standard is loaded, and warns if the ratings were fixed
     * before it (they are static: a class loaded too early would keep the shipped 120 V while the world runs
     * 240 or 300 V). All signals, the TPS Signal included, share {@link TrafficSignalDevice}'s ratings.
     */
    private static void checkGridStandard(net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) {
        double expected = com.cio.createinteroperable.api.GridStandardApi.mains(120.0);
        if (Math.abs(TrafficSignalDevice.RATED_VOLTS - expected) > 1.0E-6) {
            CreateInteroperable.LOGGER.warn("Signals rated {} V but CIO's Grid Standard asks for {} V: the ratings were read before the standard loaded",
                    TrafficSignalDevice.RATED_VOLTS, expected);
        } else {
            CreateInteroperable.LOGGER.info("Signals follow CIO's Grid Standard: {} V rated, full from {} V, dim from {} V, off over {} V",
                    TrafficSignalDevice.RATED_VOLTS, TrafficSignalDevice.FULL_VOLTS, TrafficSignalDevice.BROWN_VOLTS, TrafficSignalDevice.MAX_VOLTS);
        }
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(CreateInteroperable.ID);
        registrar.playToServer(TrafficSignalEditPacket.TYPE, TrafficSignalEditPacket.STREAM_CODEC, TrafficSignalEditPacket::handle);
        registrar.playToServer(TrainSignalEditPacket.TYPE, TrainSignalEditPacket.STREAM_CODEC, TrainSignalEditPacket::handle);
    }
}
