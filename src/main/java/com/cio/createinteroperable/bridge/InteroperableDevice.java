package com.cio.createinteroperable.bridge;

import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

/**
 * The Electro Energetics side of the bridge — one-way, direction switchable
 * via {@link InteroperableSmallBlockEntity}'s slider.
 *
 * Earlier revision had BOTH sides always actively injecting an EMF equal to
 * "what the other side last measured," forming a closed feedback loop (PG
 * reads CEE's loaded output -> feeds it to CEE -> CEE reads PG's loaded
 * output -> feeds it back to PG -> ...). Real playtesting showed this decays
 * and even oscillates in sign under load — a co-simulation stability
 * artifact, not real AC. Fixed by making exactly one side "source" (senses
 * its own real circuit passively, EMF pinned to 0 so it doesn't fight
 * whatever's actually driving it) and the other "sink" (actively injects
 * the source's last reading). Direction is data, not structure — the
 * resistance/topology never changes, only which value each side's EMF
 * provider reads, so no circuit rebuild is needed when the slider flips.
 *
 * Verified against george8188625/Create-Electro-Energetics: SimpleElectricalDevice,
 * BridgeCollector.Builder#voltageSourceWithResistance, and
 * SimulationResults#getVoltageAt(BlockPos, int, int) all match this file's usage.
 */
public class InteroperableDevice extends SimpleElectricalDevice {
    /**
     * Real playtest (2026-08-26): 120V PG generator, through a 30 Ohm
     * external resistor, into this block's PG side (acting as source) —
     * CEE side read 0.2V, with no load at all on the CEE side. Root cause:
     * both roles (passively sensing the source's own circuit, and actively
     * delivering power into the sink's circuit) were sharing ONE fixed
     * small resistance (was 0.05 Ohm) for the coupling. Used as the SOURCE
     * side's resistance, a small value is exactly wrong — the transformer's
     * two terminals sit in series in the source's own loop (generator ->
     * external resistor -> transformer -> back to generator), so a small
     * coupling resistance turns the transformer into a near dead-short:
     * nearly all the loop's current (and therefore nearly all the voltage
     * drop) happens across the EXTERNAL resistor instead, and the tiny
     * sliver actually appearing across the transformer's own resistance is
     * what got sensed and forwarded — 120 * (0.05 / (30 + 0.05)) is 0.1997V,
     * matching the observed 0.2V almost exactly.
     *
     * A real voltmeter reads a source's voltage by drawing negligible
     * current — i.e. presenting very HIGH resistance, not low. Fix: split
     * into two resistances applied by ROLE, not one shared constant. The
     * SENSE side (whichever side is currently acting as source) uses
     * SENSE_RESISTANCE — large enough that it doesn't meaningfully load any
     * realistic external circuit, so it reads close to the true open-circuit
     * source voltage. The DELIVERY side (whichever side is currently the
     * sink, actively injecting the sensed voltage as its own EMF) keeps a
     * small resistance so it doesn't itself waste much voltage driving a
     * real load. Both InteroperableSmallBlockEntity's
     * ProvidedVoltageSourceCoupling (PG side, via #setResistanceProvider)
     * and this class's own #preTick (CEE side) switch between these two by
     * the same pgIsSource() role check already used for the EMF value —
     * see both call sites.
     */
    public static final float SENSE_RESISTANCE = 1_000_000f;
    /** See SENSE_RESISTANCE's doc above — this is the old shared value, now only used for the actively-delivering side. */
    public static final float DELIVERY_RESISTANCE = 0.05f;

    /** Last voltage Power Grid's side solved for this block, only actually used as an EMF when PG is source. */
    private volatile double powerGridVoltage = 0;

    /** Last voltage CEE solved for this block, for Power Grid's side to read back when CEE is source. */
    private volatile double lastVoltage = 0;

    /**
     * Last current CEE solved through this block's own two nodes — only
     * meaningful when CEE is actually the delivery/sink side (DELIVERY_RESISTANCE,
     * real load current); when CEE is sensing (SENSE_RESISTANCE) this stays
     * near zero by design. Read by InteroperableSmallBlockEntity's transformer
     * hum (tickAudio) when PG is the source and CEE is delivering, since PG's
     * own coupling current is deliberately near-zero in that direction and
     * can't be used as the "how much is actually transferring" signal.
     */
    private volatile double lastCurrent = 0;

    /** true = PG is source, CEE is sink (default, "CPG -> CEE"); false = CEE is source, PG is sink. */
    private volatile boolean pgIsSource = true;

    /**
     * False until {@link #setPgIsSource} has been called at least once THIS
     * session (i.e. the owning PG-side BlockEntity has actually rediscovered
     * this device via {@code DevicesSavedData} and confirmed the real role).
     * A {@link SimulatedDevice} is reconstructed fresh on every world/chunk
     * load with {@code pgIsSource=true, transferEnabled=true} regardless of
     * what the block was actually configured to do — and CEE's own
     * {@code SimulationTicker} can call {@link #preTick} for this device
     * before the owning PG BlockEntity's {@code tick()} has run even once
     * this session (block-entity tick order between two unrelated mods isn't
     * guaranteed). Without this gate, that window has this device acting as
     * an already-active PG-source sink (0.05&Omega; {@link #DELIVERY_RESISTANCE},
     * 0V EMF) on the CEE grid regardless of the block's real saved
     * direction/mode — a real short if a live CEE source happens to already
     * be wired there (e.g. mode is actually "CEE is source"). {@link #preTick}
     * treats {@code !linked} the same as {@code !transferEnabled} (fully
     * passive: SENSE_RESISTANCE, 0 EMF) until this flips true.
     */
    private volatile boolean linked = false;

    /**
     * Resistance this device presents while it is the SOURCE (i.e. {@code !pgIsSource}).
     * Defaults to {@link #SENSE_RESISTANCE} — a pure voltmeter tap that doesn't
     * load the CEE grid — which is what {@link InteroperableSmallBlockEntity},
     * {@link InteroperablePgAssembledBlockEntity} and the single
     * {@link InteroperableCouplerBlockEntity} all leave it at. Only
     * {@link InteroperableDoubleCouplerBlockEntity} drives it down each tick to
     * {@code V_sensed / I_delivered} (reflected impedance) so a sink-side load
     * draws real current back through the source grid — see its
     * {@code electricalTick()}.
     */
    private volatile float sourceResistance = SENSE_RESISTANCE;

    /**
     * When false, this side neither injects an EMF nor presents a delivery-low
     * resistance regardless of {@link #pgIsSource} — it just sits passive
     * (SENSE_RESISTANCE, 0 EMF) so no power crosses the bridge. Used by
     * {@link InteroperableCouplerBlockEntity} to hard-cut transfer while its
     * gauge needle is mid-swing between directions (the 3s "diode reversal"
     * dead time) and whenever its mode is OFF. Defaults true, and
     * {@link InteroperableSmallBlockEntity}/{@link InteroperablePgAssembledBlockEntity}
     * never touch it, so their behaviour is unchanged.
     */
    private volatile boolean transferEnabled = true;

    /**
     * Driven mode, used only by the Grid Coupler ({@link InteroperableDoubleCouplerBlockEntity}): the block
     * entity hands this device the exact source it presents (see {@link GridCoupling}) instead of the
     * role-based choice in {@link #preTick}, and this device records the port's per-micro-tick voltage and
     * current for it. Every other user (Mini Grid Coupler, the interim and assembled blocks) never calls
     * {@link #drive}, so its behaviour is unchanged.
     */
    private volatile boolean driven = false;
    private volatile double drivenEmf = 0;
    private volatile double drivenResistance = SENSE_RESISTANCE;
    /** EMF and resistance the solve in flight was built with (set in preTick). */
    private double solveEmf = 0;
    private double solveResistance = SENSE_RESISTANCE;
    /** Port samples of the last finished solve: + pin minus - pin, and current out of the + pin into CEE. */
    private double[] samplesV = new double[0];
    private double[] samplesI = new double[0];
    /** The EMF and resistance the solve behind {@link #samplesV} was driven with (published with them). */
    private double samplesEmf = 0;
    private double samplesResistance = SENSE_RESISTANCE;

    public InteroperableDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    /** Called from {@link InteroperableSmallBlockEntity} after PG's solve, on the main thread. */
    public void setPowerGridVoltage(double voltage) {
        this.powerGridVoltage = voltage;
    }

    /**
     * Called from {@link InteroperableSmallBlockEntity} every tick to mirror the
     * slider's current direction — also the {@link #linked} signal (see its doc):
     * every owning block calls this once it has rediscovered this device via
     * {@code DevicesSavedData}, so the first call each session is exactly the
     * "the real role is now known" event.
     */
    public void setPgIsSource(boolean pgIsSource) {
        this.pgIsSource = pgIsSource;
        this.linked = true;
    }

    /** Called from {@link InteroperableCouplerBlockEntity} every tick — see {@link #transferEnabled}. */
    public void setTransferEnabled(boolean transferEnabled) {
        this.transferEnabled = transferEnabled;
    }

    /** Reflected-impedance resistance for the CEE-is-source role — see {@link #sourceResistance}. */
    public void setSourceResistance(float sourceResistance) {
        this.sourceResistance = sourceResistance;
    }

    /**
     * Driven mode (Grid Coupler only): the source this device presents on its next solve, between pin 0
     * (-) and pin 1 (+). Called from the block entity's tick on the main thread.
     */
    public void drive(double emf, double resistance) {
        this.drivenEmf = emf;
        this.drivenResistance = resistance;
        this.driven = true;
    }

    /** Driven mode: per-micro-tick port voltage (+ pin minus - pin) of the last finished solve. */
    public double[] getSamplesV() {
        return samplesV;
    }

    /** Driven mode: per-micro-tick current from the coupler into CEE, (E - V) / R from the source this device set. */
    public double[] getSamplesI() {
        return samplesI;
    }

    /**
     * Driven mode: the last finished solve's samples together with the drive that solve used, as the
     * coupling engine reads them ({@link GridCoupling.CeeSide}).
     */
    public GridCoupling.CeeSide ceeSide() {
        return new GridCoupling.CeeSide(samplesV, samplesI, samplesEmf, samplesResistance);
    }

    /** Called from {@link InteroperableSmallBlockEntity} before PG's next solve, on the main thread. */
    public double getLastVoltage() {
        return lastVoltage;
    }

    /** Called from {@link InteroperableSmallBlockEntity}'s tickAudio() when CEE is the delivery side — see lastCurrent's doc. */
    public double getLastCurrent() {
        return lastCurrent;
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        // Sink (PG is source): inject PG's last reading, low resistance so
        // little voltage is wasted driving a real load. Source (PG is
        // sink): pin EMF to 0 and use SENSE_RESISTANCE so this side reads
        // its own circuit like a voltmeter instead of loading it down.
        // Role-by-role (same split as before the transferEnabled gate was added):
        //  - PG is source  -> CEE is the SINK: inject PG's reading as EMF, and
        //    present the small DELIVERY resistance so little voltage is wasted.
        //  - PG is sink     -> CEE is the SOURCE: EMF 0, and sourceResistance —
        //    which is SENSE_RESISTANCE (pure voltmeter) unless the Double Coupler
        //    has driven it down to V_sensed/I_delivered so the CEE source grid
        //    feels the reflected sink-side load. Using DELIVERY here was the
        //    cause of "12V battery + 1ohm -> other side reads 0.55V".
        //  - transferEnabled == false (needle mid-swing / mode OFF): fully passive
        //    either way -> 0 EMF + SENSE_RESISTANCE, nothing crosses.
        //  - !linked (this device hasn't yet heard from the owning PG-side
        //    BlockEntity THIS session — see #linked): also fully passive,
        //    regardless of pgIsSource/transferEnabled's leftover values from
        //    before a save/reload.
        double emf;
        double resistance;
        if (driven) {
            // Grid Coupler: exactly the source its block entity chose (GridCoupling). Until the block
            // entity has linked this session, stay passive like every other role.
            emf = linked ? drivenEmf : 0.0;
            resistance = linked ? drivenResistance : SENSE_RESISTANCE;
        } else {
            emf = (linked && transferEnabled && pgIsSource) ? powerGridVoltage : 0.0;
            resistance = (!linked || !transferEnabled) ? SENSE_RESISTANCE
                    : pgIsSource ? DELIVERY_RESISTANCE
                    : sourceResistance;
        }
        solveEmf = emf;
        solveResistance = resistance;
        // The builder keeps the same physical meaning on CEE 1.1.x and 1.2 dev (1.2 negates the value to
        // undo its own stamp flip): pin 1 is +, pin 0 is -, so V(1) - V(0) = emf with nothing connected.
        bridges.builder(pos)
                .voltageSourceWithResistance(0, 1, resistance, emf);
    }

    @Override
    public void postTick(SimulationResults results) {
        super.postTick(results);
        lastVoltage = results.getVoltageAt(pos, 0, 1);
        lastCurrent = Math.abs(results.getCurrentThrough(pos, 0, 1));
        if (driven) {
            double[] v0 = results.getVoltages(new InWorldNode(0, pos));
            double[] v1 = results.getVoltages(new InWorldNode(1, pos));
            int n = Math.min(v0.length, v1.length);
            double[] v = new double[n];
            double[] i = new double[n];
            for (int k = 0; k < n; k++) {
                v[k] = v1[k] - v0[k];
                // Our own source's current, from the EMF and resistance we set: no dependence on how a
                // CEE version reports currents through sources.
                i[k] = (solveEmf - v[k]) / solveResistance;
            }
            samplesV = v;
            samplesI = i;
            samplesEmf = solveEmf;
            samplesResistance = solveResistance;
        }
    }

    @Override
    public void read(CompoundTag tag) {
        lastVoltage = tag.getDouble("LastVoltage");
    }

    @Override
    public void write(CompoundTag tag) {
        tag.putDouble("LastVoltage", lastVoltage);
    }
}
