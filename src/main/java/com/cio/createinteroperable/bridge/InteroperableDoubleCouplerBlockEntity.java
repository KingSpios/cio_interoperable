package com.cio.createinteroperable.bridge;

import com.cio.createinteroperable.CIOGlyphs;
import com.cio.createinteroperable.CIOValueBox;
import com.george_vi.electroenergetics.CEESoundEvents;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.CreateLang;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.sim.SwitchedWire;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.ProvidedVoltageSourceCoupling;
import org.patryk3211.powergrid.electricity.sim.special.PNJunctionWire;
import org.patryk3211.powergrid.utility.sound.SoundScapes;

import java.util.List;

/**
 * Functional half of {@link InteroperableDoubleCouplerBlock}, the Grid Coupler: a set of large
 * connectors with a direction switch between a Power Grid circuit and an Electro Energetics circuit.
 * It never transforms power; the electrical maths lives in {@link GridCouplerLink}: a wave exchange for
 * DC through a Power Grid diode set by the direction switch, and the long-standing resistive mirror for
 * AC from CEE.
 *
 * <p>Flow control ({@code mode}): 0 = {@code CEE -> CPG}, 1 = {@code OFF} (the default a freshly
 * placed coupler starts in), 2 = {@code CPG -> CEE}. These ordinals only matter for the
 * {@code ScrollValue} NBT int persisted per coupler and for left-to-right position in Create's
 * {@code ValueSettingsScreen} popup (column {@code == value}, column 0 pinned left; 0/2 were swapped
 * 2026-09-06 to match the real block: CPG south, CEE north, slider on the east face). Everything
 * electrical and the on-model needle key off the named {@code MODE_*} constants. The gauge needle eases
 * toward {@link #targetAngle()} at {@value InteroperableCouplerBlockEntity#STEP_DEG_PER_TICK} deg/tick;
 * a full +45&harr;-45 reversal is 60 ticks (3&nbsp;s) and transfer is cut until the needle settles.</p>
 *
 * <p><b>Tripping.</b> In CPG -&gt; CEE, a live AC line on the CEE side (its port voltage reverses inside a
 * tick, or twice, {@link GridCouplerLink.AcTracker}) trips the coupler open, as a real installation's protection would:
 * a short arc between the CEE pins, Electro Energetics' Voltage Regulator step sound, the needle drops
 * to Off, and the goggles say "Disarmed due to Alternating Current". It stays open, also across a
 * reload, until the slider is set to Off and back; closing it into the same AC trips it again.</p>
 */
public class InteroperableDoubleCouplerBlockEntity extends ElectricBlockEntity implements IHaveGoggleInformation {

    private static final float SETTLE_EPS = 0.5f;

    /** How long the arc shows after a trip, ticks. */
    private static final int ARC_TICKS = 16;

    /** Goggle-tooltip lang key prefix. */
    private static final String GK = "createinteroperable.goggle.coupler.";

    public static final int MODE_CEE_TO_CPG = 0;
    public static final int MODE_OFF = 1;
    public static final int MODE_CPG_TO_CEE = 2;

    /**
     * The three flow options. {@link ScrollOptionBehaviour} maps this enum one-value-per-scroll-step
     * (enum ordinal == popup column), and its {@code createBoard()} uses
     * {@code ScrollOptionSettingsFormatter}, so the value-settings screen runs in "icon mode". Ordinals
     * must stay aligned with MODE_CEE_TO_CPG / MODE_OFF / MODE_CPG_TO_CEE.
     */
    public enum CIOFlowMode implements INamedIconOptions {
        CEE_TO_CPG(AllIcons.I_MTD_RIGHT, "cee_cpg"),
        OFF(AllIcons.I_STOP, "off"),
        CPG_TO_CEE(AllIcons.I_MTD_LEFT, "cpg_cee");

        private final AllIcons icon;
        private final String key;

        CIOFlowMode(AllIcons icon, String key) {
            this.icon = icon;
            this.key = "createinteroperable.coupler.mode." + key;
        }

        @Override
        public AllIcons getIcon() {
            return icon;
        }

        @Override
        public String getTranslationKey() {
            return key;
        }
    }

    private ProvidedVoltageSourceCoupling coupling;
    private InteroperableDevice ceeDevice;
    private ScrollValueBehaviour mode;

    // Init to the OFF resting angle (needle straight up), the default mode.
    private float pointerAngle = 0f;
    private float pointerAnglePrev = 0f;
    private float lastTransferCurrent = 0f;
    /** Volts across the PG side right now. Synced for the goggle readout. */
    private float lastTransferVoltage = 0f;

    /** Tripped by AC in CPG -> CEE; cleared when the slider is set to Off. Saved and synced. */
    private boolean disarmed = false;
    /** Ticks of arc left to show after a trip (counted down on both sides, synced). */
    private int arcTicks = 0;

    /** What PG is handed for its next solve (read by the coupling's providers before the solve). */
    private double pgEmf = 0;
    private double pgResistance = GridCouplerLink.SENSE;
    /** The wave resistance, following the receiving side. Server only. */
    private final GridCouplerLink.Impedance impedance = new GridCouplerLink.Impedance();

    // PG diode branches (see buildCircuit).
    private SwitchedWire forwardSwitch;
    private SwitchedWire reverseSwitch;
    private SwitchedWire wireSwitch;
    /** PG's own diode component's silicon (saturation current, ideality), as a large connector (low series resistance). */
    private static final double DIODE_IS = 5.47e-9;
    private static final double DIODE_RS = 0.001;
    private static final double DIODE_TEMP = 22.0;
    private static final double DIODE_N = 1.783;
    private static final float SWITCH_OHMS = 0.001f;

    /**
     * Resistance the CEE side presents on the AC mirror path (fast AC from CEE): the load PG presents,
     * eased. Not restored from NBT: it re-derives within a few ticks, and a stale low value applied
     * before this session has measured anything would be a short waiting to happen.
     */
    private double mirrorResistance = GridCouplerLink.SENSE;

    /** Reversals of the CEE port voltage while the coupler is closed (AC detection). Server only. */
    private final GridCouplerLink.AcTracker acTracker = new GridCouplerLink.AcTracker();

    /** Growing swings of the exchanged current (amps) and the CEE port voltage (volts) on the wave path. Server only. */
    private final GridCouplerLink.Runaway runawayAmps = new GridCouplerLink.Runaway(0.5);
    private final GridCouplerLink.Runaway runawayVolts = new GridCouplerLink.Runaway(5.0);

    public InteroperableDoubleCouplerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        mode = new FlowModeBehaviour(
                Component.translatable("createinteroperable.coupler.direction"), this, hingeTipSlot());
        // Default position = OFF. FlowModeBehaviour.read() keeps this for a freshly placed coupler;
        // already-placed ones restore from NBT.
        mode.value = MODE_OFF;
        behaviours.add(mode);
    }

    /** Plain-text label for the goggle overlay (the value-settings screen uses the enum's own icon+key). */
    private static String modeLabel(int m) {
        return switch (m) {
            case MODE_OFF -> CIOGlyphs.off("bridge.mode_off");
            case MODE_CEE_TO_CPG -> CIOGlyphs.ceeToCpg();
            default -> CIOGlyphs.cpgToCee();
        };
    }

    private static class FlowModeBehaviour extends ScrollOptionBehaviour<CIOFlowMode> {
        FlowModeBehaviour(Component label, SmartBlockEntity be, ValueBoxTransform slot) {
            super(CIOFlowMode.class, label, be, slot);
        }

        @Override
        public void read(CompoundTag nbt, HolderLookup.Provider registries, boolean clientPacket) {
            int fallback = value;               // constructed default (OFF)
            super.read(nbt, registries, clientPacket);
            if (!nbt.contains("ScrollValue")) {
                value = fallback;               // fresh placement -> keep OFF, don't snap to 0
            } else if (value < MODE_CEE_TO_CPG || value > MODE_CPG_TO_CEE) {
                // ScrollValueBehaviour.read() assigns nbt.getInt("ScrollValue") with no clamp, and
                // ScrollOptionBehaviour.get() indexes a bare options[value]: an out-of-range value from
                // an older build or an NBT edit would crash ScrollValueRenderer. Snap it to OFF.
                value = MODE_OFF;
            }
        }
    }

    private int getMode() {
        return mode == null ? MODE_OFF : mode.getValue();
    }

    /**
     * Keyed off the named {@code MODE_*} constants, not raw ordinals, so the needle's swing per mode
     * is untouched by the popup-track reorder. A tripped coupler rests at Off whatever the slider says.
     */
    private float targetAngle() {
        if (disarmed)
            return 0f;
        return switch (getMode()) {
            case MODE_CPG_TO_CEE -> 45f;
            case MODE_CEE_TO_CPG -> -45f;
            default -> 0f; // OFF
        };
    }

    private boolean settled() {
        return Math.abs(pointerAngle - targetAngle()) <= SETTLE_EPS;
    }

    private boolean transferEnabled() {
        return getMode() != MODE_OFF && !disarmed && settled();
    }

    private boolean pgIsSource() {
        return getMode() == MODE_CPG_TO_CEE;
    }

    private static float approach(float cur, float target, float step) {
        if (cur < target) return Math.min(cur + step, target);
        if (cur > target) return Math.max(cur - step, target);
        return target;
    }

    @Override
    public void tick() {
        super.tick();
        pointerAnglePrev = pointerAngle;
        pointerAngle = approach(pointerAngle, targetAngle(), InteroperableCouplerBlockEntity.STEP_DEG_PER_TICK);
        if (arcTicks > 0) {
            if (level != null && level.isClientSide)
                spawnArc();
            arcTicks--;
        }
    }

    /**
     * PG circuit: + terminal, then one of three switched branches to an inner node, then the coupling
     * source to the - terminal. Forward diode (CPG -&gt; CEE), reverse diode (CEE -&gt; CPG) or a plain
     * wire (AC mirror and open). The diodes are Power Grid's own junction model, solved inside each PG
     * tick (see {@link GridCouplerLink}); parameters are PG's own diode component's silicon with a series
     * resistance fit for a large connector.
     */
    @Override
    public void buildCircuit(CircuitBuilder builder) {
        builder.setTerminalCount(2);
        FloatingNode plus = builder.terminalNode(0);
        FloatingNode minus = builder.terminalNode(1);
        FloatingNode inner = builder.addInternalNode();
        coupling = builder.addInternalNode(ProvidedVoltageSourceCoupling.class,
                inner, minus, InteroperableDevice.SENSE_RESISTANCE);
        FloatingNode afterForward = builder.addInternalNode();
        FloatingNode afterReverse = builder.addInternalNode();
        builder.add(new PNJunctionWire(DIODE_IS, DIODE_RS, DIODE_TEMP, DIODE_N, plus, afterForward));   // anode at +
        forwardSwitch = builder.connectSwitch(SWITCH_OHMS, afterForward, inner, false);
        builder.add(new PNJunctionWire(DIODE_IS, DIODE_RS, DIODE_TEMP, DIODE_N, inner, afterReverse));  // anode inside
        reverseSwitch = builder.connectSwitch(SWITCH_OHMS, afterReverse, plus, false);
        wireSwitch = builder.connectSwitch(SWITCH_OHMS, plus, inner, true);
        // Read before every PG solve. ceeDevice == null (not yet reconnected this session) forces the
        // passive tap regardless of mode, so nothing low-resistance is applied before this session has
        // measured anything of its own.
        coupling.setVoltageProvider(() -> transferEnabled() && ceeDevice != null ? pgEmf : 0.0);
        coupling.setResistanceProvider(() -> transferEnabled() && ceeDevice != null ? pgResistance : GridCouplerLink.SENSE);
    }

    @Override
    public void electricalTick() {
        super.electricalTick();
        if (!(level instanceof ServerLevel serverLevel) || coupling == null)
            return;

        if (ceeDevice == null || !ceeDevice.isValid())
            ceeDevice = DevicesSavedData.load(serverLevel).getDevice(worldPosition, InteroperableDevice.class);
        if (ceeDevice == null)
            return;

        // Re-arming: setting the slider to Off closes the reset handle.
        if (disarmed && getMode() == MODE_OFF) {
            disarmed = false;
            notifyUpdate();
        }

        boolean enabled = transferEnabled();
        boolean pgSource = pgIsSource();
        ceeDevice.setPgIsSource(pgSource);      // also the "linked this session" signal
        ceeDevice.setTransferEnabled(enabled);

        // This tick's PG solve, and the last finished CEE solve.
        double vPg = coupling.getPositive().getVoltage() - coupling.getNegative().getVoltage();
        double iPg = coupling.getCurrent();     // into the + terminal: from PG into the coupler
        double[] vCee = ceeDevice.getSamplesV();
        double[] iCee = ceeDevice.getSamplesI();

        GridCouplerLink.Drive drive = GridCouplerLink.OPEN;
        if (enabled && vCee.length > 0) {
            acTracker.update(vCee);
            if (pgSource && acTracker.isAc(2)) {
                trip(serverLevel);
            } else if (!pgSource && acTracker.isAc(1)) {
                double vAc = GridCouplerLink.acValue(vCee);
                mirrorResistance = GridCouplerLink.mirrorResistance(mirrorResistance, vAc, iPg);
                drive = GridCouplerLink.mirror(vAc, mirrorResistance);
            } else {
                // rho follows the receiving side: CEE in CPG -> CEE, PG (inside its diode) in CEE -> CPG.
                double rho = pgSource
                        ? impedance.update(GridCouplerLink.mean(vCee), GridCouplerLink.mean(iCee))
                        : impedance.update(vPg, -iPg);
                drive = GridCouplerLink.wave(rho, vPg, iPg, vCee, iCee);
                // Both detectors see every tick, so neither misses a turning point.
                boolean ampsRunaway = runawayAmps.update(GridCouplerLink.mean(iCee));
                boolean voltsRunaway = runawayVolts.update(GridCouplerLink.mean(vCee));
                if (ampsRunaway || voltsRunaway) {
                    trip(serverLevel);
                    drive = GridCouplerLink.OPEN;
                }
            }
        }
        if (!enabled)
            acTracker.reset();
        if (drive.path() != GridCouplerLink.Path.WAVE) {
            impedance.reset();
            runawayAmps.reset();
            runawayVolts.reset();
        }
        if (drive.path() != GridCouplerLink.Path.AC_MIRROR)
            mirrorResistance = GridCouplerLink.SENSE;
        pgEmf = drive.pgEmf();
        pgResistance = drive.pgResistance();
        ceeDevice.drive(drive.ceeEmf(), drive.ceeResistance());
        boolean wave = drive.path() == GridCouplerLink.Path.WAVE;
        if (forwardSwitch != null) {
            forwardSwitch.setState(wave && pgSource);
            reverseSwitch.setState(wave && !pgSource);
            wireSwitch.setState(!wave);
        }

        boolean open = drive.path() == GridCouplerLink.Path.OPEN;
        lastTransferCurrent = open ? 0f : (float) Math.abs(iPg);
        lastTransferVoltage = open ? 0f : (float) Math.abs(vPg);
        if ((level.getGameTime() & 3) == 0)
            notifyUpdate();
    }

    /** Unstable voltage (live AC fed from CPG, or a runaway swing): open the link, arc, step sound, needle to Off. */
    private void trip(ServerLevel serverLevel) {
        disarmed = true;
        arcTicks = ARC_TICKS;
        serverLevel.playSound(null, worldPosition, CEESoundEvents.VOLTAGE_REGULATOR.get(), SoundSource.BLOCKS, 0.5f, 1.0f);
        notifyUpdate();
    }

    /** Client: Electro Energetics' HV Switch arc look between the two CEE pins (sparks along a sagging line). */
    private void spawnArc() {
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof InteroperableDoubleCouplerBlock block))
            return;
        Vec3 a = block.getNodePosition(level, worldPosition, state, 0);
        Vec3 b = block.getNodePosition(level, worldPosition, state, 1);
        if (a == null || b == null)
            return;
        Vec3 base = Vec3.atLowerCornerOf(worldPosition);
        a = base.add(a);
        b = base.add(b);
        RandomSource random = level.random;
        float distance = (float) a.distanceTo(b);
        float lift = random.nextFloat() / 5.0f + 0.3f;
        Vec3 up = InteroperableDoubleCouplerBlock.hanging(state) ? new Vec3(0, -1, 0) : new Vec3(0, 1, 0);
        int points = (int) (distance * 20.0f);
        for (int k = 0; k < points; k++) {
            float t = (float) k / (distance * 20.0f + 0.1f);
            double bow = (1.0 - Math.pow(t * 2.0f - 1.0f, 2.0)) * distance * lift;
            Vec3 p = VecHelper.lerp(t, a, b).add(up.scale(bow)).offsetRandom(random, 0.05f);
            if (random.nextFloat() > 0.8f)
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 0, 0, 0);
            level.addParticle(ParticleTypes.BUBBLE_POP, p.x, p.y, p.z, 0, 0, 0);
        }
    }

    @Override
    public void tickAudio() {
        if (lastTransferCurrent > 0.001f)
            SoundScapes.play(SoundScapes.AmbienceGroup.HUM, worldPosition, 1f, lastTransferCurrent / 20f);
    }

    // --- renderer hooks ---
    public float getPointerAngle() {
        return pointerAngle;
    }

    public float getPointerAnglePrev() {
        return pointerAnglePrev;
    }

    /** Amps crossing the bridge (synced): the needle-buzz amplitude scales with it. */
    public float getLastTransferCurrent() {
        return lastTransferCurrent;
    }

    public boolean isTransferring() {
        return transferEnabled() && lastTransferCurrent > 0.001f;
    }

    public boolean isDisarmed() {
        return disarmed;
    }

    // --- value box slot: centre of the EAST face of the model's `gauge_side` cube
    // (x 15.1..16.1, y 1.5..4.5, z 6.5..9.5 -> east-face centre 16.1,3,8). ---

    private static final Vec3 SLOT_BASE = VecHelper.voxelSpace(16.1, 3.0, 8.0);

    /** East-face slider on the hinge tip at the default facing, carried through the block's own facing (see {@link CIOValueBox}). */
    private static CIOValueBox hingeTipSlot() {
        return new CIOValueBox(SLOT_BASE, Direction.EAST, 5 / 16f,
                InteroperableDoubleCouplerBlock::orient);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        lastTransferCurrent = tag.getFloat("LastTransferCurrent");
        lastTransferVoltage = tag.getFloat("LastTransferVoltage");
        disarmed = tag.getBoolean("Disarmed");
        if (clientPacket)
            arcTicks = tag.getInt("ArcTicks");
        if (tag.contains("PointerAngle")) {
            pointerAngle = tag.getFloat("PointerAngle");
            pointerAnglePrev = pointerAngle;
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putFloat("LastTransferCurrent", lastTransferCurrent);
        tag.putFloat("LastTransferVoltage", lastTransferVoltage);
        tag.putBoolean("Disarmed", disarmed);
        if (clientPacket)
            tag.putInt("ArcTicks", arcTicks);
        tag.putFloat("PointerAngle", pointerAngle);
    }

    // --- goggle overlay -----------------------------------------------------

    private static String num(float v) {
        return Float.toString(Math.round(v * 100f) / 100f);
    }

    /**
     * Live goggle readout. The first line uses {@code forGoggles(tooltip)} (row 0) so it gets the
     * 4-space indent buffer past the goggle icon; every following line is {@code forGoggles(tooltip, 1)}.
     */
    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        CreateLang.builder()
                .add(getBlockState().getBlock().getName().withStyle(ChatFormatting.WHITE))
                .forGoggles(tooltip);

        int m = getMode();
        CreateLang.builder()
                .add(Component.translatable(GK + "flow",
                        Component.literal(modeLabel(m)).withStyle(ChatFormatting.AQUA)))
                .style(ChatFormatting.GRAY)
                .forGoggles(tooltip, 1);

        if (disarmed) {
            CreateLang.builder()
                    .add(Component.translatable(GK + "status.disarmed").withStyle(ChatFormatting.RED))
                    .forGoggles(tooltip, 1);
            CreateLang.builder()
                    .add(Component.translatable(GK + "rearm").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC))
                    .forGoggles(tooltip, 1);
            return true;
        }

        String status = m == MODE_OFF ? "status.off"
                : !settled() ? "status.reversing"
                : lastTransferCurrent > 0.001f ? "status.transferring"
                : "status.idle";
        CreateLang.builder()
                .add(Component.translatable(GK + status).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC))
                .forGoggles(tooltip, 1);

        if (m != MODE_OFF && settled() && lastTransferCurrent > 0.001f) {
            CreateLang.builder()
                    .add(Component.translatable(GK + "readout",
                            num(lastTransferVoltage), num(lastTransferCurrent),
                            num(lastTransferVoltage * lastTransferCurrent)))
                    .style(ChatFormatting.GRAY)
                    .forGoggles(tooltip, 1);
        }
        return true;
    }
}
