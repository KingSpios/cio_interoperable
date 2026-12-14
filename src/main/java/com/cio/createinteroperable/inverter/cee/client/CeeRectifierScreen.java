package com.cio.createinteroperable.inverter.cee.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.client.VisorText;
import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import com.cio.createinteroperable.inverter.cee.RectifierDevice;
import com.cio.createinteroperable.inverter.cee.RectifierSettingsPacket;
import com.cio.createinteroperable.inverter.cee.RectifierState;
import com.cio.createinteroperable.inverter.cee.Rectifying;

/**
 * The CEE Rectifier's panel, in the CEE Inverter's Create style (see the cio-create-style-ui
 * skill), reading the other way: AC in, DC out.
 *
 * <ul>
 *   <li><b>Header</b>: the state's colour (slate running, amber limiting or waiting for AC, red
 *   tripped or over-voltage, grey off).</li>
 *   <li><b>Drums</b>: AC IN (volts between phases), DC OUT volts, kW, over the load glow line. Under
 *   them the ripple strip: the ripple in volts, a live trace of the six-pulse output (magnified) and
 *   the input lamp (steady three-phase / uneven / not AC), with the input's Hz and phase order.</li>
 *   <li><b>Instruments</b>: the RTI LCD (state, input, each phase, DC out) and the phasor dial of
 *   the input, drawn in the order it was measured.</li>
 *   <li><b>Controls</b>: the OUTPUT knob (DC setpoint), the regulator's tap gauge with the most the
 *   bridge can give, CEE's connect / disconnect icon as the switch, RUN / LIMIT / TRIP lamps.</li>
 *   <li><b>Footer</b>: lamp, what it is doing or what to fix, Done.</li>
 * </ul>
 */
public class CeeRectifierScreen extends Screen {
    private static final int EXTRA = 24, FRAME_H = CreateStyle.BG_H + EXTRA;
    static final int[] PRESETS = {0, 12, 24, 48, 110, 120, 220, 240, 300, 400, 500, 600, 750, 800, 1000, 1500, 2000, 3000, 4000};

    // Layout, GUI px from the frame's top left (as CeeInverterScreen's).
    private static final int DRUMS_X0 = 18, DRUMS_Y0 = 18, DRUMS_X1 = 233, DRUMS_Y1 = 83;
    private static final int DRUM_Y = 31, DRUM_H = CreateStyle.DRUM_H, DRUM_PITCH = CreateStyle.DRUM_PITCH;
    private static final int IN_DRUMS_X = 26, DC_DRUMS_X = 104, LOAD_DRUMS_X = 178;
    private static final int STRIP_X0 = 22, STRIP_Y0 = 56, STRIP_X1 = 229, STRIP_Y1 = 76;
    private static final int RIPPLE_X = 26, SCOPE_X0 = 66, SCOPE_X1 = 166, INPUT_X = 173, INPUT_Y = 59;
    private static final int GLOW_Y = 79;
    private static final int LCD_X0 = 18, LCD_Y0 = 86, LCD_X1 = 139, LCD_Y1 = 160;
    private static final int DIAL_X0 = 143, DIAL_Y0 = 86, DIAL_X1 = 233, DIAL_Y1 = 160;
    private static final int CARD_X0 = 18, CARD_Y0 = 164, CARD_X1 = 233, CARD_Y1 = 210;
    private static final int KNOB_X = 40, KNOB_Y = 183, KNOB_R = 11;
    private static final int TAP_X0 = 66, TAP_X1 = 132, TAP_Y = 174, TAP_H = 9;
    private static final int POWER_X = 144, POWER_Y = 175;
    private static final int LAMPS_X = 168, LAMPS_Y = 170, LAMP_STEP = 12;
    private static final float SWEEP = RectifierState.KNOB_SWEEP;
    private static final int ICON_OFF_U = 211, ICON_ON_U = 227, ICON_V = 121, ICON_W = 15, ICON_H = 16;
    private static final int TEXT = CreateStyle.TEXT_DARK;
    private static final int TRACE = 0xFF7DFF8A, TRACE_DIM = 0xFF2F5A36;

    private enum Input { NONE, STEADY, UNEVEN, NOT_AC }

    private final BlockPos pos;
    private final String maxKw;
    private boolean enabled;
    private int setpoint;
    private boolean setpointDirty, dragging;
    private int pendingTicks;
    private double inShown = Double.NaN, dcShown, loadShown;

    CeeRectifierScreen(RectifierState rectifier) {
        super(rectifier.blockEntity().getBlockState().getBlock().getName());
        this.pos = rectifier.blockEntity().getBlockPos();
        this.maxKw = rectifier.maxKw();
        this.enabled = rectifier.isEnabled();
        this.setpoint = rectifier.setpoint();
    }

    @Nullable
    private RectifierState rectifier() {
        return minecraft != null && minecraft.level != null ? RectifierState.of(minecraft.level.getBlockEntity(pos)) : null;
    }

    private int left() {
        return (width - CreateStyle.BG_W) / 2;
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
        RectifierState r = rectifier();
        if (r == null) {
            return;
        }
        int l = left(), t = top();
        drawHeader(g, r, l, t);
        drawDrums(g, r, l, t);
        drawLcd(g, r, l, t);
        drawDial(g, r, l, t);
        drawControls(g, r, l, t, mouseX, mouseY);
        CreateStyle.footer(g, font, l, t, EXTRA, lampColour(r), statusLine(r), mouseX, mouseY);

        Component tip = tooltip(mouseX, mouseY, r);
        if (tip != null && !dragging) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            g.renderTooltip(font, font.split(tip, 200), mouseX, mouseY);
            g.pose().popPose();
        }
    }

    private void drawHeader(GuiGraphics g, RectifierState r, int l, int t) {
        RectifierDevice.State state = r.state();
        CreateStyle.Header colour = switch (state) {
            case RUNNING -> CreateStyle.Header.SLATE;
            case LIMIT, NO_AC -> CreateStyle.Header.AMBER;
            case OFF -> CreateStyle.Header.GRAY;
            default -> CreateStyle.Header.RED;
        };
        CreateStyle.header(g, font, l, t, colour, title, Lang.component("rectifier.visor." + state.key()).getString());
    }

    private void drawDrums(GuiGraphics g, RectifierState r, int l, int t) {
        CreateStyle.sunken(g, l + DRUMS_X0, t + DRUMS_Y0, l + DRUMS_X1, t + DRUMS_Y1);
        // Targets on whole display steps, so the drums stand still when the reading does.
        double in = Math.round(r.lineAvg());
        double dc = r.isRunning() ? Math.round(r.dcVolts()) : 0;
        double kw = r.isRunning() ? Math.round(r.dcWatts() / 100.0) / 10.0 : 0;
        inShown = CreateStyle.settle(inShown, in, 0.12f, 1);
        dcShown = CreateStyle.settle(dcShown, dc, 0.12f, 1);
        loadShown = CreateStyle.settle(loadShown, kw, 0.12f, 0.1);

        drumCaption(g, l + IN_DRUMS_X, 4, "rectifier.cee_screen.drum.in", t);
        drumCaption(g, l + DC_DRUMS_X, 4, "rectifier.cee_screen.drum.dc", t);
        drumCaption(g, l + LOAD_DRUMS_X, 3, "inverter.cee_screen.drum.kw", t);
        CreateStyle.drums(g, font, l + IN_DRUMS_X, t + DRUM_Y, inShown, 4, 0);
        CreateStyle.drums(g, font, l + DC_DRUMS_X, t + DRUM_Y, dcShown, 4, 0);
        CreateStyle.drums(g, font, l + LOAD_DRUMS_X, t + DRUM_Y, loadShown * 10, 3, 1);
        drawStrip(g, r, l, t);
        CreateStyle.glowLine(g, l + DRUMS_X0 + 5, l + DRUMS_X1 - 5, t + GLOW_Y, r.isRunning() ? r.dcWatts() / r.maxPower() : 0);
    }

    private void drumCaption(GuiGraphics g, int x, int drums, String key, int t) {
        int w = drums * DRUM_PITCH;
        CreateStyle.fitCentered(g, font, Lang.component(key).getString(), x + w / 2.0, t + DRUMS_Y0 + 3, w + 8, CreateStyle.CAPTION, false);
    }

    /** The strip under the drums: ripple figure, the six-pulse trace, the input lamp. */
    private void drawStrip(GuiGraphics g, RectifierState r, int l, int t) {
        int x0 = l + STRIP_X0, y0 = t + STRIP_Y0, x1 = l + STRIP_X1, y1 = t + STRIP_Y1;
        g.fill(x0, y0, x1, y1, CreateStyle.METER_DARK);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, CreateStyle.STRIP);

        boolean running = r.isRunning();
        small(g, Lang.component("rectifier.cee_screen.ripple").getString(), l + RIPPLE_X, t + STRIP_Y0 + 3, 38, CreateStyle.CAPTION);
        small(g, running ? "±" + Math.round(r.rippleVolts()) + " V" : "-", l + RIPPLE_X, t + STRIP_Y0 + 11, 38,
                running ? CreateStyle.BRIGHT : CreateStyle.DIM);

        // The trace: the bridge's output, the top of the three phases' spread, six bumps a cycle;
        // two cycles shown, slowed to one a second, the bumps magnified to read.
        int sx0 = l + SCOPE_X0, sx1 = l + SCOPE_X1, sy0 = y0 + 2, sy1 = y1 - 2;
        g.fill(sx0, sy0, sx1, sy1, 0xFF101412);
        int mid = (sy0 + sy1) / 2;
        for (int x = sx0 + 1; x < sx1; x += 3) {
            g.fill(x, mid, x + 1, mid + 1, TRACE_DIM);
        }
        if (running && r.dcNatural() > 0) {
            double percent = r.rippleVolts() / r.dcNatural();
            double amp = Math.min((sy1 - sy0) / 2.0 - 1, percent * 160);
            double drift = (System.currentTimeMillis() % 1000L) / 1000.0 * 360.0;
            int prev = Integer.MIN_VALUE;
            for (int x = sx0 + 1; x < sx1 - 1; x++) {
                double theta = Math.toRadians((x - sx0) / (double) (sx1 - sx0) * 720.0 + drift);
                double a = Math.sin(theta), b = Math.sin(theta - 2 * Math.PI / 3), c = Math.sin(theta + 2 * Math.PI / 3);
                double env = Math.max(a, Math.max(b, c)) - Math.min(a, Math.min(b, c));
                // env runs 1.5..1.732 (times the phase peak); centred on its mean, 1.654.
                int y = (int) Math.round(mid - (env - 1.654) / 0.116 * amp);
                int from = prev == Integer.MIN_VALUE ? y : prev;
                g.fill(x, Math.min(from, y), x + 1, Math.max(from, y) + 1, TRACE);
                prev = y;
            }
        }

        // The input lamp: steady three-phase, uneven, not AC, nothing.
        Input input = input(r);
        int lamp = switch (input) {
            case NONE -> CreateStyle.LAMP_OFF;
            case STEADY -> CreateStyle.LAMP_GREEN;
            case UNEVEN, NOT_AC -> CreateStyle.LAMP_AMBER;
        };
        int lx = l + INPUT_X, ly = t + INPUT_Y;
        CreateStyle.lamp(g, lx, ly, 5, lamp, input != Input.NONE);
        small(g, Lang.component("rectifier.cee_screen.input." + input.name().toLowerCase(Locale.ROOT)).getString(),
                lx + 8, ly - 1, 48, input != Input.NONE ? CreateStyle.BRIGHT : CreateStyle.DIM);
        if (r.inputHz() > 0) {
            small(g, String.format("%.1f Hz ", r.inputHz()) + Lang.component(r.isInputAcb() ? "inverter.seq.acb" : "inverter.seq.abc").getString(),
                    lx + 8, ly + 8, 48, CreateStyle.CAPTION);
        }
    }

    private static Input input(RectifierState r) {
        if (r.lineAvg() < RectifierDevice.MIN_LINE) {
            return Input.NONE;
        }
        if (r.isInputUnsteady()) {
            return Input.NOT_AC;
        }
        double lo = Math.min(r.lineVolts(0), Math.min(r.lineVolts(1), r.lineVolts(2)));
        double hi = Math.max(r.lineVolts(0), Math.max(r.lineVolts(1), r.lineVolts(2)));
        return hi - lo > Math.max(2, 0.05 * r.lineAvg()) ? Input.UNEVEN : Input.STEADY;
    }

    /** Strip text: three-quarter size, shrunk further to fit. */
    private void small(GuiGraphics g, String text, int x, int y, int maxWidth, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        float scale = Math.min(0.75f, maxWidth / (float) Math.max(1, font.width(text)));
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, 0, 0, colour, false);
        g.pose().popPose();
    }

    private void drawLcd(GuiGraphics g, RectifierState r, int l, int t) {
        int x0 = l + LCD_X0, y0 = t + LCD_Y0, x1 = l + LCD_X1, y1 = t + LCD_Y1;
        CeeInverterScreen.bezel(g, x0, y0, x1, y1);
        int ix0 = x0 + 5, iy0 = y0 + 5, ix1 = x1 - 5, iy1 = y1 - 5;
        if (r.lineAvg() < RectifierDevice.MIN_LINE && !r.isRunning()) {
            // No mains, no backlight: the rectifier runs its electronics off its own input.
            g.fill(ix0, iy0, ix1, iy1, 0xFF4A535C);
            return;
        }
        g.fillGradient(ix0, iy0, ix1, iy1, CeeInverterScreen.LCD_LIT, CeeInverterScreen.LCD_LIT_LOW);
        String[][] rows = {
                {Lang.component("inverter.screen.row.state").getString(), Lang.component("rectifier.visor." + r.state().key()).getString()},
                {Lang.component("rectifier.cee_screen.row.in").getString(), Math.round(r.lineAvg()) + " V "
                        + (r.inputHz() > 0 ? String.format("%.1f Hz", r.inputHz()) : "--")},
                {"L1", phase(r, 0)},
                {"L2", phase(r, 1)},
                {"L3", phase(r, 2)},
                {Lang.component("rectifier.screen.row.dc").getString(), r.isRunning()
                        ? Math.round(r.dcVolts()) + " V " + String.format("%.1f", r.dcAmps()) + " A" : "--"},
        };
        for (int i = 0; i < rows.length; i++) {
            int y = iy0 + 3 + i * 10;
            int ink = i >= 2 && i <= 4 ? CeeInverterScreen.PHASE_INK[i - 2] : VisorText.LCD_INK_DIM;
            VisorText.drawGui(g, font, rows[i][0], ix0 + 3, y, ink, VisorText.LCD_SHADOW);
            String value = rows[i][1];
            float scale = Math.min(1f, (ix1 - ix0 - 30) / (float) Math.max(1, font.width(value)));
            g.pose().pushPose();
            g.pose().translate(ix1 - 3 - font.width(value) * scale, y + (1 - scale) * 4, 0);
            g.pose().scale(scale, scale, 1f);
            VisorText.drawGui(g, font, value, 0, 0, VisorText.LCD_INK, VisorText.LCD_SHADOW);
            g.pose().popPose();
        }
    }

    private static String phase(RectifierState r, int i) {
        return Math.round(r.phaseVolts(i)) + "|" + Math.round(r.lineVolts(i)) + " V " + String.format("%.1f", r.phaseAmps(i)) + " A";
    }

    /** The input's phasors, in the order measured (L1 up, the others behind it clockwise). */
    private void drawDial(GuiGraphics g, RectifierState r, int l, int t) {
        CreateStyle.sunken(g, l + DIAL_X0, t + DIAL_Y0, l + DIAL_X1, t + DIAL_Y1);
        double cx = l + (DIAL_X0 + DIAL_X1) / 2.0, cy = t + (DIAL_Y0 + DIAL_Y1) / 2.0 + 4;
        double rad = Math.min(DIAL_X1 - DIAL_X0, DIAL_Y1 - DIAL_Y0) / 2.0 - 10;
        CeeInverterScreen.disc(g, cx, cy, rad + 2, 0xFF8E9298);
        CeeInverterScreen.disc(g, cx, cy, rad, CeeInverterScreen.DIAL_FACE);
        for (int a = 0; a < 360; a += 30) {
            double ar = Math.toRadians(a);
            for (double d = rad - (a % 90 == 0 ? 5 : 3); d < rad - 1; d += 0.5) {
                CeeInverterScreen.dot(g, cx + Math.sin(ar) * d, cy - Math.cos(ar) * d, 0xFF6A6E74);
            }
        }
        if (r.inputHz() > 0) {
            double max = Math.max(1, Math.max(r.phaseVolts(0), Math.max(r.phaseVolts(1), r.phaseVolts(2))));
            for (int i = 0; i < 3; i++) {
                double length = (rad - 6) * r.phaseVolts(i) / max;
                double angle = Math.toRadians(-r.phaseOffset(i));
                CeeInverterScreen.line(g, cx, cy, cx + Math.sin(angle) * length, cy - Math.cos(angle) * length, CeeInverterScreen.PHASE[i]);
                double lx = cx + Math.sin(angle) * (rad - 12), ly = cy - Math.cos(angle) * (rad - 12) + (i == 0 ? 8 : 0);
                CreateStyle.fitCentered(g, font, "L" + (i + 1), lx + 6 * Math.sin(angle + Math.PI / 2), ly - 4, 20,
                        CeeInverterScreen.PHASE[i], false);
            }
            String seq = Lang.component(r.isInputAcb() ? "inverter.seq.acb" : "inverter.seq.abc").getString();
            CreateStyle.fitRight(g, font, seq, l + DIAL_X1 - 4, t + DIAL_Y1 - 11, 40, CreateStyle.CAPTION, false);
        }
        CeeInverterScreen.disc(g, cx, cy, 2.5, 0xFFB8BCC2);
        CreateStyle.fitLeft(g, font, Lang.component("rectifier.cee_screen.dial").getString(), l + DIAL_X0 + 4, t + DIAL_Y0 + 3,
                DIAL_X1 - DIAL_X0 - 8, CreateStyle.CAPTION, false);
    }

    private void drawControls(GuiGraphics g, RectifierState r, int l, int t, int mouseX, int mouseY) {
        CreateStyle.card(g, l + CARD_X0, t + CARD_Y0, CARD_X1 - CARD_X0, CARD_Y1 - CARD_Y0);
        CeeInverterScreen.knob(g, l + KNOB_X, t + KNOB_Y, presetIndex(setpoint) / (float) (PRESETS.length - 1), 0xFF2E2E30);
        caption(g, "rectifier.screen.output", l + KNOB_X, 34);

        // The regulator: how far down the bridge's own voltage is tapped (full = unregulated), and the ceiling.
        int gx0 = l + TAP_X0, gx1 = l + TAP_X1, gy = t + TAP_Y;
        g.fill(gx0, gy, gx1, gy + TAP_H, CreateStyle.METER_DARK);
        g.fill(gx0 + 1, gy + 1, gx1 - 1, gy + TAP_H - 1, CreateStyle.METER_MID);
        double fraction = r.isRunning() ? r.tap() / (double) RectifierDevice.TAPS : 0;
        int lit = gx0 + 1 + (int) Math.round((gx1 - gx0 - 2) * fraction);
        g.fill(gx0 + 1, gy + 1, lit, gy + TAP_H - 1, setpoint > 0 && r.tap() < RectifierDevice.TAPS ? 0xFF5CC8FF : 0xFFB8B8C0);
        for (int i = 1; i < 8; i++) {
            int x = gx0 + (gx1 - gx0) * i / 8;
            g.fill(x, gy + 1, x + 1, gy + 3, CreateStyle.METER_DARK);
        }
        String ceiling = Lang.component("rectifier.cee_screen.max", Math.round(r.dcNatural())).getString();
        CreateStyle.fitCentered(g, font, ceiling, (gx0 + gx1) / 2.0, gy + TAP_H + 3, gx1 - gx0, TEXT, false);
        caption(g, "rectifier.cee_screen.tap", (gx0 + gx1) / 2, gx1 - gx0);

        g.blit(CreateStyle.CEE_METER, l + POWER_X, t + POWER_Y, enabled ? ICON_ON_U : ICON_OFF_U, ICON_V, ICON_W, ICON_H, 256, 256);
        if (CreateStyle.in(mouseX, mouseY, l + POWER_X, t + POWER_Y, ICON_W, ICON_H)) {
            g.fill(l + POWER_X, t + POWER_Y, l + POWER_X + ICON_W, t + POWER_Y + ICON_H, 0x30FFFFFF);
        }
        caption(g, enabled ? "inverter.screen.on" : "inverter.screen.off", l + POWER_X + ICON_W / 2, 34);

        RectifierDevice.State state = r.state();
        boolean[] on = {r.isRunning(), state == RectifierDevice.State.LIMIT, state == RectifierDevice.State.TRIPPED};
        int[] colours = {CreateStyle.LAMP_GREEN, CreateStyle.LAMP_AMBER, CreateStyle.LAMP_RED};
        String[] keys = {"inverter.screen.lamp.run", "inverter.screen.lamp.limit", "inverter.screen.lamp.trip"};
        for (int i = 0; i < 3; i++) {
            int lx = l + LAMPS_X, ly = t + LAMPS_Y + i * LAMP_STEP;
            CreateStyle.lamp(g, lx, ly, 6, colours[i], on[i]);
            CreateStyle.fitLeft(g, font, Lang.component(keys[i]).getString(), lx + 10, ly - 1, 50, TEXT, false);
        }
    }

    private void caption(GuiGraphics g, String key, int centerX, int width) {
        CreateStyle.fitCentered(g, font, Lang.component(key).getString(), centerX, top() + CARD_Y1 - 10, width, TEXT, false);
    }

    private static int lampColour(RectifierState r) {
        return switch (r.state()) {
            case RUNNING -> CreateStyle.LAMP_GREEN;
            case LIMIT, NO_AC, STARTING -> CreateStyle.LAMP_AMBER;
            case OFF -> 0xFF5A5A5A;
            default -> CreateStyle.LAMP_RED;
        };
    }

    /** The footer: what's wrong with the input if anything, else the state. */
    private Component statusLine(RectifierState r) {
        if (r.state() == RectifierDevice.State.TRIPPED && r.fault() != Rectifying.Fault.NONE) {
            return Lang.component("rectifier.fault." + r.fault().key());
        }
        if (r.isInputUnsteady() && r.state() != RectifierDevice.State.NO_SYNC) {
            return Lang.component("rectifier.goggles.unsteady");
        }
        if (r.state() == RectifierDevice.State.RUNNING && setpoint > 0 && setpoint > r.dcNatural() + 2) {
            return Lang.component("rectifier.cee_screen.status.short_of", setpoint, Math.round(r.dcNatural()));
        }
        return Lang.component("rectifier.state." + r.state().key(), r.ratedAmpsText());
    }

    @Nullable
    private Component tooltip(int mx, int my, RectifierState r) {
        int l = left(), t = top();
        if (overKnob(mx, my)) {
            return setpoint == 0 ? Lang.component("rectifier.screen.output_follow_tooltip")
                    : Lang.component("rectifier.screen.output_tooltip", setpoint);
        }
        if (CreateStyle.in(mx, my, l + TAP_X0, t + TAP_Y, TAP_X1 - TAP_X0, CARD_Y1 - TAP_Y)) {
            return Lang.component("rectifier.cee_screen.tap_tooltip", r.tap(), RectifierDevice.TAPS, Math.round(r.dcNatural()),
                    Math.round(r.lineAvg()));
        }
        if (CreateStyle.in(mx, my, l + POWER_X, t + POWER_Y, ICON_W, ICON_H)) {
            return Lang.component("inverter.screen.switch_tooltip");
        }
        for (int i = 0; i < 3; i++) {
            if (CreateStyle.in(mx, my, l + LAMPS_X - 1, t + LAMPS_Y + i * LAMP_STEP - 1, 60, LAMP_STEP)) {
                return Lang.component(new String[]{"rectifier.cee_screen.lamp.run_tooltip", "rectifier.cee_screen.lamp.limit_tooltip",
                        "rectifier.cee_screen.lamp.trip_tooltip"}[i], r.ratedAmpsText());
            }
        }
        if (CreateStyle.in(mx, my, l + IN_DRUMS_X - 2, t + DRUMS_Y0, 4 * DRUM_PITCH + 4, DRUM_Y + DRUM_H + 2 - DRUMS_Y0)) {
            return Lang.component("rectifier.cee_screen.in_tooltip", Math.round(r.lineAvg()), Math.round(r.lineAvg() / Math.sqrt(3)));
        }
        if (CreateStyle.in(mx, my, l + DC_DRUMS_X - 2, t + DRUMS_Y0, 4 * DRUM_PITCH + 4, DRUM_Y + DRUM_H + 2 - DRUMS_Y0)) {
            return Lang.component("rectifier.cee_screen.dc_tooltip", Math.round(r.dcNatural()), Math.round(r.lineAvg()));
        }
        if (CreateStyle.in(mx, my, l + LOAD_DRUMS_X - 2, t + DRUMS_Y0, DRUMS_X1 - LOAD_DRUMS_X, DRUM_Y + DRUM_H + 2 - DRUMS_Y0)
                || CreateStyle.in(mx, my, l + DRUMS_X0, t + GLOW_Y - 2, DRUMS_X1 - DRUMS_X0, 6)) {
            return Lang.component("rectifier.cee_screen.load_tooltip", Math.round(r.dcWatts()), Math.round(r.acWatts()), maxKw);
        }
        if (CreateStyle.in(mx, my, l + STRIP_X0, t + STRIP_Y0, SCOPE_X1 - STRIP_X0, STRIP_Y1 - STRIP_Y0)) {
            double percent = r.dcNatural() > 0 ? r.rippleVolts() / r.dcNatural() * 100 : 0;
            return Lang.component("rectifier.cee_screen.ripple_tooltip", Math.round(r.rippleVolts()), String.format("%.1f", percent));
        }
        if (CreateStyle.in(mx, my, l + INPUT_X - 2, t + STRIP_Y0, STRIP_X1 - INPUT_X + 2, STRIP_Y1 - STRIP_Y0)) {
            Input input = input(r);
            return input == Input.UNEVEN
                    ? Lang.component("rectifier.cee_screen.input.uneven_tooltip", Math.round(r.lineVolts(0)), Math.round(r.lineVolts(1)),
                    Math.round(r.lineVolts(2)))
                    : Lang.component("rectifier.cee_screen.input." + input.name().toLowerCase(Locale.ROOT) + "_tooltip");
        }
        if (CreateStyle.in(mx, my, l + DIAL_X0, t + DIAL_Y0, DIAL_X1 - DIAL_X0, DIAL_Y1 - DIAL_Y0)) {
            return Lang.component("rectifier.cee_screen.dial_tooltip");
        }
        if (CreateStyle.in(mx, my, l + LCD_X0, t + LCD_Y0, LCD_X1 - LCD_X0, LCD_Y1 - LCD_Y0)) {
            return Lang.component("rectifier.screen.phase_tooltip");
        }
        if (CreateStyle.overSlot(mx, my, l, t, EXTRA)) {
            return statusLine(r);
        }
        if (CreateStyle.overDone(mx, my, l, t, EXTRA)) {
            return Lang.component("inverter.cee_screen.done");
        }
        return null;
    }

    // --- input ------------------------------------------------------------------------

    private static int presetIndex(int volts) {
        int best = 0;
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] <= volts) {
                best = i;
            }
        }
        return best;
    }

    private boolean overKnob(double mx, double my) {
        double dx = mx - (left() + KNOB_X), dy = my - (top() + KNOB_Y);
        return dx * dx + dy * dy <= (KNOB_R + 2) * (KNOB_R + 2);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int l = left(), t = top();
            if (overKnob(mx, my)) {
                dragging = true;
                turnTo(mx, my);
                return true;
            }
            if (CreateStyle.in(mx, my, l + POWER_X, t + POWER_Y, ICON_W, ICON_H)) {
                enabled = !enabled;
                pendingTicks = 10;
                send(RectifierSettingsPacket.ENABLED, enabled ? 1 : 0);
                click(enabled ? 1.2f : 0.9f);
                return true;
            }
            if (CreateStyle.overDone(mx, my, l, t, EXTRA)) {
                click(1f);
                onClose();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (dragging) {
            turnTo(mx, my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        int step = (int) Math.signum(scrollY);
        if (step == 0 || !overKnob(mx, my)) {
            return false;
        }
        if (hasShiftDown() || hasControlDown()) {
            setSetpoint(setpoint + step * (hasShiftDown() ? 10 : 1));
        } else {
            int index = presetIndex(setpoint);
            int next = step < 0 && PRESETS[index] != setpoint ? index : index + step;
            setSetpoint(PRESETS[Math.max(0, Math.min(PRESETS.length - 1, next))]);
        }
        return true;
    }

    private void turnTo(double mx, double my) {
        double dx = mx - (left() + KNOB_X), dy = my - (top() + KNOB_Y);
        if (dx * dx + dy * dy < 9) {
            return;
        }
        double degrees = Math.toDegrees(Math.atan2(dx, -dy));
        double fraction = Math.max(0, Math.min(1, (degrees + SWEEP / 2) / SWEEP));
        setSetpoint(PRESETS[(int) Math.round(fraction * (PRESETS.length - 1))]);
    }

    private void setSetpoint(int volts) {
        int clamped = RectifierState.clampSetpoint(volts);
        if (clamped != setpoint) {
            setpoint = clamped;
            setpointDirty = true;
            click(1.4f);
        }
    }

    private void send(int setting, double value) {
        PacketDistributor.sendToServer(new RectifierSettingsPacket(pos, setting, value));
    }

    private void click(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4f));
        }
    }

    @Override
    public void tick() {
        super.tick();
        flush();
        RectifierState r = rectifier();
        if (r == null) {
            onClose();
            return;
        }
        if (pendingTicks > 0) {
            pendingTicks--;
        } else if (!dragging) {
            // A trip switches it off server side; the icon follows. So does the in-world knob or a computer.
            enabled = r.isEnabled();
            if (!setpointDirty) {
                setpoint = r.setpoint();
            }
        }
    }

    private void flush() {
        if (setpointDirty) {
            setpointDirty = false;
            pendingTicks = 10;
            send(RectifierSettingsPacket.SETPOINT, setpoint);
        }
    }

    @Override
    public void removed() {
        flush();
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
