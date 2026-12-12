package com.cio.createinteroperable.modules;

import com.cio.createinteroperable.radio.RadioAir;
import com.cio.createinteroperable.radio.RadioHissPacket;
import com.cio.createinteroperable.radio.receiver.RadioReceiverOpenPacket;
import com.cio.createinteroperable.radio.receiver.RadioReceiverTunePacket;
import com.cio.createinteroperable.radio.receiver.ReceiverBlocks;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingBlock;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingBlockEntity;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingDevice;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingTunePacket;
import com.cio.createinteroperable.urbandecor.UrbanSpeakers;
import com.cio.createinteroperable.radio.reception.RadioReception;
import com.cio.createinteroperable.CIOCreativeTab;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.computer.ComputerLinks;
import com.cio.createinteroperable.computer.ccee.CceeComputerLinks;
import com.cio.createinteroperable.goggles.RadioEmittersPacket;
import com.cio.createinteroperable.goggles.RadioGogglesItem;
import com.cio.createinteroperable.goggles.ccee.RadioEmissions;
import com.cio.createinteroperable.cee.CeeWireTools;
import com.cio.createinteroperable.radio.ccee.CceeAir;
import com.cio.createinteroperable.radio.ccee.CceeAirBackend;
import com.cio.createinteroperable.radio.ccee.ModemSpeakers;
import com.cio.createinteroperable.radio.ccee.RadioHiss;
import com.cio.createinteroperable.microphone.ccee.MicrophoneBlock;
import com.cio.createinteroperable.microphone.ccee.MicrophoneBlockEntity;
import com.cio.createinteroperable.microphone.ccee.MicrophoneDevice;
import com.cio.createinteroperable.telephone.TelephoneBridges;
import com.cio.createinteroperable.telephone.TelephoneNetworks;
import com.cio.createinteroperable.telephone.TelephoneListeners;
import com.cio.createinteroperable.telephone.ccee.CommsRelayBlock;
import com.cio.createinteroperable.telephone.ccee.CommsRelayBlockEntity;
import com.cio.createinteroperable.telephone.ccee.CommsRelayDevice;
import com.cio.createinteroperable.telephone.ccee.CommsRelayPingPacket;
import com.cio.createinteroperable.telephone.ccee.CommsRelaySettingsPacket;
import com.cio.createinteroperable.telephone.ccee.CommsRelays;
import com.cio.createinteroperable.telephone.ccee.RadioChunkLoading;
import com.cio.createinteroperable.telephone.ccee.PhoneAir;
import com.cio.createinteroperable.telephone.ccee.RadioPhones;
import com.cio.createinteroperable.telephone.ccee.RelayCalls;
import com.cio.createinteroperable.telephone.ccee.RadioTelephoneBlock;
import com.cio.createinteroperable.telephone.ccee.RadioTelephoneBlockEntity;
import com.cio.createinteroperable.telephone.ccee.RadioTelephoneDevice;
import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.simibubi.create.content.equipment.goggles.GogglesItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import com.cio.createinteroperable.modules.client.ComputerModuleClient;

/**
 * CC: Tweaked computers through the ComputerCraft CEE Addon: the Telephones and the
 * Tier 2&ndash;4 Power Kits become peripherals of the addon's computers, cabled
 * with its Peripheral Cable (see {@link com.cio.createinteroperable.computer}); it
 * installs the link factory every such block entity's {@code ComputerLinkBehaviour}
 * asks. The kits' signal nub and the block entities' {@code CEEPeripheralSource} come
 * from the {@code ccee} mixin configs, gated on the same mods.
 *
 * <p>Also the Radio Telephone ({@code telephone.ccee}), which calls over the addon's
 * radio antennas, the Radio Telephone Exchange ({@code comms_relay}), which joins
 * radio phones to the wired ones, and the Microphone ({@code microphone.ccee}), which
 * hears for a computer as a phone on a call does, and Radio Goggles ({@code goggles}), which
 * see the addon's antennas on the air, and the Bling Radio ({@code radio.bling.ccee}), a radio receiver
 * with its own knobs. Touched only after {@link CIOModules} has checked
 * {@link #REQUIRES}.</p>
 */
public final class ComputerModule {
    public static final String REQUIRES = Mods.Id.CC_TWEAKED + "," + Mods.Id.CC_CEE_ADDON + "," + Mods.Id.ELECTRO_ENERGETICS;

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateInteroperable.ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreateInteroperable.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreateInteroperable.ID);
    private static final DeferredRegister<SimulatedDeviceType<?>> DEVICES =
            DeferredRegister.create(CEERegistries.SIMULATED_DEVICE_TYPE, CreateInteroperable.ID);

    private ComputerModule() {
    }

    public static final DeferredBlock<RadioTelephoneBlock> RADIO_TELEPHONE = BLOCKS.register("radio_telephone",
            () -> new RadioTelephoneBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    .noOcclusion()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RadioTelephoneBlockEntity>> RADIO_TELEPHONE_BE =
            BLOCK_ENTITIES.register("radio_telephone", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new RadioTelephoneBlockEntity(ComputerModule.RADIO_TELEPHONE_BE.get(), pos, state),
                    ComputerModule.RADIO_TELEPHONE.get()).build(null));

    public static final DeferredItem<BlockItem> RADIO_TELEPHONE_ITEM = ITEMS.registerSimpleBlockItem(
            "radio_telephone", ComputerModule.RADIO_TELEPHONE);

    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<RadioTelephoneDevice>> RADIO_TELEPHONE_DEVICE =
            DEVICES.register("radio_telephone", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("radio_telephone"),
                    ((type, level, pos, sd) -> new RadioTelephoneDevice(level, pos, sd, type))));

    public static final DeferredBlock<CommsRelayBlock> COMMS_RELAY = BLOCKS.register("comms_relay",
            () -> new CommsRelayBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f)
                    .noOcclusion()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CommsRelayBlockEntity>> COMMS_RELAY_BE =
            BLOCK_ENTITIES.register("comms_relay", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CommsRelayBlockEntity(ComputerModule.COMMS_RELAY_BE.get(), pos, state),
                    ComputerModule.COMMS_RELAY.get()).build(null));

    public static final DeferredItem<BlockItem> COMMS_RELAY_ITEM = ITEMS.registerSimpleBlockItem(
            "comms_relay", ComputerModule.COMMS_RELAY);

    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<CommsRelayDevice>> COMMS_RELAY_DEVICE =
            DEVICES.register("comms_relay", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("comms_relay"),
                    ((type, level, pos, sd) -> new CommsRelayDevice(level, pos, sd, type))));

    public static final DeferredBlock<MicrophoneBlock> MICROPHONE = BLOCKS.register("microphone",
            () -> new MicrophoneBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.0f, 6.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MicrophoneBlockEntity>> MICROPHONE_BE =
            BLOCK_ENTITIES.register("microphone", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new MicrophoneBlockEntity(ComputerModule.MICROPHONE_BE.get(), pos, state),
                    ComputerModule.MICROPHONE.get()).build(null));

    public static final DeferredItem<BlockItem> MICROPHONE_ITEM = ITEMS.registerSimpleBlockItem(
            "microphone", ComputerModule.MICROPHONE);

    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<MicrophoneDevice>> MICROPHONE_DEVICE =
            DEVICES.register("microphone", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("microphone"),
                    ((type, level, pos, sd) -> new MicrophoneDevice(level, pos, sd, type))));

    public static final DeferredBlock<RadioBlingBlock> RADIO_BLING = BLOCKS.register("radio_bling",
            () -> new RadioBlingBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(1.5f, 6.0f)
                    .noOcclusion()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RadioBlingBlockEntity>> RADIO_BLING_BE =
            BLOCK_ENTITIES.register("radio_bling", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new RadioBlingBlockEntity(ComputerModule.RADIO_BLING_BE.get(), pos, state),
                    ComputerModule.RADIO_BLING.get()).build(null));

    public static final DeferredItem<BlockItem> RADIO_BLING_ITEM = ITEMS.registerSimpleBlockItem(
            "radio_bling", ComputerModule.RADIO_BLING);

    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<RadioBlingDevice>> RADIO_BLING_DEVICE =
            DEVICES.register("radio_bling", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("radio_bling"),
                    ((type, level, pos, sd) -> new RadioBlingDevice(level, pos, sd, type))));

    public static final DeferredItem<RadioGogglesItem> RADIO_GOGGLES = ITEMS.register("radio_goggles",
            () -> new RadioGogglesItem(new Item.Properties().stacksTo(1)));

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(CreateInteroperable.ID);
        registrar.playToClient(RadioReceiverOpenPacket.TYPE, RadioReceiverOpenPacket.STREAM_CODEC, RadioReceiverOpenPacket::handle);
        registrar.playToServer(RadioBlingTunePacket.TYPE, RadioBlingTunePacket.STREAM_CODEC, RadioBlingTunePacket::handle);
        registrar.playToServer(RadioReceiverTunePacket.TYPE, RadioReceiverTunePacket.STREAM_CODEC, RadioReceiverTunePacket::handle);
        registrar.playToServer(CommsRelaySettingsPacket.TYPE, CommsRelaySettingsPacket.STREAM_CODEC, CommsRelaySettingsPacket::handle);
        registrar.playToServer(CommsRelayPingPacket.TYPE, CommsRelayPingPacket.STREAM_CODEC, CommsRelayPingPacket::handle);
        registrar.playToClient(RadioEmittersPacket.TYPE, RadioEmittersPacket.STREAM_CODEC, RadioEmittersPacket::handle);
        registrar.playToClient(RadioHissPacket.TYPE, RadioHissPacket.STREAM_CODEC, RadioHissPacket::handle);
    }

    static void register(IEventBus modEventBus) {
        ComputerLinks.install(CceeComputerLinks::create);

        BLOCKS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        ITEMS.register(modEventBus);
        DEVICES.register(modEventBus);
        CIOCreativeTab.add(CIOCreativeTab.Section.COMPUTER_ENERGETICS, RADIO_TELEPHONE_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.COMPUTER_ENERGETICS, COMMS_RELAY_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.COMPUTER_ENERGETICS, MICROPHONE_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.COMPUTER_ENERGETICS, RADIO_BLING_ITEM);
        CIOCreativeTab.add(CIOCreativeTab.Section.COMPUTER_ENERGETICS, RADIO_GOGGLES);
        // Radio Goggles count as Create's goggles everywhere, and see antennas on the air.
        GogglesItem.addIsWearingPredicate(RadioGogglesItem::isWorn);
        NeoForge.EVENT_BUS.addListener(RadioEmissions::onServerTick);
        NeoForge.EVENT_BUS.addListener(RadioEmissions::onServerStopped);
        // A stand-alone radio modem's speakers hiss while nothing is on the air.
        NeoForge.EVENT_BUS.addListener(RadioHiss::onServerTick);
        NeoForge.EVENT_BUS.addListener(RadioHiss::onServerStopped);
        // Radio phones reach wired phones (and back) through a Radio Telephone Exchange,
        // and wired phones reach each other over a trunk between two exchanges.
        TelephoneBridges.register(CommsRelays.BRIDGE);
        // Phones show the label of the exchange on their wire as their network's name.
        TelephoneNetworks.register(CommsRelays::networkName);
        // Radio Telephones set to keep their chunk loaded.
        modEventBus.addListener(RadioChunkLoading::register);
        // CIO's radios on the addon's air: the addon is the network (propagation, antennas, its
        // modems' messages), CIO's devices are the listeners and phones on it (radio package).
        RadioAir.install(CceeAirBackend.INSTANCE);
        RadioAir.onHeard(RadioReception::onTransmission);
        RadioAir.onHeard(PhoneAir::heard);
        RadioReception.register(ReceiverBlocks.INSTANCE);
        RadioReception.register(RadioPhones.INSTANCE);
        RadioReception.register(RelayCalls.INSTANCE);
        RadioReception.register(ModemSpeakers.INSTANCE);
        NeoForge.EVENT_BUS.addListener(RadioReception::onServerTick);
        NeoForge.EVENT_BUS.addListener(RadioReception::onServerStopped);
        NeoForge.EVENT_BUS.addListener(CceeAir::onServerStopped);
        TelephoneListeners.onSilence(RadioReception::silenced);
        // Radio receivers (#createinteroperable:radio_receivers: Beachparty's radio): the tuning screen,
        // wiring the antenna pin with CEE's wire tools, silent at once when broken.
        ReceiverBlocks.setWiringTools(CeeWireTools::isWireTool);
        NeoForge.EVENT_BUS.addListener(ReceiverBlocks::onRightClick);
        NeoForge.EVENT_BUS.addListener(ReceiverBlocks::onBreak);
        NeoForge.EVENT_BUS.addListener(ReceiverBlocks::onExplosion);
        TelephoneListeners.onSilence(ReceiverBlocks::silenced);
        // Urban Decor's speaker plays a radio wired to it; a bare-hand click switches it on or off.
        NeoForge.EVENT_BUS.addListener(UrbanSpeakers::onRightClick);
        modEventBus.addListener(ComputerModule::registerPayloads);

        if (FMLEnvironment.dist.isClient()) {
            ComputerModuleClient.register(modEventBus);
        }
    }
}
