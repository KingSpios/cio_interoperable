package com.cio.createinteroperable.powerkit.cpg;

import com.cio.createinteroperable.powerkit.PowerKitReadout;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.grid.Pool;
import com.cio.createinteroperable.powerkit.DebTier;
import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.powerkit.PowerKitComputerAccess;
import com.cio.createinteroperable.powerkit.PowerKitControls;
import com.cio.createinteroperable.powerkit.PowerKitGeometry;
import com.cio.createinteroperable.powerkit.PowerKitSignalNub;
import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter.ScrollOptionSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.utility.CreateLang;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.patryk3211.powergrid.electricity.base.ThermalBehaviour;
import com.cio.createinteroperable.powerkit.PowerKitLabels;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.ProvidedVoltageSourceCoupling;

import java.util.List;
import java.util.function.IntFunction;

/**
 * The shared <b>substation</b> BlockEntity (tier 2 "Domestic" via
 * {@link PowerKitTier2BlockEntity}, tier 3 "Commercial", tier 4 "Industrial").
 * On top of {@link DebRectifierBlockEntity} it adds:
 * <ul>
 *   <li><b>A multi-tap intake.</b> A Create slider ({@code intakeMode}) picks
 *       one of {@link DebTier.Substation#modes()}. Every voltage-dependent
 *       hook ({@link #primaryVolts()}, {@link #primaryInternalResistance()},
 *       {@link #softCap}/{@link #hardCap}, {@link #mvStepDownWatts()}, &hellip;)
 *       reads {@link #mode()}.</li>
 *   <li><b>Regulated outlets only.</b> The Line Outlet (pins 2/3, tiers
 *       3&ndash;4: its own voltage from {@link DebTier.Substation#lineVolts},
 *       fixed on tier 3, picked on tier 4's control panel, independent of the
 *       intake tap), the 120&nbsp;V outlet and the 12&nbsp;V outlet. Each is an
 *       ideal source whose draw is billed onto the intake through
 *       {@link #reflectedIdealFeedWatts()}; nothing is strapped straight to the
 *       intake. The Line Outlet and the 120&nbsp;V outlet count against the
 *       120&nbsp;V pool's caps.</li>
 *   <li><b>The temperature viewer.</b> The {@link ThermalBehaviour} itself now
 *       lives on {@link DebRectifierBlockEntity} (every tier is fan-coolable);
 *       the substations add their conversion losses to
 *       {@link #thermalHeatWatts()} and paint {@link #getTemperatureC()} on the
 *       temperature plate.</li>
 * </ul>
 * {@link PowerKitTier4BlockEntity} is a thin subclass — it changes
 * {@link #tier()}, a couple of model-geometry hooks, and adds the control panel.
 */
public class PowerKitTier3BlockEntity extends DebRectifierBlockEntity implements PowerKitComputerAccess {

    /** Slider: index into {@link DebTier.Substation#modes()}; index 0 is the default tap. */
    private ScrollValueBehaviour intakeMode;

    // --- circuit (substation layout) -------------------------------
    /** Regulated Line Outlet (pins 2/3; ideal source, billed onto the intake). Null without a Line Outlet (tier 2). */
    private ProvidedVoltageSourceCoupling lineFeed;
    /** Regulated intake&rarr;120 V step-down feed (ideal source, reflected onto the intake). */
    private ProvidedVoltageSourceCoupling mv120Feed;

    /** Selected Line Outlet voltage, an index into {@link DebTier.Substation#lineVolts}; -1 = the tier's default. */
    private int lineIndex = -1;

    /**
     * The control-panel levers. Only tier 4 has the panel; tiers 2&ndash;3 stay at
     * full power. Created on first use because the super constructor already calls
     * into this class (addBehaviours &rarr; buildCircuit) before field initialisers run.
     */
    private PowerKitControls controls;

    // --- synced readout state --------------------------------------
    private float lineFeedWatts;
    private float mv120FeedWatts;
    private float intakeVoltsSynced;
    // temperatureC lives on DebRectifierBlockEntity (every tier is thermal now)

    public PowerKitTier3BlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    protected DebTier tier() {
        return DebTier.TIER_3;
    }

    @Override
    public boolean usesTier3Viewers() {
        return true;
    }

    /** true &rarr; the model has the Line Outlet pin pair (tiers 3/4); the tier-2 Domestic kit does not. Constant: read during construction. */
    public boolean hasLineOutlet() {
        return sub().hasLineOutlet();
    }

    /**
     * Efficiency of the regulated 120&nbsp;V feed at the current tap: a real
     * step-down above 120&nbsp;V, a lossless 1:1 strap at the 120&nbsp;V tap.
     */
    protected double mvFeedEfficiency() {
        return primaryVolts() > 120.0 ? STEP_DOWN_EFFICIENCY : 1.0;
    }

    // ------------------------------------------------------- mode switch

    private DebTier.Substation sub() {
        return tier().substation();
    }

    // --- computers (PowerKitComputerAccess) -------------------------------

    @Override
    public int kitTier() {
        return tier() == DebTier.TIER_4 ? 4 : tier() == DebTier.TIER_3 ? 3 : 2;
    }

    @Override
    public String kitGrid() {
        return "cpg";
    }

    @Override
    public boolean hasSignalNub() {
        return PowerKitSignalNub.present() && getBlockState().getBlock() instanceof DebRectifierBlock kit && kit.signalNubBox() != null;
    }

    @Override
    public float intakeVoltage() {
        return (float) intakeDisplayVolts();
    }

    @Override
    public double poolSoftCapWatts(Pool pool) {
        return softCap(pool);
    }

    @Override
    public double poolHardCapWatts(Pool pool) {
        return hardCap(pool);
    }

    @Override
    public int linkedApplianceCount(Pool pool) {
        return linkedCount[pool.ordinal()];
    }

    @Override
    public void controlsChanged() {
        setChanged();
        sendData();
    }

    @Override
    public PowerKitControls controls() {
        if (controls == null) {
            controls = new PowerKitControls();
        }
        return controls;
    }

    /** The main lever at OFF switches the kit off exactly like tier 2/3's switch. */
    @Override
    public boolean isSwitchedOff() {
        return super.isSwitchedOff() || controls().feedPower(PowerKitControls.Lever.MAIN) <= 0.0;
    }

    @Override
    protected double poolPowerFactor(Pool pool) {
        return controls().feedPower(pool == Pool.LV ? PowerKitControls.Lever.LV : PowerKitControls.Lever.MV);
    }

    /** Moves the intake tap's Create slider (which then syncs itself), e.g. from the control panel. */
    public void setModeIndex(int index) {
        if (intakeMode != null) {
            intakeMode.setValue(Mth.clamp(index, 0, sub().modes().length - 1));
        }
    }

    public int intakeModeCount() {
        return sub().modes().length;
    }

    public String intakeModeDisplay(int index) {
        return modeLabelStr(index);
    }

    // ------------------------------------------------------- Line Outlet

    /** Selected Line Outlet voltage index (the tier's default until someone picks one). */
    public int lineVoltsIndex() {
        int count = lineVoltsCount();
        if (count == 0) {
            return 0;
        }
        return Mth.clamp(lineIndex < 0 ? sub().lineDefault() : lineIndex, 0, count - 1);
    }

    /** How many voltages the Line Outlet offers: 0 (tier 2), 1 (tier 3, fixed) or more (tier 4). */
    public int lineVoltsCount() {
        return sub().lineVolts().length;
    }

    public double lineVoltsAt(int index) {
        return sub().lineVoltsAt(index);
    }

    /** Server side: picks the Line Outlet's voltage (control panel, computers). */
    public void setLineVoltsIndex(int index) {
        if (lineVoltsCount() == 0) {
            return;
        }
        int clamped = Mth.clamp(index, 0, lineVoltsCount() - 1);
        if (clamped != lineVoltsIndex()) {
            lineIndex = clamped;
            setChanged();
            sendData();
        }
    }

    /** The Line Outlet's nominal voltage now; 0 without one. */
    public double lineVolts() {
        return hasLineOutlet() ? sub().lineVoltsAt(lineVoltsIndex()) : 0.0;
    }

    /** Tier 4: the Line Outlet is held off (its breaker is open, or the load shedder dropped it). */
    protected boolean lineBlocked() {
        return false;
    }

    /** Tier 4: the load shedder dropped the regulated 120 V feed. */
    protected boolean mv120Blocked() {
        return false;
    }

    /** Watts out of the regulated 120 V feed pins. Client-safe (synced). */
    public float mv120FeedWatts() {
        return mv120FeedWatts;
    }

    /** Converter efficiency to the Line Outlet: lossless only when its voltage equals the intake tap. */
    protected double lineEfficiency() {
        return Math.abs(lineVolts() - primaryVolts()) < 0.5 ? 1.0 : STEP_DOWN_EFFICIENCY;
    }

    /** Regulated Line Outlet EMF: its own voltage, held down to the brownout point (0 while switched off). */
    protected double lineEmf() {
        return isSwitchedOff() || lineBlocked() ? 0.0 : Math.max(0.0, DebTier.regulatedEmf(lineVolts(), intakeVolts(), primaryVolts(),
                tier().brownoutFraction(), controls().voltageFactor(PowerKitControls.Lever.LINE)));
    }

    /**
     * The Line Outlet's terminal voltage, from its EMF less its own sag (not read off
     * the coupling's nodes: with nothing wired there it is a floating island that reads ~0).
     */
    protected double lineRailVolts() {
        double current = lineFeed != null ? Math.abs(lineFeed.getCurrent()) : 0.0;
        return Math.max(0.0, lineEmf() - current * DebTier.FEED_OHMS);
    }

    public double intakeModeVolts(int index) {
        return sub().modes()[Mth.clamp(index, 0, sub().modes().length - 1)].volts();
    }

    /** Selected tap index, clamped to the mode list. */
    public int modeIndex() {
        if (intakeMode == null) {
            return 0;
        }
        return Mth.clamp(intakeMode.getValue(), 0, sub().modes().length - 1);
    }

    /** The selected intake tap. */
    protected DebTier.Substation.Mode mode() {
        return sub().modes()[modeIndex()];
    }

    private String modeLabelStr(int i) {
        DebTier.Substation.Mode[] modes = sub().modes();
        return modes[Mth.clamp(i, 0, modes.length - 1)].display();
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        // Create before super.addBehaviours(): PG's ElectricBlockEntity runs
        // buildCircuit() from inside addBehaviours, and the feed suppliers
        // read mode().
        IntFunction<String> labels = this::modeLabelStr;
        intakeMode = new IntakeModeScrollBehaviour(
                Lang.component("powerkit.intake_tap"),
                this, PowerKitGeometry.intakeSlot(sliderSlotBase()), tapOptions())
                .between(0, sub().modes().length - 1);
        intakeMode.withFormatter(labels::apply);
        super.addBehaviours(behaviours);
        behaviours.add(intakeMode);
        behaviours.add(new ComputerLinkBehaviour(this));
    }

    /**
     * Each intake tap as an {@link INamedIconOptions} so the value-settings
     * screen runs in "icon mode" — one auto-sized panel that fits the widest
     * tap label ("240 V" / "1 kV") with a single centred label instead of
     * cramped overlapping bubbles, while a plain scroll step still moves exactly
     * one tap. The translation key is just the tap's own display string, which
     * Minecraft renders verbatim when it isn't a registered lang key.
     */
    private INamedIconOptions[] tapOptions() {
        DebTier.Substation.Mode[] modes = sub().modes();
        INamedIconOptions[] opts = new INamedIconOptions[modes.length];
        for (int i = 0; i < modes.length; i++) {
            String lbl = modes[i].display();
            AllIcons icon = modes[i].volts() >= 1000.0 ? AllIcons.I_PRIORITY_VERY_HIGH
                    : modes[i].volts() >= 240.0 ? AllIcons.I_PRIORITY_HIGH
                    : AllIcons.I_PRIORITY_LOW;
            opts[i] = new INamedIconOptions() {
                @Override
                public AllIcons getIcon() {
                    return icon;
                }

                @Override
                public String getTranslationKey() {
                    return lbl;
                }
            };
        }
        return opts;
    }

    private static class IntakeModeScrollBehaviour extends ScrollValueBehaviour {
        private final INamedIconOptions[] options;

        IntakeModeScrollBehaviour(Component label, SmartBlockEntity be, ValueBoxTransform slot,
                                  INamedIconOptions[] options) {
            super(label, be, slot);
            this.options = options;
        }

        @Override
        public ValueSettingsBoard createBoard(Player player, BlockHitResult hitResult) {
            return new ValueSettingsBoard(label, max, 1, ImmutableList.of(Lang.component("powerkit.intake")),
                    new ScrollOptionSettingsFormatter(options));
        }
    }

    /** Slider slot base (voxel space), overridden per model. */
    protected Vec3 sliderSlotBase() {
        return VecHelper.voxelSpace(8, 1.5, 7.6); // tier-3 model, front face ~z=7.5
    }

    // -------------------------------------------------------------- PG

    @Override
    public void buildCircuit(CircuitBuilder builder) {
        // Substation layout: [0,1] intake, [2,3] Line Outlet (tiers 3/4 only),
        // then the 120 V feed pair, then the 12 V feed pair.
        boolean line = hasLineOutlet();
        int mvIdx = line ? 4 : 2;
        builder.setTerminalCount(mvIdx + 4);

        intakePositive = builder.terminalNode(0);
        intakeNegative = builder.terminalNode(1);
        primaryLoad = builder.connect((float) R_OPEN, intakePositive, intakeNegative);

        // Line Outlet — regulated source at its own voltage, isolated from the
        // intake. Ideal: electricalTick bills its draw onto primaryLoad.
        if (line) {
            FloatingNode linePos = builder.terminalNode(2);
            FloatingNode lineNeg = builder.terminalNode(3);
            lineFeed = builder.addInternalNode(ProvidedVoltageSourceCoupling.class,
                    linePos, lineNeg, (float) DebTier.FEED_OHMS);
            lineFeed.setVoltageProvider(this::lineEmf);
        }

        // 120 V Feed — regulated step-down (ratio = 120 / tap volts). Ideal
        // source: electricalTick reflects its draw onto primaryLoad.
        FloatingNode mv120Pos = builder.terminalNode(mvIdx);
        FloatingNode mv120Neg = builder.terminalNode(mvIdx + 1);
        mv120Feed = builder.addInternalNode(ProvidedVoltageSourceCoupling.class,
                mv120Pos, mv120Neg, (float) sub().mvStepDownResistance());
        mv120Feed.setVoltageProvider(this::mv120Emf);

        // 12 V Feed — regulated step-down against the live tap voltage.
        FloatingNode lvPos = builder.terminalNode(mvIdx + 2);
        FloatingNode lvNeg = builder.terminalNode(mvIdx + 3);
        lvFeed = builder.addInternalNode(ProvidedVoltageSourceCoupling.class,
                lvPos, lvNeg, (float) tier().stepDownResistance());
        lvFeed.setVoltageProvider(this::stepDownEmf);
    }

    /** Regulated 120 V feed EMF = 120 / tap volts x solved intake volts (0 while switched off). */
    protected double mv120Emf() {
        return isSwitchedOff() || mv120Blocked() ? 0.0 : Math.max(0.0, DebTier.regulatedEmf(120.0, intakeVolts(), primaryVolts(), tier().brownoutFraction(), poolVoltageFactor(Pool.MV)));
    }

    // ---------------------------------------------------- tier hooks

    @Override
    protected double primaryVolts() {
        return mode().volts();
    }

    @Override
    protected double primaryInternalResistance() {
        return mode().primaryInternalResistance();
    }

    @Override
    protected double softCap(Pool pool) {
        return pool == Pool.MV ? mode().softCapWatts() : tier().softCapWatts(pool);
    }

    @Override
    protected double hardCap(Pool pool) {
        return pool == Pool.MV ? mode().hardCapWatts() : tier().hardCapWatts(pool);
    }

    /**
     * MV pool's rail voltage = the 120 V feed's commanded EMF
     * ({@code intake x 120/tapVolts}) minus its own load sag. Computed from the
     * intake, NOT read off {@link #mv120Feed}'s node voltages: with nothing
     * wired to the 120 V Feed nubs that coupling is a floating island in PG's
     * solver and reads ~0, which made the whole board look unpowered.
     */
    @Override
    protected double mvRailVolts() {
        double emf = DebTier.regulatedEmf(120.0, intakeVolts(), primaryVolts(), tier().brownoutFraction(), poolVoltageFactor(Pool.MV));
        double current = mv120Feed != null ? Math.abs(mv120Feed.getCurrent()) : 0.0;
        return Math.max(0.0, emf - current * sub().mvStepDownResistance());
    }

    /** Above 120 V the linked appliances sit behind the real step-down (÷ efficiency); at the 120 V tap it's a 1:1 strap. */
    @Override
    protected double mvLinkedReflectionFactor() {
        return mvFeedEfficiency();
    }

    /**
     * Conversion hardware doing work: the 120 V side above the 120 V tap, plus the
     * Line Outlet whenever its voltage differs from the tap (a 1:1 strap hums not).
     */
    @Override
    protected double mvStepDownWatts() {
        double mv = primaryVolts() > 120.0 ? linkedWatts[Pool.MV.ordinal()] + mv120FeedWatts : 0.0;
        return mv + (lineEfficiency() < 1.0 ? lineFeedWatts : 0.0);
    }

    @Override
    protected double intakeDisplayVolts() {
        return intakeVoltsSynced;
    }

    @Override
    protected void meterFeeds() {
        double lineCurrent = lineFeed != null ? Math.abs(lineFeed.getCurrent()) : 0.0;
        lineFeedWatts = (float) (lineRailVolts() * lineCurrent);

        double mv120Current = mv120Feed != null ? Math.abs(mv120Feed.getCurrent()) : 0.0;
        mv120FeedWatts = (float) (mvRailVolts() * mv120Current);

        double lvCurrent = lvFeed != null ? Math.abs(lvFeed.getCurrent()) : 0.0;
        float lvWatts = (float) (lvRailVolts() * lvCurrent);

        // The Line Outlet and the 120 V feed both count against the MV pool.
        externalWatts[Pool.MV.ordinal()] = lineFeedWatts + mv120FeedWatts;
        externalWatts[Pool.LV.ordinal()] = lvWatts;
    }

    @Override
    protected double reflectedIdealFeedWatts() {
        // Base handles the 12 V side. Add the regulated 120 V feed and the
        // Line Outlet (both ideal sources), each through its own converter.
        return super.reflectedIdealFeedWatts() + mv120FeedWatts / mvFeedEfficiency()
                + lineFeedWatts / lineEfficiency();
    }

    // ---------------------------------------------------- thermal

    /** Base heat ({@link DebRectifierBlockEntity#thermalHeatWatts()}) + this substation's 120 V and Line Outlet conversion losses. */
    @Override
    protected double thermalHeatWatts() {
        return super.thermalHeatWatts()
                + (1.0 / mvFeedEfficiency() - 1.0) * mv120FeedWatts
                + (1.0 / lineEfficiency() - 1.0) * lineFeedWatts;
    }

    @Override
    protected void postElectricalTick(ServerLevel server) {
        intakeVoltsSynced = (float) intakeVolts();
        super.postElectricalTick(server); // applies thermalHeatWatts() to the ThermalBehaviour
    }

    /** Line Outlet draw (W). Client-safe (synced). */
    public float getLineFeedWatts() {
        return lineFeedWatts;
    }

    /** Short label of the selected tap ("240 V", "1 kV", …). */
    public String modeLabelText() {
        return mode().label();
    }

    // --- viewer layout (per model) -------------------------------

    /** One face-plate readout: what text, where on the model. */
    public record ViewerSpec(String label, String value, boolean fault, float cx, float baseY) {}

    /** Viewer plates' front-face Z (block units). Tier 3: z=7.5; tier 4: z=6.5. */
    public float viewerPlateZ() {
        return (7.5f + 0.05f) / 16f;
    }

    static String pct(float load) {
        return PowerKitReadout.percent(load) + "%";
    }

    /**
     * The face-plate readouts for this model, in draw order. Tier 3 is a
     * 5-plate cross ({@code deb_rectifier_tier_3}); tier 4 overrides with its
     * 6-plate 2&times;3 grid.
     */
    public java.util.List<ViewerSpec> viewerSpecs() {
        float b = 3.1f; // tier-3 bottom row; mid +4, top +8
        return java.util.List.of(
                new ViewerSpec("LINE", Integer.toString(Math.round(getLineFeedWatts())), false, 5f, b),
                new ViewerSpec("12v", pct(getRailLoad(Pool.LV)), isRailFaulted(Pool.LV), 11f, b),
                new ViewerSpec("TEMP", Math.round(getTemperatureC()) + "°",
                        getTemperatureC() >= overheatCelsius() * 0.8, 5f, b + 4f),
                new ViewerSpec("120v", pct(getRailLoad(Pool.MV)), isRailFaulted(Pool.MV), 11f, b + 4f),
                new ViewerSpec(Lang.component("powerkit.usage").getString(),
                        isSwitchedOff() ? Lang.component("common.off_caps").getString()
                                : Integer.toString(Math.round(getTotalUsageWatts())),
                        isSwitchedOff(), 8f, b + 8f));
    }

    // ---------------------------------------------------- goggle + NBT

    private static final String GK = "createinteroperable.goggle.power_kit.";

    @Override
    protected void appendIntakeTapTooltip(List<Component> tooltip, boolean sneaking) {
        if (!sneaking) {
            return;
        }
        CreateLang.builder()
                .add(Component.translatable(GK + "intake_mode",
                        Component.literal(mode().label()).withStyle(ChatFormatting.AQUA)))
                .style(ChatFormatting.GRAY)
                .forGoggles(tooltip, 1);
    }

    /** The Line Outlet: its voltage; sneaking adds its draw. */
    @Override
    protected void appendGoggleExtras(List<Component> tooltip, boolean sneaking) {
        if (!hasLineOutlet()) {
            return;
        }
        Component volts = Component.literal(PowerKitLabels.volts(lineVolts())).withStyle(ChatFormatting.AQUA);
        Component line = sneaking
                ? Component.translatable(GK + "line_outlet_detail", volts,
                        Component.literal(Integer.toString(Math.round(lineFeedWatts))).withStyle(ChatFormatting.AQUA))
                : Component.translatable(GK + "line_outlet", volts);
        CreateLang.builder()
                .add(line)
                .style(ChatFormatting.GRAY)
                .forGoggles(tooltip, 1);
        // The temperature line is emitted by DebRectifierBlockEntity#appendTemperatureTooltip for every tier.
    }

    @Override
    protected void read(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        lineFeedWatts = tag.getFloat("LineFeedWatts");
        mv120FeedWatts = tag.getFloat("Mv120FeedWatts");
        intakeVoltsSynced = tag.getFloat("IntakeVolts");
        lineIndex = tag.contains("LineVoltsIndex") ? tag.getInt("LineVoltsIndex") : -1;
        controls().read(tag);
        // TemperatureC round-trips in DebRectifierBlockEntity#read/#write
    }

    @Override
    protected void write(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putFloat("LineFeedWatts", lineFeedWatts);
        tag.putFloat("Mv120FeedWatts", mv120FeedWatts);
        tag.putFloat("IntakeVolts", intakeVoltsSynced);
        if (lineIndex >= 0) {
            tag.putInt("LineVoltsIndex", lineIndex);
        }
        controls().write(tag);
    }
}
