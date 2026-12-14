package com.cio.createinteroperable.inverter.cee;

import com.cio.createinteroperable.compat.CeeCanon;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.ui.GoggleText;
import com.george_vi.electroenergetics.CEESoundEvents;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.utility.CreateLang;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;
import com.cio.createinteroperable.inverter.cee.client.InverterClient;

/**
 * The DC to AC Inverter's settings and readings. Settings (on/off, frequency, voltage
 * setpoint, phase sequence) are saved here and pushed into the {@link InverterDevice} every
 * tick; its solved readings come back and are synced to clients for the visor, the panel and
 * the goggles. Sounds are the transformer room's, not a computer's: CEE's electric hum
 * (client, {@link InverterClient}), its voltage regulator click on every tap change, its
 * contactor on the on/off button and its breaker trip on a short.
 */
public class InverterBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
    /** A state change or setting reaches clients within this many ticks... */
    private static final int SYNC_EVERY_TICKS = 4;
    /**
     * ...and the readings are refreshed this often while the DC input is live, whatever changed.
     * (0.1.230-0.1.235 only resent when power moved by 25 W or DC by 0.5 V from the tick before, so
     * a light load or a slow drift left the panel and visor showing stale numbers for good.)
     */
    private static final int REFRESH_TICKS = 10;
    private static final float KNOB_EASE = 0.35f;
    /** The frequency knob's sweep, degrees, as the Radio Telephone Exchange's knobs. */
    public static final float KNOB_SWEEP = 270f;
    public static final int MAX_SETPOINT = (int) InverterDevice.MAX_DC;

    private boolean enabled;
    private double frequency = InverterDevice.DEFAULT_HZ;
    private int setpoint;
    private boolean reversed;
    private boolean tripped;
    /** Run its own grid whatever is on the output, ignoring any other source (the switch under the panel's cover). */
    private boolean override;

    // Readings, synced.
    private double dcVolts;
    private double dcAmps;
    private final double[] phaseVolts = new double[3];
    private final double[] lineVolts = new double[3];
    private final double[] phaseAmps = new double[3];
    private final double[] phaseWatts = new double[3];
    private double acWatts;
    private double hz;
    /** The thermal image is spent: the current limit is folded back to the rated current. */
    private boolean foldedBack;
    private int tap = InverterDevice.TAPS;
    private InverterDevice.State state = InverterDevice.State.OFF;
    /** What its phase pins see from outside (0 V while it forms its own grid), and why it does what it does. */
    private double gridVolts, gridHz, gridTarget, noteA, noteB;
    private boolean gridAcb;
    private GridTie.Note note = GridTie.Note.NONE;
    /**
     * Server: the last {@link #SWING_TICKS} ticks' readings, so the panel can show how far each
     * voltage moves from tick to tick (CEE devices measure once a tick, so this is what they see).
     * Synced: the lowest and highest of each over that window.
     */
    static final int SWING_TICKS = 20;
    private final double[][] lineHistory = new double[3][SWING_TICKS], phaseHistory = new double[3][SWING_TICKS];
    private int historyAt, historyCount;
    private final double[] lineMin = new double[3], lineMax = new double[3], phaseMin = new double[3], phaseMax = new double[3];

    private InverterDevice device;
    private int lastTapSteps = Integer.MIN_VALUE;
    private int lastTrips = Integer.MIN_VALUE;
    private boolean dirty;

    /** Client: the frequency knob's eased angle, and the push button's travel (0 out, 1 in). */
    private float freqKnob = Float.NaN, prevFreqKnob;
    private float button, prevButton;
    /** Client-only hum handle, typed loosely so this common class never names a client class. */
    public Object soundInstance;

    public InverterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(new ComputerLinkBehaviour(this));
    }

    // --- settings ------------------------------------------------------------------

    public boolean isEnabled() {
        return enabled;
    }

    /** Switches on or off; switching on resets a trip. */
    public void setEnabled(boolean on) {
        if (on == enabled && !(on && tripped)) {
            return;
        }
        enabled = on;
        if (on) {
            tripped = false;
            if (device != null) {
                device.core.tripped = false;
            }
        }
        play(on ? CEESoundEvents.CONTACT_CLOSE.get() : CEESoundEvents.CONTACT_OPEN.get(), 0.8f, 1.0f);
        changed();
    }

    public double frequency() {
        return frequency;
    }

    public void setFrequency(double hz) {
        double clamped = clampHz(hz);
        if (clamped != frequency) {
            frequency = clamped;
            changed();
        }
    }

    public static double clampHz(double hz) {
        if (!Double.isFinite(hz)) {
            return InverterDevice.DEFAULT_HZ;
        }
        return Math.round(Math.max(InverterDevice.MIN_HZ, Math.min(InverterDevice.MAX_HZ, hz)) * 10.0) / 10.0;
    }

    /** Phase-to-neutral RMS volts held by the regulator; 0 follows the DC input. */
    public int setpoint() {
        return setpoint;
    }

    public void setSetpoint(int volts) {
        int clamped = clampSetpoint(volts);
        if (clamped != setpoint) {
            setpoint = clamped;
            changed();
        }
    }

    public static int clampSetpoint(int volts) {
        return Math.max(0, Math.min(MAX_SETPOINT, volts));
    }

    /** True for the ACB phase sequence (L2 and L3 swapped), which reverses a three-phase motor. */
    public boolean isReversed() {
        return reversed;
    }

    public void setReversed(boolean reversed) {
        if (reversed != this.reversed) {
            this.reversed = reversed;
            changed();
        }
    }

    public boolean isOverride() {
        return override;
    }

    public void setOverride(boolean on) {
        if (on != override) {
            override = on;
            play(on ? CEESoundEvents.CONTACT_CLOSE.get() : CEESoundEvents.CONTACT_OPEN.get(), 0.6f, on ? 0.8f : 0.7f);
            changed();
        }
    }

    /**
     * Frequency and phase sequence come from the grid it follows: the panel and the in-world knob
     * lock them (the override under the panel's cover is the way out).
     */
    public boolean isFrequencyLocked() {
        return isFollowingGrid();
    }

    public boolean isTripped() {
        return tripped;
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
            pushSettings();
            sendData();
        }
    }

    // --- readings --------------------------------------------------------------------

    /** The rating of this inverter's block, watts. */
    public double maxPower() {
        return InverterBlockKind.maxPowerOf(getBlockState());
    }

    /** The rating in whole kW, for the texts that name it. */
    public String maxKw() {
        return String.valueOf(Math.round(maxPower() / 1000));
    }

    public InverterDevice.State state() {
        return state;
    }

    /** DC volts at the input pins, signed (negative = reversed). */
    public double dcVolts() {
        return dcVolts;
    }

    public double dcAmps() {
        return dcAmps;
    }

    /** RMS volts between phase {@code phase} and the next: 0 = L1-L2, 1 = L2-L3, 2 = L3-L1. Measured, not derived. */
    public double lineVolts(int phase) {
        return lineVolts[phase];
    }

    public double phaseVolts(int phase) {
        return phaseVolts[phase];
    }

    public double phaseAmps(int phase) {
        return phaseAmps[phase];
    }

    public double phaseWatts(int phase) {
        return phaseWatts[phase];
    }

    public double acWatts() {
        return acWatts;
    }

    /** The frequency actually running (the setting, capped by the server's micro-ticks). */
    public double runningHz() {
        return hz;
    }

    public int tap() {
        return tap;
    }

    /** Putting out AC: its own grid, or feeding someone else's. */
    public boolean isRunning() {
        return state == InverterDevice.State.RUNNING || state == InverterDevice.State.LIMIT || state == InverterDevice.State.GRID;
    }

    /** Following another source's grid: frequency and sequence are the grid's, not the settings. */
    public boolean isFollowingGrid() {
        return state == InverterDevice.State.GRID;
    }

    /** Phase volts seen on the pins from outside; 0 when nothing is there or while it forms its own grid. */
    public double gridVolts() {
        return gridVolts;
    }

    public double gridHz() {
        return gridHz;
    }

    public boolean isGridAcb() {
        return gridAcb;
    }

    /** Following: the phase voltage it tops the grid up to. */
    public double gridTarget() {
        return gridTarget;
    }

    public GridTie.Note note() {
        return note;
    }

    /** The note's id for computers ({@code "none"}, {@code "dc_too_low"}, {@code "lost"}, ...). */
    public String noteKey() {
        return note.key();
    }

    /** The note as a sentence, with its numbers; null for none. */
    public Component noteText() {
        return switch (note) {
            case NONE -> null;
            case DC_TOO_LOW -> Lang.component("inverter.note.dc_too_low", fmt(noteA), fmt(noteB));
            case BAD_FREQUENCY -> Lang.component("inverter.note.bad_frequency", String.format("%.1f", noteA), fmt(noteB));
            case NOT_AC -> Lang.component("inverter.note.not_ac");
            case LOST -> Lang.component("inverter.note.lost", fmt(noteA));
            case FOREIGN -> Lang.component("inverter.note.foreign");
            case BACKFEED -> Lang.component("inverter.note.backfeed", fmt(noteA));
            case OVERRIDE -> Lang.component("inverter.note.override");
            case HOLDING -> Lang.component("inverter.note.holding", fmt(noteA));
            case STANDBY -> Lang.component("inverter.note.standby", fmt(noteA));
        };
    }

    /**
     * The short form of the note for a small display (the goggles' line), or null when the note is
     * not worth interrupting a panel for: none, standing by, a hold-off countdown, the override
     * (which has its own banner).
     */
    public Component noteBanner() {
        return switch (note) {
            case NONE, STANDBY, HOLDING, OVERRIDE -> null;
            default -> Lang.component("inverter.note_short." + note.key(), fmt(noteA));
        };
    }

    /** Whether {@link #noteBanner} is a fault that keeps the inverter from joining a grid (red), else a caution (amber). */
    public boolean noteIsFault() {
        return note.isFault();
    }

    private ChatFormatting noteColor() {
        return note.isFault() ? ChatFormatting.RED : note == GridTie.Note.STANDBY ? ChatFormatting.GRAY : ChatFormatting.GOLD;
    }

    /** DC within the input window: the visor and panel light up. */
    public boolean isPowered() {
        return getBlockState().hasProperty(BlockStateProperties.POWERED) && getBlockState().getValue(BlockStateProperties.POWERED);
    }

    /** Phase offset of L{@code phase + 1} from L1, degrees (lagging is negative). */
    public double phaseOffset(int phase) {
        boolean reversed = isFollowingGrid() ? gridAcb : this.reversed;
        return switch (phase) {
            case 1 -> reversed ? -240 : -120;
            case 2 -> reversed ? -120 : -240;
            default -> 0;
        };
    }

    // --- tick --------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (level instanceof ServerLevel server) {
            serverTick(server);
        } else if (level != null && level.isClientSide) {
            CatnipServices.PLATFORM.executeOnClientOnly(() -> () -> InverterClient.tick(this));
        }
    }

    private void serverTick(ServerLevel server) {
        if (device == null || !device.isValid()) {
            device = DevicesSavedData.load(server).getDevice(worldPosition, InverterDevice.class);
            lastTapSteps = lastTrips = Integer.MIN_VALUE;
        }
        if (device == null) {
            return;
        }
        if (lastTrips == Integer.MIN_VALUE) {
            lastTrips = device.core.trips;
            lastTapSteps = device.core.tapSteps;
        }
        if (takeAbuse(server, ConverterAbuse.damage() && device.core.trips != lastTrips)) {
            return;
        }
        if (device.core.trips != lastTrips) {
            lastTrips = device.core.trips;
            tripped = true;
            enabled = false;
            play(CEESoundEvents.MCB_TRIP.get(), 1.0f, 1.0f);
            ComputerLinkBehaviour.event(this, "inverter_trip");
            setChanged();
            dirty = true;
        }
        if (device.core.tapSteps != lastTapSteps) {
            lastTapSteps = device.core.tapSteps;
            play(CEESoundEvents.VOLTAGE_REGULATOR.get(), 0.5f, 1.0f);
        }
        pushSettings();

        InverterDevice.State was = state;
        dcVolts = device.core.dcVolts();
        dcAmps = device.core.dcAmps;
        acWatts = device.core.acWatts;
        hz = device.core.effectiveHz();
        foldedBack = device.core.foldedBack();
        tap = device.core.tap();
        state = device.core.state;
        for (int i = 0; i < 3; i++) {
            phaseVolts[i] = device.core.phaseVolts[i];
            lineVolts[i] = device.core.lineVolts[i];
            phaseAmps[i] = device.core.phaseAmps[i];
            phaseWatts[i] = device.core.phaseWatts[i];
        }
        if (state != was) {
            ComputerLinkBehaviour.event(this, "inverter_state", state.key());
            dirty = true;
        }
        recordSwing();
        GridSense.Reading grid = device.core.grid.reading();
        double seen = grid.present() ? grid.rms() : 0;
        if (Math.abs(seen - gridVolts) > 1) {
            dirty = true;
        }
        gridVolts = seen;
        gridHz = grid.present() ? grid.hz() : 0;
        gridAcb = grid.reversed();
        gridTarget = device.core.grid.target();
        noteA = device.core.grid.noteA();
        noteB = device.core.grid.noteB();
        if (device.core.grid.note() != note) {
            note = device.core.grid.note();
            ComputerLinkBehaviour.event(this, "inverter_grid", note.key());
            dirty = true;
        }

        boolean powered = Math.abs(dcVolts) >= InverterDevice.MIN_DC;
        BlockState blockState = getBlockState();
        if (blockState.hasProperty(BlockStateProperties.POWERED) && blockState.getValue(BlockStateProperties.POWERED) != powered) {
            server.setBlock(worldPosition, blockState.setValue(BlockStateProperties.POWERED, powered), Block.UPDATE_CLIENTS);
        }
        long phase = server.getGameTime() + worldPosition.asLong();
        if (powered && phase % REFRESH_TICKS == 0) {
            dirty = true;
        }
        if (dirty && phase % SYNC_EVERY_TICKS == 0) {
            dirty = false;
            sendData();
        }
    }

    /** Adds this tick's readings to the window and refreshes the synced lows and highs. */
    private void recordSwing() {
        if (!isRunning()) {
            historyCount = 0;
            for (int i = 0; i < 3; i++) {
                lineMin[i] = lineMax[i] = phaseMin[i] = phaseMax[i] = 0;
            }
            return;
        }
        for (int i = 0; i < 3; i++) {
            lineHistory[i][historyAt] = lineVolts[i];
            phaseHistory[i][historyAt] = phaseVolts[i];
        }
        historyAt = (historyAt + 1) % SWING_TICKS;
        historyCount = Math.min(SWING_TICKS, historyCount + 1);
        for (int i = 0; i < 3; i++) {
            double lo = Double.MAX_VALUE, hi = 0, plo = Double.MAX_VALUE, phi = 0;
            for (int k = 0; k < historyCount; k++) {
                lo = Math.min(lo, lineHistory[i][k]);
                hi = Math.max(hi, lineHistory[i][k]);
                plo = Math.min(plo, phaseHistory[i][k]);
                phi = Math.max(phi, phaseHistory[i][k]);
            }
            if (Math.abs(lo - lineMin[i]) > 1 || Math.abs(hi - lineMax[i]) > 1) {
                dirty = true;
            }
            lineMin[i] = lo;
            lineMax[i] = hi;
            phaseMin[i] = plo;
            phaseMax[i] = phi;
        }
    }

    /** Lowest / highest RMS volts between phase {@code pair} and the next over the last second. */
    public double lineMin(int pair) {
        return lineMin[pair];
    }

    public double lineMax(int pair) {
        return lineMax[pair];
    }

    /** Lowest / highest RMS volts per phase over the last second. */
    public double phaseMin(int phase) {
        return phaseMin[phase];
    }

    public double phaseMax(int phase) {
        return phaseMax[phase];
    }

    /**
     * The voltage between phases moves noticeably from tick to tick: more than 2 V and 2 % of its
     * value, over the last second, on any pair.
     */
    public boolean isLineSwinging() {
        for (int i = 0; i < 3; i++) {
            double spread = lineMax[i] - lineMin[i];
            if (spread > 2 && spread > 0.02 * lineMax[i]) {
                return true;
            }
        }
        return false;
    }

    /** The swing is the frequency's doing: it isn't a whole multiple of 10 Hz, so a tick never holds whole half-cycles. */
    public boolean isSwingFromFrequency() {
        double tenths = runningHz() / 10.0;
        return Math.abs(tenths - Math.round(tenths)) > 0.02;
    }

    private final ConverterAbuse abuse = new ConverterAbuse();

    public ConverterAbuse abuse() {
        return abuse;
    }

    /** Lets abuse take its toll. True when the unit just blew apart or burnt out. */
    private boolean takeAbuse(net.minecraft.server.level.ServerLevel server, boolean shorted) {
        double amps = Math.max(device.core.phaseAmps[0], Math.max(device.core.phaseAmps[1], device.core.phaseAmps[2]));
        double dc = device.core.dcVolts();
        if (!abuse.tick(server, worldPosition, amps / device.core.ratedAmps, shorted,
                dc > 1.05 * Inverting.MAX_DC, dc <= -Inverting.MIN_DC)) {
            return false;
        }
        enabled = false;
        setChanged();
        if (!isRemoved()) {
            sendData();
        }
        return true;
    }

    private void pushSettings() {
        if (device == null) {
            return;
        }
        device.core.enabled = enabled && !abuse.isBurnt();
        device.core.frequency = frequency;
        device.core.setpoint = setpoint;
        device.core.reversed = reversed;
        device.core.tripped = tripped;
        device.core.override = override;
    }

    private void play(SoundEvent sound, float volume, float pitch) {
        if (level != null && !level.isClientSide) {
            level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
        }
    }

    // --- client animation (called from InverterClient) ----------------------------------

    public void animate(float freqTarget) {
        prevFreqKnob = Float.isNaN(freqKnob) ? freqTarget : freqKnob;
        freqKnob = prevFreqKnob + (freqTarget - prevFreqKnob) * KNOB_EASE;
        prevButton = button;
        button += ((enabled ? 1f : 0f) - button) * 0.5f;
    }

    /** Degrees clockwise from straight up for {@code hz} on the frequency knob. */
    public static float knobDegrees(double hz) {
        double fraction = (hz - InverterDevice.MIN_HZ) / (InverterDevice.MAX_HZ - InverterDevice.MIN_HZ);
        return (float) (-KNOB_SWEEP / 2 + KNOB_SWEEP * Math.max(0, Math.min(1, fraction)));
    }

    public float freqKnobDegrees(float partialTicks) {
        return Float.isNaN(freqKnob) ? knobDegrees(frequency) : prevFreqKnob + (freqKnob - prevFreqKnob) * partialTicks;
    }

    /** The push button's travel into the box, 0-1 (in = on). */
    public float buttonTravel(float partialTicks) {
        return prevButton + (button - prevButton) * partialTicks;
    }

    // --- goggles + NBT -------------------------------------------------------------------

    /**
     * Goggles, the same on both inverter blocks. The short readout stays narrow (Create's goggle box
     * doesn't wrap, so one long line widens it all): name, state, DC in, one line for what it puts
     * out (volts between phases, the figure devices across two phases get), the load, and a short
     * headline when something needs explaining. Sneaking adds the explanations, wrapped
     * ({@link GoggleText}), and the detail: per-phase volts, sequence, each phase, the regulator.
     */
    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        CreateLang.builder().add(getBlockState().getBlock().getName()).style(ChatFormatting.WHITE).forGoggles(tooltip);
        CeeCanon.addGoggleWarning(tooltip);
        if (abuse.isBurnt()) {
            net.createmod.catnip.lang.LangBuilder burnt = Lang.translate("converter.burnt").style(ChatFormatting.RED);
            burnt.forGoggles(tooltip, 1);
            return true;
        }
        ChatFormatting stateColor = switch (state) {
            case RUNNING, GRID -> ChatFormatting.GREEN;
            case LIMIT, OFF, SYNCING, STARTING -> ChatFormatting.GOLD;
            default -> ChatFormatting.RED;
        };
        Lang.translate("inverter.state." + state.key(), maxKw()).style(stateColor).forGoggles(tooltip, 1);
        Lang.translate("inverter.goggles.dc", fmt(dcVolts), fmt(dcAmps)).style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
        boolean forming = state == InverterDevice.State.RUNNING || state == InverterDevice.State.LIMIT;
        Component seq = Lang.component((forming ? reversed : gridAcb) ? "inverter.seq.acb" : "inverter.seq.abc");
        double meanLineVolts = (lineVolts[0] + lineVolts[1] + lineVolts[2]) / 3;
        if (forming) {
            Lang.translate("inverter.goggles.ac_short", fmt(meanLineVolts), String.format("%.1f", hz))
                    .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
        } else if (gridVolts > 0) {
            // A balanced grid's volts between phases: sqrt(3) times what each phase reads to the star point.
            Lang.translate("inverter.goggles.grid_short", fmt(gridVolts * Math.sqrt(3)), String.format("%.1f", gridHz))
                    .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
        }
        // Back-fed, the delivered power reads 0 (it is clamped); the back-feed line below gives the real figure.
        if (isRunning() && note != GridTie.Note.BACKFEED) {
            double rated = InverterCore.ratedAmps(maxPower());
            double worst = Math.max(phaseAmps[0], Math.max(phaseAmps[1], phaseAmps[2]));
            Lang.translate("inverter.goggles.load", fmt(acWatts), String.format("%.1f", worst), String.format("%.1f", rated))
                    .style(worst > rated * 0.9 ? ChatFormatting.GOLD : ChatFormatting.GRAY).forGoggles(tooltip, 1);
            if (foldedBack) {
                Lang.translate("inverter.goggles.foldback").style(ChatFormatting.GOLD).forGoggles(tooltip, 1);
            }
        }
        boolean swinging = isRunning() && isLineSwinging();
        double lo = Math.min(lineMin[0], Math.min(lineMin[1], lineMin[2]));
        double hi = Math.max(lineMax[0], Math.max(lineMax[1], lineMax[2]));
        if (swinging) {
            Lang.translate("inverter.goggles.swing_short", fmt(lo), fmt(hi)).style(ChatFormatting.GOLD).forGoggles(tooltip, 1);
        }
        if (note != GridTie.Note.NONE) {
            Lang.translate("inverter.note_short." + note.key(), fmt(noteA)).style(noteColor()).forGoggles(tooltip, 1);
        }
        if (!isPlayerSneaking) {
            Lang.translate("tooltip.hold_sneak").style(ChatFormatting.DARK_GRAY).forGoggles(tooltip, 1);
            return true;
        }

        // --- sneaking: the explanations, wrapped, then the detail ---
        Component noteText = noteText();
        if (noteText != null) {
            GoggleText.wrapped(tooltip, noteText, ChatFormatting.GRAY, 1);
        }
        if (swinging) {
            GoggleText.wrapped(tooltip, isSwingFromFrequency()
                    ? Lang.component("inverter.goggles.swing", fmt(lo), fmt(hi), String.format("%.1f", runningHz()))
                    : Lang.component("inverter.goggles.swing_load", fmt(lo), fmt(hi)), ChatFormatting.GRAY, 1);
        }
        if (isRunning()) {
            double meanPhaseVolts = (phaseVolts[0] + phaseVolts[1] + phaseVolts[2]) / 3;
            Lang.translate("inverter.goggles.per_phase", fmt(meanPhaseVolts), seq).style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
            for (int i = 0; i < 3; i++) {
                Lang.translate("inverter.goggles.phase", i + 1, fmt(phaseVolts[i]), String.format("%.1f", phaseAmps[i]),
                        fmt(phaseWatts[i]), Math.round(-phaseOffset(i))).style(ChatFormatting.DARK_AQUA).forGoggles(tooltip, 2);
            }
            Lang.translate("inverter.goggles.line", fmt(lineVolts[0]), fmt(lineVolts[1]), fmt(lineVolts[2]))
                    .style(ChatFormatting.DARK_AQUA).forGoggles(tooltip, 2);
        } else if (gridVolts > 0) {
            Lang.translate("inverter.goggles.grid", fmt(gridVolts), String.format("%.1f", gridHz), seq)
                    .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
        }
        if (isFollowingGrid()) {
            Lang.translate("inverter.goggles.grid_target", fmt(gridTarget)).style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
        } else {
            (setpoint == 0 ? Lang.translate("inverter.goggles.follow")
                    : Lang.translate("inverter.goggles.regulated", setpoint, tap, InverterDevice.TAPS))
                    .style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
        }
        return true;
    }

    private static String fmt(double v) {
        return String.valueOf(Math.round(v));
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        abuse.read(tag);
        enabled = tag.getBoolean("Enabled");
        frequency = tag.contains("Frequency") ? clampHz(tag.getDouble("Frequency")) : InverterDevice.DEFAULT_HZ;
        setpoint = clampSetpoint(tag.getInt("Setpoint"));
        reversed = tag.getBoolean("Reversed");
        tripped = tag.getBoolean("Tripped");
        override = tag.getBoolean("Override");
        if (clientPacket) {
            dcVolts = tag.getDouble("DcVolts");
            dcAmps = tag.getDouble("DcAmps");
            acWatts = tag.getDouble("AcWatts");
            hz = tag.getDouble("Hz");
            foldedBack = tag.getBoolean("FoldedBack");
            tap = tag.getInt("Tap");
            for (int i = 0; i < 3; i++) {
                phaseVolts[i] = tag.getDouble("V" + i);
                lineVolts[i] = tag.getDouble("LL" + i);
                phaseAmps[i] = tag.getDouble("A" + i);
                phaseWatts[i] = tag.getDouble("W" + i);
            }
            state = InverterDevice.State.OFF;
            for (InverterDevice.State s : InverterDevice.State.values()) {
                if (s.name().equals(tag.getString("State"))) {
                    state = s;
                }
            }
            gridVolts = tag.getDouble("GridVolts");
            gridHz = tag.getDouble("GridHz");
            gridAcb = tag.getBoolean("GridAcb");
            gridTarget = tag.getDouble("GridTarget");
            noteA = tag.getDouble("NoteA");
            noteB = tag.getDouble("NoteB");
            for (int i = 0; i < 3; i++) {
                lineMin[i] = tag.getDouble("LLmin" + i);
                lineMax[i] = tag.getDouble("LLmax" + i);
                phaseMin[i] = tag.getDouble("Vmin" + i);
                phaseMax[i] = tag.getDouble("Vmax" + i);
            }
            note = GridTie.Note.NONE;
            for (GridTie.Note n : GridTie.Note.values()) {
                if (n.name().equals(tag.getString("Note"))) {
                    note = n;
                }
            }
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        abuse.write(tag);
        tag.putBoolean("Enabled", enabled);
        tag.putDouble("Frequency", frequency);
        tag.putInt("Setpoint", setpoint);
        tag.putBoolean("Reversed", reversed);
        tag.putBoolean("Tripped", tripped);
        tag.putBoolean("Override", override);
        if (clientPacket) {
            tag.putDouble("DcVolts", dcVolts);
            tag.putDouble("DcAmps", dcAmps);
            tag.putDouble("AcWatts", acWatts);
            tag.putDouble("Hz", hz);
            tag.putBoolean("FoldedBack", foldedBack);
            tag.putInt("Tap", tap);
            for (int i = 0; i < 3; i++) {
                tag.putDouble("V" + i, phaseVolts[i]);
                tag.putDouble("LL" + i, lineVolts[i]);
                tag.putDouble("A" + i, phaseAmps[i]);
                tag.putDouble("W" + i, phaseWatts[i]);
            }
            tag.putString("State", state.name());
            tag.putDouble("GridVolts", gridVolts);
            tag.putDouble("GridHz", gridHz);
            tag.putBoolean("GridAcb", gridAcb);
            tag.putDouble("GridTarget", gridTarget);
            tag.putDouble("NoteA", noteA);
            tag.putDouble("NoteB", noteB);
            tag.putString("Note", note.name());
            for (int i = 0; i < 3; i++) {
                tag.putDouble("LLmin" + i, lineMin[i]);
                tag.putDouble("LLmax" + i, lineMax[i]);
                tag.putDouble("Vmin" + i, phaseMin[i]);
                tag.putDouble("Vmax" + i, phaseMax[i]);
            }
        }
    }
}
