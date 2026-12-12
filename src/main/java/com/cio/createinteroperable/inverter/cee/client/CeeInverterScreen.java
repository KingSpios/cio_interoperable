package com.cio.createinteroperable.inverter.cee.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.client.VisorText;
import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.inverter.cee.InverterBlockEntity;
import com.cio.createinteroperable.inverter.cee.InverterDevice;

/**
 * The CEE Inverter's panel: a hybrid of three looks, all drawn from art already in the game.
 *
 * <ul>
 *   <li><b>Frame</b>: Create's train schedule ({@code create:textures/gui/schedule.png}, as the
 *   Traffic Signal's screen uses it), with Electro Energetics' slate-blue Energy Meter header
 *   painted over the top bar. The header is the mode at a glance: slate running its own grid,
 *   green following one, amber listening, red with the override on or a grid it can't join.</li>
 *   <li><b>Readouts</b>: Energy Meter odometer drums, rolled from CEE's own digit strip
 *   ({@code electroenergetics:textures/gui/energy_meter.png}): frequency, volts per phase and
 *   load, over the meter's glowing line, lit as far as the load.</li>
 *   <li><b>Instruments</b>: the Radio Telephone Exchange's LCD in its speckled steel bezel
 *   (state, DC input, each phase, output), and a round phasor dial in the Synchroscope's spirit.</li>
 *   <li><b>Controls</b>: a schedule card holding the frequency and output knobs, the sequence
 *   toggle, CEE's own connect / disconnect icons as the on/off switch, the lamps and the
 *   override's hinged cover ({@link OverrideCover}).</li>
 *   <li><b>Footer</b>: the schedule's own bar: a status lamp in its slot, the reason line
 *   (whatever the goggles would say) and the Done tick.</li>
 * </ul>
 *
 * <p>Following a grid: green header and backlight, the frequency drums tinted green under a
 * padlock, the frequency knob and sequence toggle locked, the output knob relabelled TARGET, the
 * dial's ring solid with LOCK, the RUN lamp blue reading GRID.</p>
 */
public class CeeInverterScreen extends InverterPanelScreen {
    private static final ResourceLocation SCHEDULE = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/schedule.png");
    private static final ResourceLocation METER = ResourceLocation.fromNamespaceAndPath("electroenergetics", "textures/gui/energy_meter.png");
    private static final int BG_W = 256, BG_H = 226;
    /**
     * The panel is the schedule art made taller: rows down to {@link #SPLIT_Y} as drawn, then a
     * repeated {@link #EXTRA}-px band of its checkered body, then the rest (even sizes keep the
     * checker in step). The room goes to the voltmeter strip under the drums.
     */
    private static final int EXTRA = 24, SPLIT_Y = 120, FRAME_H = BG_H + EXTRA;

    // Layout, GUI px from the frame's top left.
    private static final int HEAD_X0 = 15, HEAD_X1 = 236, HEAD_Y0 = 1, HEAD_Y1 = 14;
    private static final int DRUMS_X0 = 18, DRUMS_Y0 = 18, DRUMS_X1 = 233, DRUMS_Y1 = 83;
    private static final int DRUM_Y = 31, DRUM_W = 13, DRUM_H = 20, DRUM_PITCH = 15;
    private static final int FREQ_DRUMS_X = 26, VOLT_DRUMS_X = 104, LOAD_DRUMS_X = 178;
    /** The voltmeter strip: the measure lever and its two labels, the probe under the volts drums, the steadiness lamp. */
    private static final int STRIP_X0 = 22, STRIP_Y0 = 56, STRIP_X1 = 229, STRIP_Y1 = 76;
    private static final int LEVER_X = 26, ROW1_Y = 58, ROW2_Y = 67, LABELS_X = 35, LABELS_X1 = 100;
    private static final int PROBE_X = 104, PROBE_Y = 58, PROBE_W = 16, PROBE_H = 15;
    private static final int STEADY_X = 173, STEADY_Y = 59;
    private static final int GLOW_Y = 79;
    private static final int LCD_X0 = 18, LCD_Y0 = 86, LCD_X1 = 139, LCD_Y1 = 160;
    private static final int DIAL_X0 = 143, DIAL_Y0 = 86, DIAL_X1 = 233, DIAL_Y1 = 160;
    private static final int CARD_X0 = 18, CARD_Y0 = 164, CARD_X1 = 233, CARD_Y1 = 210;
    private static final int FREQ_KNOB_X = 38, VOLT_KNOB_X = 110, KNOB_Y = 183, KNOB_R = 11;
    private static final int SEQ_X = 56, SEQ_Y = 176, SEQ_W = 38, SEQ_H = 14;
    private static final int POWER_X = 136, POWER_Y = 175;
    private static final int LAMPS_X = 157, LAMPS_Y = 170, LAMP_STEP = 12;
    private static final int COVER_X = 197, COVER_Y = 177, COVER_W = 32, COVER_H = 26;
    private static final int SLOT_X = 22, SLOT_Y = 221, STATUS_X0 = 44, STATUS_X1 = 204, DONE_X = 209, DONE_Y = 220;
    private static final float SWEEP = InverterBlockEntity.KNOB_SWEEP;

    // CEE's Energy Meter: the digit strip and the connect / disconnect icons on its sheet.
    private static final int STRIP_U = 243;
    private static final int ICON_OFF_U = 211, ICON_ON_U = 227, ICON_V = 121, ICON_W = 15, ICON_H = 16;

    private static final int TEXT = CreateStyle.TEXT_DARK;
    private static final int METER_DARK = 0xFF19181A, METER_MID = 0xFF2B2A30;
    static final int LCD_LIT = 0xFF8BA2B8, LCD_LIT_LOW = 0xFF7F97AE, LCD_GRID = 0xFF8DBA9C, LCD_GRID_LOW = 0xFF7FAE90;
    private static final int INK = VisorText.LCD_INK, INK_DIM = VisorText.LCD_INK_DIM, SHADOW = VisorText.LCD_SHADOW;
    static final int[] PHASE = {0xFFF0F0E6, 0xFFE8574A, 0xFF5CD27A};
    static final int[] PHASE_INK = {VisorText.LCD_INK, 0xFF7A1C1C, 0xFF1D5B2A};
    static final int DIAL_FACE = 0xFF1E2024, DIAL_RIM = 0xFF8E9298, DIAL_TICK = 0xFF6A6E74;
    private static final int LOCK_GREEN = 0xFF5CD27A, GRID_BLUE = 0xFF5CC8FF;
    private static final int KNOB_LIGHT = 0xFFE4E2DE, KNOB_MID = 0xFFC2BFBA, KNOB_DARK = 0xFF5A5854, POINTER = 0xFF2E2E30;

    /** Drum readings eased towards the synced ones, so the odometers roll. */
    private double freqShown = Double.NaN, voltShown, loadShown;
    /** The volts drums count as swinging until then (ms), after the last swing seen. */
    private long swingHeldUntil;
    private static final long SWING_HOLD_MS = 1500;
    /**
     * The volts drums' view, remembered while the game runs: between phases (the default: what a
     * device wired from one phase to another gets) or per phase; and the probe, 0 = the three
     * averaged, 1-3 = one pair (L1-L2, L2-L3, L3-L1) or one phase.
     */
    private static boolean perPhaseView;
    private static int probe;

    /** What the volts drums show and how it moves: now, and its low and high over the last second. */
    private record Volts(double now, double min, double max) {
        boolean swinging() {
            double spread = max - min;
            return spread > 2 && spread > 0.02 * max;
        }
    }

    private enum Steadiness { OFF, STEADY, SWING, UNEVEN }

    CeeInverterScreen(InverterBlockEntity inverter) {
        super(inverter);
    }

    private int left() {
        return (width - BG_W) / 2;
    }

    private int top() {
        return (height - FRAME_H) / 2;
    }

    // --- drawing --------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        CreateStyle.frame(g, left(), top(), EXTRA);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        InverterBlockEntity inverter = inverter();
        if (inverter == null) {
            return;
        }
        int l = left(), t = top();
        boolean locked = locked();
        drawHeader(g, inverter, l, t);
        drawDrums(g, inverter, l, t, locked, partialTick);
        drawLcd(g, inverter, l, t, locked);
        drawDial(g, inverter, l, t, locked);
        drawControls(g, inverter, l, t, locked, mouseX, mouseY, partialTick);
        drawFooter(g, inverter, l, t, mouseX, mouseY);

        Component tip = tooltip(mouseX, mouseY, inverter, lidOpenness(partialTick));
        if (tip != null && dragging == 0) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            g.renderTooltip(font, font.split(tip, 200), mouseX, mouseY);
            g.pose().popPose();
        }
    }

    /** The header in the mode's colour: the title left, the mode right. */
    private void drawHeader(GuiGraphics g, InverterBlockEntity inverter, int l, int t) {
        InverterDevice.State state = inverter.state();
        CreateStyle.Header colour = override ? CreateStyle.Header.RED : switch (state) {
            case GRID -> CreateStyle.Header.GREEN;
            case SYNCING -> CreateStyle.Header.AMBER;
            case GRID_FAULT, TRIPPED, REVERSED, OVERVOLTAGE -> CreateStyle.Header.RED;
            case OFF, NO_DC -> CreateStyle.Header.GRAY;
            default -> CreateStyle.Header.SLATE;
        };
        String mode = Lang.component(override ? "inverter.cee_screen.mode.override"
                : "inverter.cee_screen.mode." + state.key()).getString();
        boolean blink = (System.currentTimeMillis() / 500) % 2 == 0;
        if ((state == InverterDevice.State.GRID || override) && blink) {
            mode = "◆ " + mode;
        }
        if (state == InverterDevice.State.SYNCING && !blink) {
            mode = "";
        }
        CreateStyle.header(g, font, l, t, colour, title, mode);
    }

    /** The odometer card: frequency, volts (between phases by default) and load drums, the voltmeter strip, over the glowing load line. */
    private void drawDrums(GuiGraphics g, InverterBlockEntity inverter, int l, int t, boolean locked, float partialTick) {
        sunken(g, l + DRUMS_X0, t + DRUMS_Y0, l + DRUMS_X1, t + DRUMS_Y1);
        // Targets on whole display steps (0.1 Hz, 1 V, 0.1 kW): the drums settle, and roll only while a reading changes.
        double hz = Math.round((inverter.isRunning() ? inverter.runningHz() : shownFrequency()) * 10) / 10.0;
        Volts measured = volts(inverter);
        // Held for a moment after the last swing seen, so a reading right at the threshold doesn't
        // flip the drums between two targets on every sync.
        long nowMs = System.currentTimeMillis();
        if (inverter.isRunning() && measured.swinging()) {
            swingHeldUntil = nowMs + SWING_HOLD_MS;
        }
        boolean swinging = inverter.isRunning() && nowMs < swingHeldUntil;
        // Swinging, the drums hold the middle of the swing (the amber tint, the SWING lamp and the
        // low-high range on the strip show the movement). They used to sweep the range on the wall
        // clock, so every opening landed mid-sweep and the drums rolled as if the volts had moved.
        double volts = swinging
                ? Math.round((measured.min() + measured.max()) / 2)
                : Math.round(measured.now());
        double kw = Math.round(inverter.acWatts() / 100.0) / 10.0;
        if (Double.isNaN(freqShown)) {
            freqShown = hz;
            voltShown = volts;
            loadShown = kw;
        }
        float ease = 0.12f;
        freqShown = settle(freqShown, hz, ease, 0.1);
        voltShown = settle(voltShown, volts, ease, 1);
        loadShown = settle(loadShown, kw, ease, 0.1);

        drumCaption(g, l + FREQ_DRUMS_X, 4, locked ? "inverter.cee_screen.drum.grid_hz" : "inverter.cee_screen.drum.hz", t);
        drumCaption(g, l + VOLT_DRUMS_X, 4, perPhaseView ? "inverter.cee_screen.drum.per_phase" : "inverter.cee_screen.drum.between", t);
        drumCaption(g, l + LOAD_DRUMS_X, 3, "inverter.cee_screen.drum.kw", t);
        drumGroup(g, l + FREQ_DRUMS_X, t + DRUM_Y, freqShown * 10, 4, 1);
        drumGroup(g, l + VOLT_DRUMS_X, t + DRUM_Y, voltShown, 4, 0);
        drumGroup(g, l + LOAD_DRUMS_X, t + DRUM_Y, loadShown * 10, 3, 1);
        if (swinging) {
            g.fill(l + VOLT_DRUMS_X - 2, t + DRUM_Y - 2, l + VOLT_DRUMS_X + 4 * DRUM_PITCH, t + DRUM_Y + DRUM_H + 2, 0x45FFB238);
        }
        drawStrip(g, inverter, l, t, measured);
        if (locked) {
            int x0 = l + FREQ_DRUMS_X - 2, x1 = l + FREQ_DRUMS_X + 4 * DRUM_PITCH + 1;
            g.fill(x0, t + DRUM_Y - 2, x1, t + DRUM_Y + DRUM_H + 2, 0x5532C46A);
            InverterScreen.padlock(g, x1 + 8, t + DRUM_Y + DRUM_H / 2);
        }

        // The meter's glow line, lit as far as the load: white, amber near the rating, red over it.
        int gx0 = l + DRUMS_X0 + 5, gx1 = l + DRUMS_X1 - 5;
        g.fill(gx0, t + GLOW_Y, gx1, t + GLOW_Y + 2, 0xFF3A3940);
        double fraction = inverter.isRunning() ? Math.min(1.0, inverter.acWatts() / inverter.maxPower()) : 0;
        int lit = gx0 + (int) Math.round((gx1 - gx0) * fraction);
        int glow = fraction > 0.95 ? 0xFFFF4A3A : fraction > 0.7 ? 0xFFFFC85A : 0xFFFFFFFF;
        g.fill(gx0, t + GLOW_Y, lit, t + GLOW_Y + 2, glow);
        g.fill(gx0, t + GLOW_Y - 1, lit, t + GLOW_Y, (glow & 0x00FFFFFF) | 0x40000000);
        g.fill(gx0, t + GLOW_Y + 2, lit, t + GLOW_Y + 3, (glow & 0x00FFFFFF) | 0x40000000);
    }

    /** The volts the drums measure in the current view and probe. */
    private static Volts volts(InverterBlockEntity inv) {
        if (!inv.isRunning()) {
            return new Volts(0, 0, 0);
        }
        if (probe > 0) {
            int i = probe - 1;
            return perPhaseView ? new Volts(inv.phaseVolts(i), inv.phaseMin(i), inv.phaseMax(i))
                    : new Volts(inv.lineVolts(i), inv.lineMin(i), inv.lineMax(i));
        }
        double now = 0, min = 0, max = 0;
        for (int i = 0; i < 3; i++) {
            now += perPhaseView ? inv.phaseVolts(i) : inv.lineVolts(i);
            min += perPhaseView ? inv.phaseMin(i) : inv.lineMin(i);
            max += perPhaseView ? inv.phaseMax(i) : inv.lineMax(i);
        }
        return new Volts(now / 3, min / 3, max / 3);
    }

    /** Steady, swinging tick to tick, or steady but uneven between the three (one phase loaded more). */
    private static Steadiness steadiness(InverterBlockEntity inv, Volts measured) {
        if (!inv.isRunning()) {
            return Steadiness.OFF;
        }
        if (measured.swinging() || (probe == 0 && !perPhaseView && inv.isLineSwinging())) {
            return Steadiness.SWING;
        }
        double lo = Double.MAX_VALUE, hi = 0, sum = 0;
        for (int i = 0; i < 3; i++) {
            double v = perPhaseView ? inv.phaseVolts(i) : inv.lineVolts(i);
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
            sum += v;
        }
        return hi - lo > Math.max(2, 0.05 * sum / 3) ? Steadiness.UNEVEN : Steadiness.STEADY;
    }

    /**
     * The voltmeter strip under the drums: a two-way lever choosing what the volts drums measure
     * (BETWEEN PHASES above, the default; PER PHASE below), the probe right under those drums
     * (AVG or one pair / phase) and a lamp saying whether the reading holds still.
     */
    private void drawStrip(GuiGraphics g, InverterBlockEntity inverter, int l, int t, Volts measured) {
        int x0 = l + STRIP_X0, y0 = t + STRIP_Y0, x1 = l + STRIP_X1, y1 = t + STRIP_Y1;
        g.fill(x0, y0, x1, y1, METER_DARK);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, 0xFF35343A);

        // The lever: a slot, the bat thrown up (between) or down (per phase).
        int lx = l + LEVER_X, ly0 = t + ROW1_Y, ly1 = t + ROW2_Y + 7;
        g.fill(lx + 1, ly0, lx + 4, ly1, METER_DARK);
        int knobY = perPhaseView ? ly1 - 6 : ly0;
        g.fill(lx - 1, knobY, lx + 6, knobY + 6, 0xFF1E1E20);
        g.fill(lx, knobY, lx + 5, knobY + 5, KNOB_MID);
        g.fill(lx, knobY, lx + 5, knobY + 1, KNOB_LIGHT);
        stripLabel(g, (perPhaseView ? "  " : "\u25B8 ") + Lang.component("inverter.cee_screen.measure.between").getString(),
                l + LABELS_X, t + ROW1_Y, !perPhaseView);
        stripLabel(g, (perPhaseView ? "\u25B8 " : "  ") + Lang.component("inverter.cee_screen.measure.per_phase").getString(),
                l + LABELS_X, t + ROW2_Y, perPhaseView);

        // The probe, right under the volts drums.
        for (int i = 0; i < 4; i++) {
            int px = l + PROBE_X + i * PROBE_W, py = t + PROBE_Y;
            boolean on = probe == i;
            g.fill(px, py, px + PROBE_W - 1, py + PROBE_H, METER_DARK);
            g.fill(px + 1, py + 1, px + PROBE_W - 2, py + PROBE_H - 1, on ? 0xFFDCDAD6 : 0xFF46454C);
            if (on) {
                g.fill(px + 1, py + PROBE_H - 2, px + PROBE_W - 2, py + PROBE_H - 1, 0xFF9A9894);
            }
            String label = i == 0 ? Lang.component("inverter.cee_screen.probe.avg").getString()
                    : perPhaseView ? "L" + i : i + "-" + (i % 3 + 1);
            fitCentered(g, label, px + (PROBE_W - 1) / 2.0, py + 4, PROBE_W - 4, on ? TEXT : 0xFFB8B8C0, false);
        }

        // Steadiness lamp and word; swinging, the range under it.
        Steadiness steady = steadiness(inverter, measured);
        boolean blink = (System.currentTimeMillis() / 400) % 2 == 0;
        int lamp = switch (steady) {
            case OFF -> 0xFF3A3A3E;
            case STEADY -> 0xFF7DFF8A;
            case SWING -> blink ? 0xFFFFB238 : 0xFF6A4A18;
            case UNEVEN -> 0xFFFFB238;
        };
        int sx = l + STEADY_X, sy = t + STEADY_Y;
        g.fill(sx - 1, sy - 1, sx + 6, sy + 6, 0xFF1E1E20);
        g.fill(sx, sy, sx + 5, sy + 5, lamp);
        stripLabel(g, Lang.component("inverter.cee_screen.steady." + steady.name().toLowerCase(java.util.Locale.ROOT)).getString(),
                sx + 8, sy - 1, steady != Steadiness.OFF);
        if (steady == Steadiness.SWING) {
            Volts all = probe == 0 && !perPhaseView && !measured.swinging() ? lineRange(inverter) : measured;
            stripLabel(g, Math.round(all.min()) + "-" + Math.round(all.max()) + " V", sx + 8, sy + 8, true);
        }
    }

    /** Lowest and highest of all three pairs between phases. */
    private static Volts lineRange(InverterBlockEntity inv) {
        double lo = Math.min(inv.lineMin(0), Math.min(inv.lineMin(1), inv.lineMin(2)));
        double hi = Math.max(inv.lineMax(0), Math.max(inv.lineMax(1), inv.lineMax(2)));
        return new Volts((lo + hi) / 2, lo, hi);
    }

    /** Strip text: three-quarter size (smaller if it must, to fit its column), bright when it is the active choice. */
    private void stripLabel(GuiGraphics g, String text, int x, int y, boolean bright) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        float scale = Math.min(0.75f, (LABELS_X1 - LABELS_X) / (float) Math.max(1, font.width(text)));
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, 0, 0, bright ? 0xFFF0F0E6 : 0xFF7A7A82, false);
        g.pose().popPose();
    }

    /** Eases {@code shown} towards {@code target}, landing exactly on it once within a hundredth of a step. */
    private static double settle(double shown, double target, float ease, double step) {
        double next = shown + (target - shown) * ease;
        return Math.abs(target - next) < step * 0.01 ? target : next;
    }

    private void drumCaption(GuiGraphics g, int x, int drums, String key, int t) {
        String text = Lang.component(key).getString();
        int w = drums * DRUM_PITCH;
        fitCentered(g, text, x + w / 2.0, t + DRUMS_Y0 + 3, w + 8, 0xFFB8B8C0, false);
    }

    /**
     * {@code drums} odometer drums showing {@code value} (in units of the last drum), with a decimal
     * point before the last {@code decimals}. Each drum rolls as an odometer's: the lowest turns
     * with the value, a higher one only while every drum below it is passing 9 to 0.
     */
    private void drumGroup(GuiGraphics g, int x, int y, double value, int drums, int decimals) {
        double v = Math.max(0, Math.min(Math.pow(10, drums) - 0.001, value));
        g.fill(x - 2, y - 2, x + drums * DRUM_PITCH + (decimals > 0 ? 3 : 0), y + DRUM_H + 2, METER_DARK);
        for (int i = 0; i < drums; i++) {
            int power = drums - 1 - i;
            double unit = Math.pow(10, power);
            double digit = Math.floor(v / unit) % 10;
            // Lowest drum: its own fraction. Higher: only the part of the remainder past all nines (9.x, 99.x...).
            double roll = power == 0 ? v - Math.floor(v) : Math.max(0, (v % unit) - (unit - 1));
            double shown = (digit + roll) % 10;
            int dx = x + i * DRUM_PITCH + (decimals > 0 && i >= drums - decimals ? 3 : 0);
            int vTop = (int) Math.round(230 - 21 * shown - DRUM_H / 2.0);
            g.blit(METER, dx, y, STRIP_U, vTop, DRUM_W, DRUM_H, 256, 256);
            // Drum shading: darker top and bottom edges, as the meter's.
            g.fill(dx, y, dx + DRUM_W, y + 2, 0x55000000);
            g.fill(dx, y + DRUM_H - 2, dx + DRUM_W, y + DRUM_H, 0x55000000);
        }
        if (decimals > 0) {
            int px = x + (drums - decimals) * DRUM_PITCH - 1;
            g.fill(px, y + DRUM_H - 4, px + 2, y + DRUM_H - 2, 0xFFF8F8EC);
        }
    }

    /** The RTI's LCD in its speckled steel bezel. */
    private void drawLcd(GuiGraphics g, InverterBlockEntity inverter, int l, int t, boolean locked) {
        int x0 = l + LCD_X0, y0 = t + LCD_Y0, x1 = l + LCD_X1, y1 = t + LCD_Y1;
        bezel(g, x0, y0, x1, y1);
        int ix0 = x0 + 5, iy0 = y0 + 5, ix1 = x1 - 5, iy1 = y1 - 5;
        if (!inverter.isPowered()) {
            g.fill(ix0, iy0, ix1, iy1, 0xFF4A535C);
            return;
        }
        g.fillGradient(ix0, iy0, ix1, iy1, locked ? LCD_GRID : LCD_LIT, locked ? LCD_GRID_LOW : LCD_LIT_LOW);
        drawLcdRows(g, inverter, ix0, iy0, ix1, locked);
    }

    /** The RTI LCD's speckled steel bezel ({@link CreateStyle#bezel}); the glass is left to the caller. */
    static void bezel(GuiGraphics g, int x0, int y0, int x1, int y1) {
        CreateStyle.bezel(g, x0, y0, x1, y1);
    }

    private void drawLcdRows(GuiGraphics g, InverterBlockEntity inverter, int ix0, int iy0, int ix1, boolean locked) {
        String output = locked ? Math.round(inverter.gridTarget()) + " V"
                : setpoint == 0 ? Lang.component("inverter.screen.follow").getString() : setpoint + " V";
        String[][] rows = {
                {"inverter.screen.row.state", Lang.component("inverter.visor." + inverter.state().key()).getString()},
                {"inverter.screen.row.dc", Math.round(inverter.dcVolts()) + " V " + String.format("%.1f", inverter.dcAmps()) + " A"},
                {"L1", phase(inverter, 0)},
                {"L2", phase(inverter, 1)},
                {"L3", phase(inverter, 2)},
                {locked ? "inverter.screen.row.target" : "inverter.screen.row.output", output},
        };
        for (int i = 0; i < rows.length; i++) {
            int y = iy0 + 3 + i * 10;
            if (i == 0 && (locked || override)) {
                String text = Lang.component(locked ? "inverter.screen.banner.grid" : "inverter.screen.banner.override").getString();
                g.fill(ix0 + 1, y - 2, ix1 - 1, y + 9, locked ? 0xFF14432A : 0xFF7A1C1C);
                fitCentered(g, text, (ix0 + ix1) / 2.0, y, ix1 - ix0 - 6, 0xFFF2F0D8, false);
                continue;
            }
            String name = rows[i][0].startsWith("inverter.") ? Lang.component(rows[i][0]).getString() : rows[i][0];
            VisorText.drawGui(g, font, name, ix0 + 3, y, i >= 2 && i <= 4 ? PHASE_INK[i - 2] : INK_DIM, SHADOW);
            String value = rows[i][1];
            float scale = Math.min(1f, (ix1 - ix0 - 30) / (float) Math.max(1, font.width(value)));
            g.pose().pushPose();
            g.pose().translate(ix1 - 3 - font.width(value) * scale, y + (1 - scale) * 4, 0);
            g.pose().scale(scale, scale, 1f);
            VisorText.drawGui(g, font, value, 0, 0, INK, SHADOW);
            g.pose().popPose();
        }
    }

    private static String phase(InverterBlockEntity inverter, int i) {
        return Math.round(inverter.phaseVolts(i)) + "|" + Math.round(inverter.lineVolts(i)) + " V " + String.format("%.1f", inverter.phaseAmps(i)) + " A";
    }

    /** The phasor dial: a round face like the Synchroscope's, the three phases as hands. */
    private void drawDial(GuiGraphics g, InverterBlockEntity inverter, int l, int t, boolean locked) {
        sunken(g, l + DIAL_X0, t + DIAL_Y0, l + DIAL_X1, t + DIAL_Y1);
        // Below the caption (top left), clear of the LOCK tag (bottom right).
        double cx = l + (DIAL_X0 + DIAL_X1) / 2.0, cy = t + (DIAL_Y0 + DIAL_Y1) / 2.0 + 4;
        double r = Math.min(DIAL_X1 - DIAL_X0, DIAL_Y1 - DIAL_Y0) / 2.0 - 10;
        disc(g, cx, cy, r + 2, locked ? LOCK_GREEN : DIAL_RIM);
        disc(g, cx, cy, r, DIAL_FACE);
        for (int a = 0; a < 360; a += 30) {
            double rad = Math.toRadians(a);
            for (double d = r - (a % 90 == 0 ? 5 : 3); d < r - 1; d += 0.5) {
                dot(g, cx + Math.sin(rad) * d, cy - Math.cos(rad) * d, DIAL_TICK);
            }
        }
        if (inverter.isRunning()) {
            double max = Math.max(1, Math.max(inverter.phaseVolts(0), Math.max(inverter.phaseVolts(1), inverter.phaseVolts(2))));
            for (int i = 0; i < 3; i++) {
                double length = (r - 6) * inverter.phaseVolts(i) / max;
                double angle = Math.toRadians(-inverter.phaseOffset(i));
                line(g, cx, cy, cx + Math.sin(angle) * length, cy - Math.cos(angle) * length, PHASE[i]);
                String label = "L" + (i + 1);
                double lx = cx + Math.sin(angle) * (r - 12), ly = cy - Math.cos(angle) * (r - 12);
                if (i == 0) {
                    ly += 8;
                }
                fitCentered(g, label, lx + 6 * Math.sin(angle + Math.PI / 2), ly - 4, 20, PHASE[i], false);
            }
        }
        disc(g, cx, cy, 2.5, 0xFFB8BCC2);
        g.drawString(font, Lang.component("inverter.cee_screen.dial").getString(), l + DIAL_X0 + 4, t + DIAL_Y0 + 3, 0xFFB8B8C0, false);
        if (locked) {
            String lock = Lang.component("inverter.screen.lock_tag").getString();
            g.drawString(font, lock, l + DIAL_X1 - 4 - font.width(lock), t + DIAL_Y1 - 11, LOCK_GREEN, false);
        }
    }

    /** The controls card: knobs, sequence toggle, on/off, lamps and the override cover. */
    private void drawControls(GuiGraphics g, InverterBlockEntity inverter, int l, int t, boolean locked,
                              int mouseX, int mouseY, float partialTick) {
        card(g, l + CARD_X0, t + CARD_Y0, CARD_X1 - CARD_X0, CARD_Y1 - CARD_Y0);
        knob(g, l + FREQ_KNOB_X, t + KNOB_Y, (float) ((shownFrequency() - InverterDevice.MIN_HZ) / (InverterDevice.MAX_HZ - InverterDevice.MIN_HZ)),
                locked ? 0xFF1F5FA8 : POINTER);
        knob(g, l + VOLT_KNOB_X, t + KNOB_Y, presetIndex(setpoint) / (float) (PRESETS.length - 1), POINTER);
        controlCaption(g, locked ? "inverter.screen.grid" : "inverter.screen.frequency", l + FREQ_KNOB_X);
        controlCaption(g, locked ? "inverter.screen.target" : "inverter.screen.output", l + VOLT_KNOB_X);

        // Sequence: a two-way toggle, the active half raised and lit.
        boolean seq = shownReversed();
        int sx0 = l + SEQ_X, sy0 = t + SEQ_Y;
        g.fill(sx0, sy0, sx0 + SEQ_W, sy0 + SEQ_H, 0xFF3A3A3E);
        int half = SEQ_W / 2;
        int ax = seq ? sx0 + half : sx0;
        g.fill(ax + 1, sy0 + 1, ax + half - 1, sy0 + SEQ_H - 1, 0xFFDCDAD6);
        g.fill(ax + 1, sy0 + SEQ_H - 2, ax + half - 1, sy0 + SEQ_H - 1, 0xFF9A9894);
        fitCentered(g, Lang.component("inverter.seq.abc").getString(), sx0 + half / 2.0, sy0 + 3, half - 3, seq ? 0xFF8A8A8E : TEXT, false);
        fitCentered(g, Lang.component("inverter.seq.acb").getString(), sx0 + half * 1.5, sy0 + 3, half - 3, seq ? TEXT : 0xFF8A8A8E, false);
        controlCaption(g, "inverter.screen.sequence", sx0 + SEQ_W / 2);
        if (locked) {
            int kx = l + FREQ_KNOB_X;
            g.fill(kx - KNOB_R - 1, t + KNOB_Y - KNOB_R - 1, kx + KNOB_R + 2, t + KNOB_Y + KNOB_R + 2, 0x88505458);
            InverterScreen.padlock(g, kx, t + KNOB_Y);
            g.fill(sx0, sy0, sx0 + SEQ_W, sy0 + SEQ_H, 0x88505458);
            InverterScreen.padlock(g, sx0 + SEQ_W / 2, sy0 + SEQ_H / 2);
        }

        // On / off: CEE's own connect (green) and disconnect (red) icons.
        g.blit(METER, l + POWER_X, t + POWER_Y, enabled ? ICON_ON_U : ICON_OFF_U, ICON_V, ICON_W, ICON_H, 256, 256);
        if (inBox(mouseX, mouseY, l + POWER_X, t + POWER_Y, ICON_W, ICON_H)) {
            g.fill(l + POWER_X, t + POWER_Y, l + POWER_X + ICON_W, t + POWER_Y + ICON_H, 0x30FFFFFF);
        }
        controlCaption(g, enabled ? "inverter.screen.on" : "inverter.screen.off", l + POWER_X + ICON_W / 2);

        // Lamps, a column with their names.
        InverterDevice.State state = inverter.state();
        boolean following = inverter.isFollowingGrid();
        boolean[] lit = {inverter.isRunning(), state == InverterDevice.State.LIMIT || state == InverterDevice.State.GRID_FAULT,
                state == InverterDevice.State.TRIPPED};
        int[] litColor = {following ? GRID_BLUE : 0xFF7DFF8A, 0xFFFFB238, 0xFFFF4A3A};
        int[] dark = {0xFF233A27, 0xFF3D2E17, 0xFF3D1A17};
        String[] keys = {following ? "inverter.screen.lamp.grid" : "inverter.screen.lamp.run", "inverter.screen.lamp.limit", "inverter.screen.lamp.trip"};
        for (int i = 0; i < 3; i++) {
            int lx = l + LAMPS_X, ly = t + LAMPS_Y + i * LAMP_STEP;
            g.fill(lx - 1, ly - 1, lx + 7, ly + 7, 0xFF1E1E20);
            g.fill(lx, ly, lx + 6, ly + 6, lit[i] ? litColor[i] : dark[i]);
            if (lit[i]) {
                g.fill(lx + 1, ly + 1, lx + 3, ly + 3, 0xFFFFFFFF);
            }
            float scale = Math.min(1f, 28f / Math.max(1, font.width(Lang.component(keys[i]).getString())));
            g.pose().pushPose();
            g.pose().translate(lx + 10, ly - 1 + (1 - scale) * 4, 0);
            g.pose().scale(scale, scale, 1f);
            g.drawString(font, Lang.component(keys[i]), 0, 0, TEXT, false);
            g.pose().popPose();
        }

        float openness = lidOpenness(partialTick);
        int cx = l + COVER_X, cy = t + COVER_Y;
        OverrideCover.draw(g, font, cx, cy, COVER_W, COVER_H, openness, override,
                OverrideCover.overCover(mouseX, mouseY, cx, cy, COVER_W, COVER_H, isLidOpen() && openness > 0.5f),
                isLidOpen() && OverrideCover.overSwitch(mouseX, mouseY, cx, cy, COVER_W, COVER_H));
    }

    private void controlCaption(GuiGraphics g, String key, int centerX) {
        fitCentered(g, Lang.component(key).getString(), centerX, top() + CARD_Y1 - 10, 34, TEXT, false);
    }

    /** The schedule's own footer through {@link CreateStyle#footer}: status lamp, the reason line, the Done tick. */
    private void drawFooter(GuiGraphics g, InverterBlockEntity inverter, int l, int t, int mouseX, int mouseY) {
        InverterDevice.State state = inverter.state();
        int color = override ? CreateStyle.LAMP_RED : switch (state) {
            case RUNNING -> CreateStyle.LAMP_GREEN;
            case GRID -> CreateStyle.LAMP_BLUE;
            case LIMIT, SYNCING -> CreateStyle.LAMP_AMBER;
            case OFF, NO_DC -> 0xFF5A5A5A;
            default -> CreateStyle.LAMP_RED;
        };
        CreateStyle.footer(g, font, l, t, EXTRA, color, statusLine(inverter), mouseX, mouseY);
    }

    /** What the footer says: the note if there is one (the goggles' reason line), else the state. */
    private Component statusLine(InverterBlockEntity inverter) {
        Component note = inverter.noteText();
        if (note != null) {
            return note;
        }
        return Lang.component("inverter.state." + inverter.state().key(), maxKw);
    }

    @Nullable
    private Component tooltip(int mx, int my, InverterBlockEntity inverter, float openness) {
        int l = left(), t = top();
        Component cover = OverrideCover.tooltip(mx, my, l + COVER_X, t + COVER_Y, COVER_W, COVER_H, openness, isLidOpen(), override);
        if (cover != null) {
            return cover;
        }
        boolean locked = locked();
        if (overKnob(mx, my, FREQ_KNOB_X) || inBox(mx, my, l + FREQ_DRUMS_X - 2, t + DRUM_Y - 2, 4 * DRUM_PITCH + 14, DRUM_H + 4)) {
            return locked ? InverterScreen.lockedTooltip(inverter)
                    : Lang.component("inverter.screen.frequency_tooltip", String.format("%.1f", frequency));
        }
        if (overKnob(mx, my, VOLT_KNOB_X)) {
            if (locked) {
                return Lang.component("inverter.screen.target_tooltip", Math.round(inverter.gridTarget()));
            }
            return setpoint == 0 ? Lang.component("inverter.screen.output_follow_tooltip")
                    : Lang.component("inverter.screen.output_tooltip", setpoint, Math.round(setpoint * Math.sqrt(3)));
        }
        if (inBox(mx, my, l + SEQ_X, t + SEQ_Y, SEQ_W, SEQ_H)) {
            return locked ? InverterScreen.lockedTooltip(inverter) : Lang.component("inverter.screen.sequence_tooltip");
        }
        if (inBox(mx, my, l + POWER_X, t + POWER_Y, ICON_W, ICON_H)) {
            return Lang.component("inverter.screen.switch_tooltip");
        }
        if (inBox(mx, my, l + STRIP_X0, t + ROW1_Y - 1, LABELS_X1 - STRIP_X0, ROW2_Y - ROW1_Y)) {
            return measureTooltip(inverter, false);
        }
        if (inBox(mx, my, l + STRIP_X0, t + ROW2_Y - 1, LABELS_X1 - STRIP_X0, STRIP_Y1 - ROW2_Y)) {
            return measureTooltip(inverter, true);
        }
        if (inBox(mx, my, l + VOLT_DRUMS_X - 2, t + DRUM_Y - 2, 4 * DRUM_PITCH + 4, DRUM_H + 4)) {
            return measureTooltip(inverter, perPhaseView);
        }
        if (inBox(mx, my, l + PROBE_X, t + PROBE_Y, 4 * PROBE_W, PROBE_H)) {
            return Lang.component("inverter.cee_screen.probe_tooltip");
        }
        if (inBox(mx, my, l + STEADY_X - 2, t + STRIP_Y0, STRIP_X1 - STEADY_X + 2, STRIP_Y1 - STRIP_Y0)) {
            return steadyTooltip(inverter);
        }
        if (inBox(mx, my, l + LOAD_DRUMS_X - 2, t + DRUM_Y - 2, DRUMS_X1 - LOAD_DRUMS_X, DRUM_H + 8)
                || inBox(mx, my, l + DRUMS_X0, t + GLOW_Y - 2, DRUMS_X1 - DRUMS_X0, 6)) {
            return Lang.component("inverter.screen.load_tooltip", InverterRenderer.watts(inverter.phaseWatts(0)),
                    InverterRenderer.watts(inverter.phaseWatts(1)), InverterRenderer.watts(inverter.phaseWatts(2)), maxKw);
        }
        if (inBox(mx, my, l + DIAL_X0, t + DIAL_Y0, DIAL_X1 - DIAL_X0, DIAL_Y1 - DIAL_Y0)) {
            return Lang.component("inverter.screen.scope_tooltip");
        }
        for (int i = 0; i < 3; i++) {
            if (inBox(mx, my, l + LAMPS_X - 1, t + LAMPS_Y + i * LAMP_STEP - 1, 42, LAMP_STEP)) {
                boolean grid = i == 0 && inverter.isFollowingGrid();
                return Lang.component(grid ? "inverter.screen.lamp.grid_tooltip" : new String[]{"inverter.screen.lamp.run_tooltip",
                        "inverter.screen.lamp.limit_tooltip", "inverter.screen.lamp.trip_tooltip"}[i], maxKw);
            }
        }
        if (inBox(mx, my, l + LCD_X0, t + LCD_Y0, LCD_X1 - LCD_X0, LCD_Y1 - LCD_Y0)) {
            if (inverter.runningHz() > 0 && inverter.isRunning() && !inverter.isFollowingGrid()
                    && inverter.runningHz() < frequency - 0.05) {
                return Lang.component("inverter.screen.capped_tooltip", String.format("%.1f", inverter.runningHz()));
            }
            return Lang.component("inverter.screen.phase_tooltip");
        }
        if (inBox(mx, my, l + SLOT_X, t + SLOT_Y, STATUS_X1 - SLOT_X, 16)) {
            return statusLine(inverter);
        }
        if (inBox(mx, my, l + DONE_X, t + DONE_Y, 22, 18)) {
            return Lang.component("inverter.cee_screen.done");
        }
        return null;
    }

    /** What the two views mean, with this inverter's own numbers. */
    private static Component measureTooltip(InverterBlockEntity inv, boolean perPhase) {
        long line = Math.round((inv.lineVolts(0) + inv.lineVolts(1) + inv.lineVolts(2)) / 3);
        long phase = Math.round((inv.phaseVolts(0) + inv.phaseVolts(1) + inv.phaseVolts(2)) / 3);
        return perPhase ? Lang.component("inverter.cee_screen.measure.per_phase_tooltip", phase, line)
                : Lang.component("inverter.cee_screen.measure.between_tooltip", line);
    }

    /** Why the reading holds still, swings or differs between phases. */
    private static Component steadyTooltip(InverterBlockEntity inv) {
        Volts measured = volts(inv);
        return switch (steadiness(inv, measured)) {
            case OFF -> Lang.component("inverter.cee_screen.steady.off_tooltip");
            case STEADY -> Lang.component("inverter.cee_screen.steady.steady_tooltip");
            case SWING -> {
                Volts range = probe == 0 && !perPhaseView && !measured.swinging() ? lineRange(inv) : measured;
                yield inv.isSwingFromFrequency()
                        ? Lang.component("inverter.cee_screen.steady.swing_tooltip", Math.round(range.min()), Math.round(range.max()),
                        String.format("%.1f", inv.runningHz()))
                        : Lang.component("inverter.cee_screen.steady.swing_load_tooltip", Math.round(range.min()), Math.round(range.max()));
            }
            case UNEVEN -> perPhaseView
                    ? Lang.component("inverter.cee_screen.steady.uneven_phase_tooltip", Math.round(inv.phaseVolts(0)),
                    Math.round(inv.phaseVolts(1)), Math.round(inv.phaseVolts(2)))
                    : Lang.component("inverter.cee_screen.steady.uneven_tooltip", Math.round(inv.lineVolts(0)),
                    Math.round(inv.lineVolts(1)), Math.round(inv.lineVolts(2)));
        };
    }

    // --- drawing helpers ----------------------------------------------------------------

    /** A recessed meter panel, the Energy Meter's dark with a light lower edge. */
    private static void sunken(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.fill(x0, y0, x1, y1, METER_DARK);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, METER_MID);
        g.fill(x0 + 1, y1 - 1, x1 - 1, y1, 0xFF5A5960);
    }

    /** A schedule card, as Create draws one: light rim, dark border, medium body. */
    private static void card(GuiGraphics g, int x, int y, int w, int h) {
        stretch(g, x, y + 1, w, h - 2, 7, 233);
        stretch(g, x + 1, y, w - 2, h, 7, 233);
        stretch(g, x + 1, y + 1, w - 2, h - 2, 5, 233);
        stretch(g, x + 2, y + 2, w - 4, h - 4, 7, 233);
    }

    private static void stretch(GuiGraphics g, int x, int y, int w, int h, int u, int v) {
        if (w > 0 && h > 0) {
            g.blit(SCHEDULE, x, y, w, h, u, v, 1, 1, 256, 256);
        }
    }

    /** A round knob like the RTI's ({@link CreateStyle#knob}). */
    static void knob(GuiGraphics g, int cx, int cy, float fraction, int pointer) {
        CreateStyle.knob(g, cx, cy, KNOB_R, SWEEP, fraction, pointer);
    }

    static void disc(GuiGraphics g, double cx, double cy, double r, int color) {
        CreateStyle.disc(g, cx, cy, r, color);
    }

    static void dot(GuiGraphics g, double x, double y, int color) {
        CreateStyle.dot(g, x, y, color);
    }

    static void line(GuiGraphics g, double x0, double y0, double x1, double y1, int color) {
        CreateStyle.line(g, x0, y0, x1, y1, color);
    }

    private void fitCentered(GuiGraphics g, String text, double centerX, double y, int maxWidth, int color, boolean shadow) {
        int w = font.width(text);
        float scale = w > maxWidth ? maxWidth / (float) w : 1f;
        g.pose().pushPose();
        g.pose().translate(centerX - w * scale / 2.0, y + (1 - scale) * 4, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, 0, 0, color, shadow);
        g.pose().popPose();
    }

    private static boolean inBox(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // --- input ------------------------------------------------------------------------

    private boolean overKnob(double mx, double my, int knobX) {
        double dx = mx - (left() + knobX), dy = my - (top() + KNOB_Y);
        return dx * dx + dy * dy <= (KNOB_R + 2) * (KNOB_R + 2);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int l = left(), t = top();
            int cx = l + COVER_X, cy = t + COVER_Y;
            if (OverrideCover.overCover(mx, my, cx, cy, COVER_W, COVER_H, isLidOpen())) {
                toggleLid();
                return true;
            }
            if (isLidOpen() && OverrideCover.overSwitch(mx, my, cx, cy, COVER_W, COVER_H)) {
                toggleOverride();
                return true;
            }
            if (inBox(mx, my, l + STRIP_X0, t + STRIP_Y0, LABELS_X1 - STRIP_X0, STRIP_Y1 - STRIP_Y0)) {
                // The lever: a click on a row picks it, a click on the lever itself throws it.
                boolean toPer = mx < l + LABELS_X ? !perPhaseView : my >= t + ROW2_Y - 1;
                if (toPer != perPhaseView) {
                    perPhaseView = toPer;
                    click(toPer ? 0.8f : 1.0f);
                }
                return true;
            }
            for (int i = 0; i < 4; i++) {
                if (inBox(mx, my, l + PROBE_X + i * PROBE_W, t + PROBE_Y, PROBE_W - 1, PROBE_H)) {
                    if (probe != i) {
                        probe = i;
                        click(1.1f + 0.05f * i);
                    }
                    return true;
                }
            }
            if (overKnob(mx, my, FREQ_KNOB_X)) {
                if (!refuseLocked()) {
                    dragging = 1;
                    turnTo(mx, my);
                }
                return true;
            }
            if (overKnob(mx, my, VOLT_KNOB_X)) {
                dragging = 2;
                turnTo(mx, my);
                return true;
            }
            if (inBox(mx, my, l + SEQ_X, t + SEQ_Y, SEQ_W, SEQ_H)) {
                toggleSequence();
                return true;
            }
            if (inBox(mx, my, l + POWER_X, t + POWER_Y, ICON_W, ICON_H)) {
                toggleEnabled();
                return true;
            }
            if (inBox(mx, my, l + DONE_X, t + DONE_Y, 22, 18)) {
                click(1f);
                onClose();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (dragging != 0) {
            turnTo(mx, my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        int step = (int) Math.signum(scrollY);
        if (step == 0) {
            return false;
        }
        int l = left(), t = top();
        if (overKnob(mx, my, FREQ_KNOB_X) || inBox(mx, my, l + FREQ_DRUMS_X - 2, t + DRUM_Y - 2, 4 * DRUM_PITCH + 4, DRUM_H + 4)) {
            scrollFrequency(step);
        } else if (overKnob(mx, my, VOLT_KNOB_X)) {
            scrollSetpoint(step);
        } else {
            return false;
        }
        return true;
    }

    private void turnTo(double mx, double my) {
        int knobX = dragging == 1 ? FREQ_KNOB_X : VOLT_KNOB_X;
        double dx = mx - (left() + knobX), dy = my - (top() + KNOB_Y);
        if (dx * dx + dy * dy < 9) {
            return;
        }
        double degrees = Math.toDegrees(Math.atan2(dx, -dy));
        double fraction = Math.max(0, Math.min(1, (degrees + SWEEP / 2) / SWEEP));
        if (dragging == 1) {
            setFrequency(Math.round(InverterDevice.MIN_HZ + fraction * (InverterDevice.MAX_HZ - InverterDevice.MIN_HZ)));
        } else {
            setSetpoint(PRESETS[(int) Math.round(fraction * (PRESETS.length - 1))]);
        }
    }
}
