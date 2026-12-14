package com.cio.createinteroperable.inverter.cee;

import com.cio.createinteroperable.compat.CeeCanon;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.ui.GoggleText;
import com.george_vi.electroenergetics.CEESoundEvents;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.utility.CreateLang;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import com.cio.createinteroperable.inverter.cee.client.RectifierClient;

/**
 * A three-phase rectifier's settings and readings, shared by every block that is one: the CEE
 * Rectifier ({@link RectifierBlockEntity}, DC out on Electro Energetics pins) and the CEE
 * Grid-Coupling Rectifier (DC out on Power Grid terminals). The host block entity owns one,
 * forwards its tick, NBT and goggles here, and says where its {@link RectifierCore} is; the
 * panel, the in-world knob, the visor, the settings packet and the computer peripheral all work
 * on this, so they serve both blocks alike.
 *
 * <p>On/off and a DC setpoint (0 = unregulated) are pushed into the core every tick; its solved
 * readings come back and are synced to clients.</p>
 */
public final class RectifierState {
    /** A block entity that is a rectifier. */
    public interface Host {
        RectifierState rectifier();

        /** Server: the device's core, or null while it isn't loaded. */
        @Nullable
        RectifierCore core(ServerLevel level);
    }

    private static final int SYNC_EVERY_TICKS = 4;
    private static final int REFRESH_TICKS = 10;
    public static final int MAX_SETPOINT = RectifierDevice.MAX_SETPOINT;
    public static final float KNOB_SWEEP = 270f;

    private final SmartBlockEntity be;
    private final Host host;
    private final double maxPower;

    private boolean enabled;
    private int setpoint;
    private boolean tripped;

    // Readings, synced.
    private double dcVolts, dcAmps, dcWatts, rippleVolts, acWatts, dcNatural, hz;
    private boolean reversed, steadyAc;
    /** The thermal image is spent: held at the rated current. */
    private boolean foldedBack;
    /** Why the last trip happened. */
    private Rectifying.Fault fault = Rectifying.Fault.NONE;
    private final double[] phaseVolts = new double[3];
    private final double[] lineVolts = new double[3];
    private final double[] phaseAmps = new double[3];
    private int tap = RectifierDevice.TAPS;
    private RectifierDevice.State state = RectifierDevice.State.OFF;

    @Nullable
    private RectifierCore core;
    private int lastTapSteps = Integer.MIN_VALUE;
    private int lastTrips = Integer.MIN_VALUE;
    private boolean dirty;

    private float button, prevButton;
    /** Client: the output knob's eased angle. */
    private float outputKnob = Float.NaN, prevOutputKnob;
    /** Client-only hum handle, typed loosely so this common class never names a client class. */
    public Object soundInstance;

    public <T extends SmartBlockEntity & Host> RectifierState(T be, double maxPower) {
        this.be = be;
        this.host = be;
        this.maxPower = maxPower;
    }

    /** The rectifier {@code be} is, or null. */
    @Nullable
    public static RectifierState of(@Nullable BlockEntity be) {
        return be instanceof Host host ? host.rectifier() : null;
    }

    public SmartBlockEntity blockEntity() {
        return be;
    }

    // --- settings ------------------------------------------------------------------

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean on) {
        if (on == enabled && !(on && tripped)) {
            return;
        }
        enabled = on;
        if (on) {
            tripped = false;
            if (core != null) {
                core.tripped = false;
            }
        }
        play(on ? CEESoundEvents.CONTACT_CLOSE.get() : CEESoundEvents.CONTACT_OPEN.get(), 0.8f, 1.0f);
        changed();
    }

    /** DC volts the regulator holds; 0 = unregulated (the bridge's natural output). */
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

    public boolean isTripped() {
        return tripped;
    }

    private void changed() {
        be.setChanged();
        if (be.getLevel() != null && !be.getLevel().isClientSide) {
            pushSettings();
            be.sendData();
        }
    }

    // --- readings --------------------------------------------------------------------

    public double maxPower() {
        return maxPower;
    }

    public String maxKw() {
        return String.valueOf(Math.round(maxPower() / 1000));
    }

    /** The rated DC current, amps: the nameplate at {@link Rectifying#RATED_DC_VOLTS}. */
    public double ratedAmps() {
        return maxPower() / Rectifying.RATED_DC_VOLTS;
    }

    /** The rated DC current as the state texts name it. */
    public String ratedAmpsText() {
        return String.format(java.util.Locale.ROOT, "%.1f", ratedAmps());
    }

    /** Why the last trip happened ({@code NONE} when it never tripped). */
    public Rectifying.Fault fault() {
        return fault;
    }

    /** The thermal image is spent: the current limit is folded back to the rated current. */
    public boolean isFoldedBack() {
        return foldedBack;
    }

    public RectifierDevice.State state() {
        return state;
    }

    public double dcVolts() {
        return dcVolts;
    }

    public double dcAmps() {
        return dcAmps;
    }

    public double dcWatts() {
        return dcWatts;
    }

    public double rippleVolts() {
        return rippleVolts;
    }

    public double lineVolts(int phase) {
        return lineVolts[phase];
    }

    public double phaseVolts(int phase) {
        return phaseVolts[phase];
    }

    public double phaseAmps(int phase) {
        return phaseAmps[phase];
    }

    public int tap() {
        return tap;
    }

    /** Watts the AC input supplies (the DC output plus losses). */
    public double acWatts() {
        return acWatts;
    }

    /** The DC the bridge would give unregulated, from what is on its AC pins now. */
    public double dcNatural() {
        return dcNatural;
    }

    /** Input frequency, 0 when the pins don't carry a steady three-phase rotation. */
    public double inputHz() {
        return hz;
    }

    /** The input's phase order is L1, L3, L2. A bridge doesn't care; shown for the record. */
    public boolean isInputAcb() {
        return reversed;
    }

    /** Volts between phases, the mean of the three pairs. */
    public double lineAvg() {
        return (lineVolts[0] + lineVolts[1] + lineVolts[2]) / 3;
    }

    /** Something on the AC pins but not a steady three-phase rotation (DC, one phase, a stalled machine). */
    public boolean isInputUnsteady() {
        return lineAvg() >= RectifierDevice.MIN_LINE && !steadyAc;
    }

    public boolean isRunning() {
        return state == RectifierDevice.State.RUNNING || state == RectifierDevice.State.LIMIT;
    }

    public boolean isPowered() {
        BlockState s = be.getBlockState();
        return s.hasProperty(BlockStateProperties.POWERED) && s.getValue(BlockStateProperties.POWERED);
    }

    /** Phase offset of L{@code phase + 1} from L1, degrees, for the phasor diagram, in the order measured. */
    public double phaseOffset(int phase) {
        return switch (phase) {
            case 1 -> reversed ? -240 : -120;
            case 2 -> reversed ? -120 : -240;
            default -> 0;
        };
    }

    // --- tick --------------------------------------------------------------------------

    /** Called from the host's {@code tick()}. */
    public void tick() {
        if (be.getLevel() instanceof ServerLevel server) {
            serverTick(server);
        } else if (be.getLevel() != null && be.getLevel().isClientSide) {
            CatnipServices.PLATFORM.executeOnClientOnly(() -> () -> RectifierClient.tick(this));
        }
    }

    private void serverTick(ServerLevel server) {
        RectifierCore found = host.core(server);
        if (found != core) {
            core = found;
            lastTapSteps = lastTrips = Integer.MIN_VALUE;
        }
        if (core == null) {
            return;
        }
        if (lastTrips == Integer.MIN_VALUE) {
            lastTrips = core.trips;
            lastTapSteps = core.tapSteps;
        }
        double line = Math.max(core.lineVolts[0], Math.max(core.lineVolts[1], core.lineVolts[2]));
        boolean shorted = ConverterAbuse.damage() && core.trips != lastTrips;
        if (abuse.tick(server, be.getBlockPos(), core.dcAmps / ratedAmps(), shorted,
                line > 1.05 * Rectifying.MAX_LINE, false)) {
            enabled = false;
            be.setChanged();
            if (!be.isRemoved()) {
                pushSettings();
                be.sendData();
            }
            return;
        }
        if (core.trips != lastTrips) {
            lastTrips = core.trips;
            tripped = true;
            enabled = false;
            play(CEESoundEvents.MCB_TRIP.get(), 1.0f, 1.0f);
            ComputerLinkBehaviour.event(be, "rectifier_trip");
            be.setChanged();
            dirty = true;
        }
        if (core.tapSteps != lastTapSteps) {
            lastTapSteps = core.tapSteps;
            play(CEESoundEvents.VOLTAGE_REGULATOR.get(), 0.5f, 1.0f);
        }
        pushSettings();

        RectifierDevice.State was = state;
        dcVolts = core.dcVolts;
        dcAmps = core.dcAmps;
        dcWatts = core.dcWatts;
        acWatts = core.acWatts;
        dcNatural = core.dcNatural;
        rippleVolts = core.rippleVolts;
        hz = core.hz;
        reversed = core.reversed;
        steadyAc = core.steadyAc;
        foldedBack = core.foldedBack();
        fault = core.fault();
        tap = core.tap();
        state = core.state;
        for (int i = 0; i < 3; i++) {
            phaseVolts[i] = core.phaseVolts[i];
            lineVolts[i] = core.lineVolts[i];
            phaseAmps[i] = core.phaseAmps[i];
        }
        if (state != was) {
            ComputerLinkBehaviour.event(be, "rectifier_state", state.key());
            dirty = true;
        }

        boolean powered = isRunning();
        BlockState blockState = be.getBlockState();
        if (blockState.hasProperty(BlockStateProperties.POWERED) && blockState.getValue(BlockStateProperties.POWERED) != powered) {
            server.setBlock(be.getBlockPos(), blockState.setValue(BlockStateProperties.POWERED, powered), Block.UPDATE_CLIENTS);
        }
        long phase = server.getGameTime() + be.getBlockPos().asLong();
        if (powered && phase % REFRESH_TICKS == 0) {
            dirty = true;
        }
        if (dirty && phase % SYNC_EVERY_TICKS == 0) {
            dirty = false;
            be.sendData();
        }
    }

    private final ConverterAbuse abuse = new ConverterAbuse();

    public ConverterAbuse abuse() {
        return abuse;
    }

    private void pushSettings() {
        if (core == null) {
            return;
        }
        core.enabled = enabled && !abuse.isBurnt();
        core.setpoint = setpoint;
        core.tripped = tripped;
    }

    private void play(SoundEvent sound, float volume, float pitch) {
        if (be.getLevel() != null && !be.getLevel().isClientSide) {
            be.getLevel().playSound(null, be.getBlockPos(), sound, SoundSource.BLOCKS, volume, pitch);
        }
    }

    // --- client animation (called from RectifierClient) ----------------------------------

    public void animate(float knobTarget) {
        prevOutputKnob = Float.isNaN(outputKnob) ? knobTarget : outputKnob;
        outputKnob = prevOutputKnob + (knobTarget - prevOutputKnob) * 0.35f;
        prevButton = button;
        button += ((enabled ? 1f : 0f) - button) * 0.5f;
    }

    /** Degrees clockwise from straight up for {@code volts} (0 = unregulated, at the knob's low end). */
    public static float knobDegrees(double volts) {
        double fraction = volts / (double) MAX_SETPOINT;
        return (float) (-KNOB_SWEEP / 2 + KNOB_SWEEP * Math.max(0, Math.min(1, fraction)));
    }

    public float outputKnobDegrees(float partialTicks) {
        return Float.isNaN(outputKnob) ? knobDegrees(setpoint) : prevOutputKnob + (outputKnob - prevOutputKnob) * partialTicks;
    }

    public float buttonTravel(float partialTicks) {
        return prevButton + (button - prevButton) * partialTicks;
    }

    // --- goggles + NBT -------------------------------------------------------------------

    /**
     * Goggles, in the inverter's shape: a narrow short readout (name, state, AC in, DC out, load,
     * a headline when something is off), the explanations and per-phase detail while sneaking.
     */
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        CreateLang.builder().add(be.getBlockState().getBlock().getName()).style(ChatFormatting.WHITE).forGoggles(tooltip);
        CeeCanon.addGoggleWarning(tooltip);
        if (abuse.isBurnt()) {
            Lang.translate("converter.burnt").style(ChatFormatting.RED).forGoggles(tooltip, 1);
            return true;
        }
        ChatFormatting stateColor = switch (state) {
            case RUNNING -> ChatFormatting.GREEN;
            case LIMIT, OFF, STARTING -> ChatFormatting.GOLD;
            default -> ChatFormatting.RED;
        };
        Lang.translate("rectifier.state_short." + state.key(), ratedAmpsText()).style(stateColor).forGoggles(tooltip, 1);
        if (state == RectifierDevice.State.TRIPPED && fault != Rectifying.Fault.NONE) {
            Lang.translate("rectifier.fault." + fault.key()).style(ChatFormatting.RED).forGoggles(tooltip, 1);
        }
        if (lineAvg() >= RectifierDevice.MIN_LINE) {
            Lang.translate(hz > 0 ? "rectifier.goggles.in_short" : "rectifier.goggles.in_short_dc", fmt(lineAvg()),
                    String.format("%.1f", hz)).style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
        }
        if (isRunning()) {
            Lang.translate("rectifier.goggles.dc_short", fmt(dcVolts), String.format("%.1f", dcAmps))
                    .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
            Lang.translate("rectifier.goggles.load", String.format("%.1f", dcAmps), ratedAmpsText(), fmt(dcWatts))
                    .style(dcAmps > ratedAmps() * 0.9 ? ChatFormatting.GOLD : ChatFormatting.GRAY).forGoggles(tooltip, 1);
            if (foldedBack) {
                Lang.translate("rectifier.goggles.foldback").style(ChatFormatting.GOLD).forGoggles(tooltip, 1);
            }
        }
        boolean unsteady = isInputUnsteady() && state != RectifierDevice.State.NO_SYNC;
        if (unsteady) {
            Lang.translate("rectifier.goggles.unsteady_short").style(ChatFormatting.GOLD).forGoggles(tooltip, 1);
        }
        if (!isPlayerSneaking) {
            Lang.translate("tooltip.hold_sneak").style(ChatFormatting.DARK_GRAY).forGoggles(tooltip, 1);
            return true;
        }

        // --- sneaking: the explanation, then the detail ---
        GoggleText.wrapped(tooltip, Lang.component("rectifier.state." + state.key(), ratedAmpsText()), ChatFormatting.GRAY, 1);
        if (unsteady) {
            GoggleText.wrapped(tooltip, Lang.component("rectifier.goggles.unsteady"), ChatFormatting.GRAY, 1);
        }
        for (int i = 0; i < 3; i++) {
            Lang.translate("rectifier.goggles.phase", i + 1, fmt(phaseVolts[i]), String.format("%.1f", phaseAmps[i]))
                    .style(ChatFormatting.DARK_AQUA).forGoggles(tooltip, 2);
        }
        Lang.translate("inverter.goggles.line", fmt(lineVolts[0]), fmt(lineVolts[1]), fmt(lineVolts[2]))
                .style(ChatFormatting.DARK_AQUA).forGoggles(tooltip, 2);
        if (hz > 0) {
            Lang.translate("rectifier.goggles.sequence", Lang.component(reversed ? "inverter.seq.acb" : "inverter.seq.abc"))
                    .style(ChatFormatting.DARK_AQUA).forGoggles(tooltip, 2);
        }
        if (isRunning()) {
            Lang.translate("rectifier.goggles.ripple", fmt(rippleVolts)).style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
        }
        (setpoint == 0 ? Lang.translate("rectifier.goggles.follow_short", fmt(dcNatural))
                : Lang.translate("rectifier.goggles.regulated", setpoint, tap, RectifierDevice.TAPS))
                .style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
        return true;
    }

    private static String fmt(double v) {
        return String.valueOf(Math.round(v));
    }

    public void read(CompoundTag tag, boolean clientPacket) {
        abuse.read(tag);
        enabled = tag.getBoolean("Enabled");
        setpoint = clampSetpoint(tag.getInt("Setpoint"));
        tripped = tag.getBoolean("Tripped");
        if (clientPacket) {
            dcVolts = tag.getDouble("DcVolts");
            dcAmps = tag.getDouble("DcAmps");
            dcWatts = tag.getDouble("DcWatts");
            rippleVolts = tag.getDouble("Ripple");
            acWatts = tag.getDouble("AcWatts");
            dcNatural = tag.getDouble("DcNatural");
            hz = tag.getDouble("Hz");
            reversed = tag.getBoolean("Acb");
            steadyAc = tag.getBoolean("SteadyAc");
            tap = tag.getInt("Tap");
            foldedBack = tag.getBoolean("FoldedBack");
            fault = Rectifying.Fault.NONE;
            for (Rectifying.Fault f : Rectifying.Fault.values()) {
                if (f.name().equals(tag.getString("Fault"))) {
                    fault = f;
                }
            }
            for (int i = 0; i < 3; i++) {
                phaseVolts[i] = tag.getDouble("V" + i);
                lineVolts[i] = tag.getDouble("LL" + i);
                phaseAmps[i] = tag.getDouble("A" + i);
            }
            state = RectifierDevice.State.OFF;
            for (RectifierDevice.State s : RectifierDevice.State.values()) {
                if (s.name().equals(tag.getString("State"))) {
                    state = s;
                }
            }
        }
    }

    public void write(CompoundTag tag, boolean clientPacket) {
        abuse.write(tag);
        tag.putBoolean("Enabled", enabled);
        tag.putInt("Setpoint", setpoint);
        tag.putBoolean("Tripped", tripped);
        if (clientPacket) {
            tag.putDouble("DcVolts", dcVolts);
            tag.putDouble("DcAmps", dcAmps);
            tag.putDouble("DcWatts", dcWatts);
            tag.putDouble("Ripple", rippleVolts);
            tag.putDouble("AcWatts", acWatts);
            tag.putDouble("DcNatural", dcNatural);
            tag.putDouble("Hz", hz);
            tag.putBoolean("Acb", reversed);
            tag.putBoolean("SteadyAc", steadyAc);
            tag.putInt("Tap", tap);
            tag.putBoolean("FoldedBack", foldedBack);
            tag.putString("Fault", fault.name());
            for (int i = 0; i < 3; i++) {
                tag.putDouble("V" + i, phaseVolts[i]);
                tag.putDouble("LL" + i, lineVolts[i]);
                tag.putDouble("A" + i, phaseAmps[i]);
            }
            tag.putString("State", state.name());
        }
    }
}
