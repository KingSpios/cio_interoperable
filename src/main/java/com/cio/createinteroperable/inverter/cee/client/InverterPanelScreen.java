package com.cio.createinteroperable.inverter.cee.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.inverter.cee.InverterBlockEntity;
import com.cio.createinteroperable.inverter.cee.InverterSettingsPacket;

/**
 * What both inverter panels share, whatever they look like ({@link InverterScreen}, the CIO
 * Inverter's rusty box; {@link CeeInverterScreen}, the CEE Inverter's): the settings being edited
 * and sent, the lock while following a grid, and the override switch under its hinged cover.
 *
 * <p><b>Lock.</b> Following a grid, frequency and phase sequence are the grid's
 * ({@link InverterBlockEntity#isFrequencyLocked}): their controls show the grid's values, refuse
 * input and say why. The output knob stays live (it sets the voltage the inverter tops the grid
 * up to), as does the on/off switch.</p>
 *
 * <p><b>Override.</b> A guarded switch: click the cover to swing it open (it animates), then flip the
 * switch. On, the inverter ignores any grid and runs its own on its settings, so nothing is locked.
 * Closing the cover over a switch that is on pushes it back off, like a real guarded switch: the
 * override can't be left on behind a closed cover.</p>
 */
abstract class InverterPanelScreen extends Screen {
    /** Common phase voltages the output knob steps through; 0 = follow the DC input. 160 V per phase is about 277 V between phases (a delta of CEE bulbs). */
    static final int[] PRESETS = {0, 12, 24, 48, 110, 120, 160, 208, 220, 230, 240, 277, 400, 480, 600, 1000, 2400, 4000};
    /** The cover's swing per tick, as a fraction of fully open. */
    private static final float LID_SPEED = 0.2f;

    protected final BlockPos pos;
    /** The rating in kW, for the texts that name it. */
    protected final String maxKw;
    protected boolean enabled;
    protected double frequency;
    protected int setpoint;
    protected boolean reversed;
    protected boolean override;
    protected boolean frequencyDirty, setpointDirty;
    /** Which knob is being dragged: 0 none, 1 frequency, 2 output. */
    protected int dragging;
    private boolean lidOpen;
    private float lid, prevLid;
    /** Ticks to trust a switch just flipped here over the synced state, until the server has it. */
    private int pendingTicks;

    protected InverterPanelScreen(InverterBlockEntity inverter) {
        super(inverter.getBlockState().getBlock().getName());
        this.pos = inverter.getBlockPos();
        this.maxKw = inverter.maxKw();
        this.enabled = inverter.isEnabled();
        this.frequency = inverter.frequency();
        this.setpoint = inverter.setpoint();
        this.reversed = inverter.isReversed();
        this.override = inverter.isOverride();
        // An override left on: open the cover so the switch is in sight.
        this.lidOpen = override;
        this.lid = this.prevLid = override ? 1f : 0f;
    }

    @Nullable
    protected InverterBlockEntity inverter() {
        return minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(pos) instanceof InverterBlockEntity inverter ? inverter : null;
    }

    /** Frequency and sequence are the grid's right now. */
    protected boolean locked() {
        InverterBlockEntity inverter = inverter();
        return inverter != null && inverter.isFrequencyLocked();
    }

    /** The frequency the frequency control shows: the grid's while locked, else the setting. */
    protected double shownFrequency() {
        InverterBlockEntity inverter = inverter();
        return locked() && inverter != null ? inverter.runningHz() : frequency;
    }

    /** The sequence the sequence control shows: the grid's while locked, else the setting. */
    protected boolean shownReversed() {
        InverterBlockEntity inverter = inverter();
        return locked() && inverter != null ? inverter.isGridAcb() : reversed;
    }

    // --- the override cover ----------------------------------------------------------

    /** How far the cover is open, 0 shut to 1 fully up, eased. */
    protected float lidOpenness(float partialTick) {
        float t = prevLid + (lid - prevLid) * partialTick;
        return t * t * (3 - 2 * t);
    }

    protected boolean isLidOpen() {
        return lidOpen;
    }

    /** A click on the cover: swing it. Shutting it over a switch that is on turns the override off. */
    protected void toggleLid() {
        lidOpen = !lidOpen;
        sound(lidOpen ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE, lidOpen ? 1.3f : 1.4f, 0.35f);
        if (!lidOpen && override) {
            setOverride(false);
        }
    }

    /** A click on the switch itself, only reachable with the cover open. */
    protected void toggleOverride() {
        if (lidOpen && lid > 0.9f) {
            setOverride(!override);
        }
    }

    private void setOverride(boolean on) {
        override = on;
        pendingTicks = 10;
        send(InverterSettingsPacket.OVERRIDE, on ? 1 : 0);
        sound(SoundEvents.LEVER_CLICK, on ? 0.9f : 0.75f, 0.5f);
    }

    // --- settings ----------------------------------------------------------------------

    protected static int presetIndex(int volts) {
        int best = 0;
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] <= volts) {
                best = i;
            }
        }
        return best;
    }

    /** One scroll notch on the output knob: presets, or shift / ctrl for 10 / 1 V. */
    protected void scrollSetpoint(int step) {
        if (hasShiftDown() || hasControlDown()) {
            setSetpoint(setpoint + step * (hasShiftDown() ? 10 : 1));
        } else {
            int index = presetIndex(setpoint);
            // Off a preset, the first notch down lands on the preset below.
            int next = step < 0 && PRESETS[index] != setpoint ? index : index + step;
            setSetpoint(PRESETS[Math.max(0, Math.min(PRESETS.length - 1, next))]);
        }
    }

    /** One scroll notch on the frequency knob (shift 10 Hz, ctrl 0.1 Hz); refused while locked. */
    protected void scrollFrequency(int step) {
        if (refuseLocked()) {
            return;
        }
        setFrequency(frequency + step * (hasShiftDown() ? 10 : hasControlDown() ? 0.1 : 1));
    }

    protected void setFrequency(double hz) {
        double clamped = InverterBlockEntity.clampHz(hz);
        if (clamped != frequency) {
            frequency = clamped;
            frequencyDirty = true;
        }
    }

    protected void setSetpoint(int volts) {
        int clamped = InverterBlockEntity.clampSetpoint(volts);
        if (clamped != setpoint) {
            setpoint = clamped;
            setpointDirty = true;
        }
    }

    protected void toggleSequence() {
        if (refuseLocked()) {
            return;
        }
        reversed = !reversed;
        send(InverterSettingsPacket.SEQUENCE, reversed ? 1 : 0);
        click(reversed ? 0.9f : 1.1f);
    }

    protected void toggleEnabled() {
        enabled = !enabled;
        pendingTicks = 10;
        send(InverterSettingsPacket.ENABLED, enabled ? 1 : 0);
        click(enabled ? 1.2f : 0.9f);
    }

    /** True (with a dull click) when the grid holds the control: frequency and sequence while following. */
    protected boolean refuseLocked() {
        if (locked()) {
            sound(SoundEvents.UI_BUTTON_CLICK.value(), 0.5f, 0.25f);
            return true;
        }
        return false;
    }

    protected void send(int setting, double value) {
        PacketDistributor.sendToServer(new InverterSettingsPacket(pos, setting, value));
    }

    protected void click(float pitch) {
        sound(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4f);
    }

    private void sound(SoundEvent event, float pitch, float volume) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume));
        }
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = 0;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void tick() {
        super.tick();
        flush();
        prevLid = lid;
        lid = Math.max(0f, Math.min(1f, lid + (lidOpen ? LID_SPEED : -LID_SPEED)));
        InverterBlockEntity inverter = inverter();
        if (inverter == null) {
            onClose();
            return;
        }
        if (pendingTicks > 0) {
            pendingTicks--;
        } else if (dragging == 0 && !frequencyDirty) {
            // A trip switches it off server side; the rocker follows. So does a computer's override,
            // which opens the cover so the switch that is on can be seen.
            enabled = inverter.isEnabled();
            if (inverter.isOverride() != override) {
                override = inverter.isOverride();
                if (override) {
                    lidOpen = true;
                }
            }
        }
    }

    private void flush() {
        if (frequencyDirty) {
            frequencyDirty = false;
            send(InverterSettingsPacket.FREQUENCY, frequency);
        }
        if (setpointDirty) {
            setpointDirty = false;
            send(InverterSettingsPacket.SETPOINT, setpoint);
        }
    }

    @Override
    public void removed() {
        flush();
    }

    /** No world blur: the box stays in view (user rule for CIO screens). */
    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
