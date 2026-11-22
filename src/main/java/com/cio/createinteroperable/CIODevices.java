package com.cio.createinteroperable;

import com.cio.createinteroperable.bridge.InteroperableDevice;
import com.cio.createinteroperable.cee.CeeCompactTransformerDevice;
import com.cio.createinteroperable.cee.CeeTriPhaseTransformerBlock;
import com.cio.createinteroperable.cee.CeeTriPhaseTransformerDevice;
import com.cio.createinteroperable.compat.PnwTerminalDevice;
import com.cio.createinteroperable.inverter.cee.CouplingRectifierDevice;
import com.cio.createinteroperable.inverter.cee.InverterDevice;
import com.cio.createinteroperable.inverter.cee.RectifierDevice;
import com.cio.createinteroperable.computer.cee.SignalNubDevice;
import com.cio.createinteroperable.pole.cee.CeeUtilityPoleDevice;
import com.cio.createinteroperable.letterino.cee.LetterinoDevice;
import com.cio.createinteroperable.streetlight.cee.CeeStreetlightDevice;
import com.cio.createinteroperable.trafficsignal.cee.TrafficSignalDevice;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.powerkit.cee.DebCeeDevice;
import com.cio.createinteroperable.telephone.cee.TelephoneDevice;
import com.cio.createinteroperable.thermal.cee.AirconCeeDevice;
import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.content.connector.DoubleConnectorDevice;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registered against Electro Energetics' own SIMULATED_DEVICE_TYPE registry
 * (CEERegistries.SIMULATED_DEVICE_TYPE) — same pattern as CEESimulatedDevices
 * in the Electro Energetics source itself.
 *
 * <p>This whole class must only ever be touched when Electro Energetics is
 * present — enforced by guarding its one call site in
 * {@link CreateInteroperable}'s constructor, not by anything in here.
 * INTEROPERABLE backs the PG&lt;-&gt;CEE bridge features (Coupler, Double
 * Coupler, the interim Small block, the assembled multiblock), which only
 * ever register when Power Grid is ALSO present (see CIOBlocks/
 * CIOBlockEntities) — so that entry is additionally gated here on
 * {@link Mods#POWER_GRID}. TELEPHONE backs both the Interoperable
 * Telephone (needs both) AND the CEE-only Telephone (needs only CEE), so —
 * like POWER_KIT — it's unconditional in this already-CEE-gated file.</p>
 */
public class CIODevices {
    /** Registered by ElectroEnergeticsModule; this gate is what LoadSafetyTest checks it against. */
    public static final String REQUIRES = com.cio.createinteroperable.compat.Mods.Id.ELECTRO_ENERGETICS;

    private static final DeferredRegister<SimulatedDeviceType<?>> DEVICES =
            DeferredRegister.create(CEERegistries.SIMULATED_DEVICE_TYPE, CreateInteroperable.ID);

    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<InteroperableDevice>> INTEROPERABLE =
            Mods.POWER_GRID.present() ? DEVICES.register("interoperable", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("interoperable"),
                    ((type, level, pos, sd) -> new InteroperableDevice(level, pos, sd, type)))) : null;

    /** The Electro Energetics half of the CEE Grid-Coupling Rectifier (a Power Grid block too), so gated as INTEROPERABLE. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<CouplingRectifierDevice>> COUPLING_RECTIFIER =
            Mods.POWER_GRID.present() ? DEVICES.register("coupling_rectifier", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("coupling_rectifier"),
                    ((type, level, pos, sd) -> new CouplingRectifierDevice(level, pos, sd, type)))) : null;

    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TelephoneDevice>> TELEPHONE =
            DEVICES.register("telephone", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("telephone"),
                    ((type, level, pos, sd) -> new TelephoneDevice(level, pos, sd, type))));

    /**
     * Shared by all four CEE-wired Power Kit tiers (see
     * {@link com.cio.createinteroperable.powerkit.cee.CeeDebRectifierBlock}) &mdash; the
     * per-tier feed topology is pushed in from the BlockEntity each tick, so one
     * device type covers every tier.
     */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<DebCeeDevice>> POWER_KIT =
            DEVICES.register("power_kit", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("power_kit"),
                    ((type, level, pos, sd) -> new DebCeeDevice(level, pos, sd, type))));

    /** Electro Energetics side of the CEE Aircon Motor (a single dynamic-resistance load). */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<AirconCeeDevice>> AIRCON_MOTOR =
            DEVICES.register("aircon_motor", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("aircon_motor"),
                    ((type, level, pos, sd) -> new AirconCeeDevice(level, pos, sd, type))));

    /** Electro Energetics side of the CEE Duct Heater: the same single dynamic-resistance load as the motor's. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<AirconCeeDevice>> DUCT_HEATER =
            DEVICES.register("duct_heater", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("duct_heater"),
                    ((type, level, pos, sd) -> new AirconCeeDevice(level, pos, sd, type))));

    /** Electro Energetics side of the CEE-only Compact Transformer (a 15 kW port of CEE's own Transformer). */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<CeeCompactTransformerDevice>> COMPACT_TRANSFORMER =
            DEVICES.register("compact_transformer", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("compact_transformer"),
                    ((type, level, pos, sd) -> new CeeCompactTransformerDevice(level, pos, sd, type))));

    /** Electro Energetics side of the Compact 3-Phase Transformer (three CEE windings, delta - star, 15 kW). */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<CeeTriPhaseTransformerDevice>> TRI_PHASE_TRANSFORMER =
            DEVICES.register("tri_phase_transformer", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("tri_phase_transformer"),
                    ((type, level, pos, sd) -> new CeeTriPhaseTransformerDevice(level, pos, sd, type,
                            CeeTriPhaseTransformerBlock.Size.COMPACT.maxPower))));

    /** Electro Energetics side of the 3-Phase Transformer: the same windings, 30 kW. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<CeeTriPhaseTransformerDevice>> TRI_PHASE_TRANSFORMER_LARGE =
            DEVICES.register("tri_phase_transformer_large", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("tri_phase_transformer_large"),
                    ((type, level, pos, sd) -> new CeeTriPhaseTransformerDevice(level, pos, sd, type,
                            CeeTriPhaseTransformerBlock.Size.LARGE.maxPower))));

    /** Electro Energetics side of the CEE 3-Phase Transformer: the Compact one's windings in the synchroscope case, 15 kW. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<CeeTriPhaseTransformerDevice>> TRI_PHASE_TRANSFORMER_CEE_STYLE =
            DEVICES.register("tri_phase_transformer_cee_style", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("tri_phase_transformer_cee_style"),
                    ((type, level, pos, sd) -> new CeeTriPhaseTransformerDevice(level, pos, sd, type,
                            CeeTriPhaseTransformerBlock.Size.CEE_STYLE.maxPower))));

    /** Electro Energetics side of the CIO Inverter: a micro-ticked three-phase source fed from a DC load, 15 kW. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<InverterDevice>> INVERTER =
            DEVICES.register("inverter", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("inverter"),
                    ((type, level, pos, sd) -> new InverterDevice(level, pos, sd, type, InverterDevice.CIO_MAX_POWER))));

    /** The CEE Inverter (the synchroscope-cased one): the same device, 20 kW. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<InverterDevice>> CEE_STYLE_INVERTER =
            DEVICES.register("cee_style_inverter", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("cee_style_inverter"),
                    ((type, level, pos, sd) -> new InverterDevice(level, pos, sd, type, InverterDevice.CEE_STYLE_MAX_POWER))));

    /** The CEE Rectifier: three-phase AC in, DC out &mdash; the inverse of the CEE Inverter, 20 kW. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<RectifierDevice>> RECTIFIER =
            DEVICES.register("rectifier", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("rectifier"),
                    ((type, level, pos, sd) -> new RectifierDevice(level, pos, sd, type, RectifierDevice.CEE_MAX_POWER))));

    /** Letterino: a 20 W neon sign block (89-480 V). */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<LetterinoDevice>> LETTERINO =
            DEVICES.register("letterino", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("letterino"),
                    ((type, level, pos, sd) -> new LetterinoDevice(level, pos, sd, type))));

    /** Electro Energetics side of the CEE Streetlight (a 120 V / 25 W photocell lamp). */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<CeeStreetlightDevice>> STREETLIGHT =
            DEVICES.register("streetlight", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("streetlight"),
                    ((type, level, pos, sd) -> new CeeStreetlightDevice(level, pos, sd, type))));

    /** Electro Energetics side of the Traffic Signal: a 120 V load sized for the lamps it lights. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> TRAFFIC_SIGNAL =
            DEVICES.register("traffic_signal", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("traffic_signal"),
                    ((type, level, pos, sd) -> new TrafficSignalDevice(level, pos, sd, type))));

    /** The Flaresley Train Signal: the Traffic Light's device (a 120 V load sized for the lenses it lights). */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> FLARESLEY_SIGNAL =
            DEVICES.register("flaresley_signal", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("flaresley_signal"),
                    ((type, level, pos, sd) -> new TrafficSignalDevice(level, pos, sd, type))));

    /** The Searchsley Searchlight Signal: the same signal-head device, one lens. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> SEARCHSLEY_SIGNAL =
            DEVICES.register("searchsley_signal", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("searchsley_signal"),
                    ((type, level, pos, sd) -> new TrafficSignalDevice(level, pos, sd, type))));

    /** The Topsley Indicator Signal: the same signal-head device, one lens. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> TOPSLEY_SIGNAL =
            DEVICES.register("topsley_signal", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("topsley_signal"),
                    ((type, level, pos, sd) -> new TrafficSignalDevice(level, pos, sd, type))));

    /** The Crossingsley Crossing Light: the same signal-head device, two lamps. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<TrafficSignalDevice>> CROSSINGSLEY_SIGNAL =
            DEVICES.register("crossingsley_signal", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("crossingsley_signal"),
                    ((type, level, pos, sd) -> new TrafficSignalDevice(level, pos, sd, type))));

    /** CEE-only Mini Double Connector: CEE's own DoubleConnectorDevice (two separate nodes, no bridges) under CIO's type. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<DoubleConnectorDevice>> MINI_CONNECTOR =
            DEVICES.register("mini_connector", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("mini_connector"),
                    ((type, level, pos, sd) -> new DoubleConnectorDevice(level, pos, sd, type))));

    /** CEE Embedded Connector: likewise CEE's own DoubleConnectorDevice, its two pins inside a wall box. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<DoubleConnectorDevice>> EMBEDDED_CONNECTOR =
            DEVICES.register("embedded_connector", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("embedded_connector"),
                    ((type, level, pos, sd) -> new DoubleConnectorDevice(level, pos, sd, type))));

    /** CEE Large Embedded Panel: the same device again, its twenty pins inside a wall box. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<DoubleConnectorDevice>> LARGE_EMBEDDED_PANEL =
            DEVICES.register("large_embedded_panel", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("large_embedded_panel"),
                    ((type, level, pos, sd) -> new DoubleConnectorDevice(level, pos, sd, type))));

    /** Utility Pole and its extended arms: every pin its own node, bridged only inside the BASE's junction box. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<CeeUtilityPoleDevice>> UTILITY_POLE =
            DEVICES.register("utility_pole", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("utility_pole"),
                    ((type, level, pos, sd) -> new CeeUtilityPoleDevice(level, pos, sd, type))));


    /** Inert device for Pantographs &amp; Wires connectors; see {@link PnwTerminalDevice}. */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<PnwTerminalDevice>> PNW_TERMINAL =
            DEVICES.register("pnw_terminal", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("pnw_terminal"),
                    ((type, level, pos, sd) -> new PnwTerminalDevice(level, pos, sd, type))));

    /**
     * Inert device behind the signal node the CPG Power Kits and CPG Telephone get with the
     * ComputerCraft CEE Addon installed; see {@link SignalNubDevice}. Registered on every CEE
     * install so the registry doesn't depend on the addon.
     */
    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<SignalNubDevice>> SIGNAL_NUB =
            DEVICES.register("signal_nub", () -> new SimulatedDeviceType<>(CreateInteroperable.rl("signal_nub"),
                    ((type, level, pos, sd) -> new SignalNubDevice(level, pos, sd, type))));

    public static void register(IEventBus modEventBus) {
        DEVICES.register(modEventBus);
    }
}
