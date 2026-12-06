package com.cio.createinteroperable.powerkit.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.grid.Pool;
import com.cio.createinteroperable.powerkit.PowerKitControls.Lever;
import com.cio.createinteroperable.telephone.client.VisorText;
import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.powerkit.IndustrialControls;
import com.cio.createinteroperable.powerkit.PowerKitControls;
import com.cio.createinteroperable.powerkit.PowerKitGuard;
import com.cio.createinteroperable.powerkit.PowerKitLabels;
import com.cio.createinteroperable.powerkit.PowerKitPanel;
import com.cio.createinteroperable.powerkit.PowerKitPanelPacket;
import com.cio.createinteroperable.powerkit.PowerKitReadout;

/**
 * The tier-4 Power Kit's control panel (right-click it with an empty hand), in CIO's Create style
 * ({@link CreateStyle}, the CEE Inverter's family): Create's schedule frame with a header coloured
 * by the kit's state; odometer drums for intake volts, usage and core temperature over a glow
 * line showing the busiest rail; the six face-plate readouts on an RTI-style LCD; the intake tap
 * and Line Outlet voltage as segmented selectors; the four power levers (main, Line Outlet, 120 V,
 * 12 V) on a schedule card, ON at the top, OFF at the bottom, {@link PowerKitControls#OFF_STEP}
 * detents of 20 % each; and the schedule's footer with a status lamp, a sentence saying what the
 * kit is doing, and the Done tick.
 *
 * <p>The card has three folder tabs: LEVERS (the four levers), PROTECTION ({@link IndustrialControls}:
 * relay elements OV / UV / OC / OT, RESET, auto tap, load shed, derate, five state lamps and the last
 * two log entries) and METER (energy per outlet set, peak demand, meter reset, and the trip log).</p>
 *
 * <p>Everything is read live off the client copy of the kit every frame, so the selectors follow
 * the kit's Create slider and vice versa. A lever travels one detent every
 * {@link #TICKS_PER_DETENT} ticks toward where it was dragged, sending one
 * {@link PowerKitPanelPacket} per detent so the kit plays a step sound for each.</p>
 */
public class PowerKitPanelScreen extends Screen {
    /** The schedule frame made this much taller for the lever card. */
    private static final int EXTRA = 44;

    private static final int DRUMS_X0 = 18, DRUMS_Y0 = 18, DRUMS_X1 = 233, DRUMS_Y1 = 59;
    private static final int DRUM_Y = 31, GLOW_Y = 55;
    private static final int INTAKE_DRUMS_X = 26, USAGE_DRUMS_X = 100, TEMP_DRUMS_X = 182;
    private static final int LCD_X0 = 18, LCD_Y0 = 62, LCD_X1 = 139, LCD_Y1 = 136;
    private static final int SEL_X0 = 143, SEL_Y0 = 62, SEL_X1 = 233, SEL_Y1 = 136;
    private static final int TAP_Y = 75, LINE_Y = 105, SEG_H = 14;
    private static final int CARD_X0 = 18, CARD_Y0 = 153, CARD_X1 = 233, CARD_Y1 = 229;
    private static final int TAB_X = 20, TAB_Y = 140, TAB_W = 64, TAB_H = 13;
    private static final String[] TAB_KEYS = {"powerkit.panel.tab.levers", "powerkit.panel.tab.protection", "powerkit.panel.tab.meter"};
    /** The card tab in front, remembered for the session. */
    private static int tab;
    private static final int LEVER_W = 20, KNOB_H = 6, DETENT_SPACING = 8;
    private static final int LEVER_H = KNOB_H + PowerKitControls.OFF_STEP * DETENT_SPACING;
    private static final int LEVER_LABEL_Y = 158, LEVER_Y = 170;
    private static final int TICKS_PER_DETENT = 2;
    /** Ticks after a lever stops during which the kit's (possibly older) synced value is ignored. */
    private static final int SETTLE_TICKS = 10;

    /** LCD ink for states: live, warning, fault; the rest {@link VisorText#LCD_INK_DIM}. */
    private static final int INK_LIVE = 0xFF1D5B2A, INK_WARN = 0xFF7A5A12, INK_FAULT = 0xFF7A1C1C;
    private static final int LCD_LIT = 0xFF8BA2B8, LCD_LIT_LOW = 0xFF7F97AE;
    private static final int BEZEL = 0xFFD2D0CC, BEZEL_SPECK = 0xFFB9B6B1, BEZEL_DARK = 0xFF6C6964;

    private static final Lever[] LEVERS = {Lever.MAIN, Lever.LINE, Lever.MV, Lever.LV};
    private static final String[] LEVER_KEYS = {"powerkit.panel.lever_main", "powerkit.panel.lever_line",
            "powerkit.panel.lever_120", "powerkit.panel.lever_12"};

    /** What the kit is doing, worst first: the header colour, the tag, the footer lamp and line. */
    private enum Overall { TRIPPED, OFF, OVERVOLT, OVERLOAD, HOT, HIGH_INTAKE, NO_INPUT, BROWNOUT, SHEDDING, LIVE }

    private final BlockPos pos;
    private final int[] shown = new int[LEVERS.length], target = new int[LEVERS.length], settle = new int[LEVERS.length];
    private int dragging = -1;
    private int ticks;
    private double intakeShown = Double.NaN, usageShown = Double.NaN, tempShown = Double.NaN;

    public PowerKitPanelScreen(BlockPos pos) {
        super(Lang.component("powerkit.panel.title"));
        this.pos = pos;
    }

    @Nullable
    private PowerKitPanel panel() {
        return minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(pos) instanceof PowerKitPanel p ? p : null;
    }

    private int left() {
        return (width - CreateStyle.BG_W) / 2;
    }

    private int top() {
        return (height - CreateStyle.frameHeight(EXTRA)) / 2;
    }

    private int leverX(int i) {
        // Four levers spread evenly over the card.
        return CARD_X0 + (CARD_X1 - CARD_X0) * (2 * i + 1) / (2 * LEVERS.length) - LEVER_W / 2;
    }

    @Override
    protected void init() {
        PowerKitPanel panel = panel();
        if (panel != null) {
            for (int i = 0; i < LEVERS.length; i++) {
                shown[i] = target[i] = panel.controls().step(LEVERS[i]);
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        PowerKitPanel panel = panel();
        if (panel == null || minecraft.player == null || minecraft.player.distanceToSqr(Vec3.atCenterOf(pos)) > 64.0) {
            onClose();
            return;
        }
        ticks++;
        for (int i = 0; i < LEVERS.length; i++) {
            // One detent toward the target every few ticks; otherwise follow the kit.
            if (shown[i] != target[i]) {
                if (ticks % TICKS_PER_DETENT == 0) {
                    shown[i] += Integer.signum(target[i] - shown[i]);
                    panel.controls().set(LEVERS[i], shown[i]);
                    PacketDistributor.sendToServer(new PowerKitPanelPacket(pos, LEVERS[i].ordinal(), shown[i]));
                    settle[i] = SETTLE_TICKS;
                }
            } else if (settle[i] > 0) {
                settle[i]--;
            } else if (dragging != i) {
                shown[i] = target[i] = panel.controls().step(LEVERS[i]);
            }
        }
    }

    // --- drawing --------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        CreateStyle.frame(g, left(), top(), EXTRA);
    }

    /** No world blur behind this screen: the block being set stays in view (user rule for CIO screens). */
    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        PowerKitPanel panel = panel();
        if (panel == null) {
            return;
        }
        int l = left(), t = top();
        Overall overall = overall(panel);
        CreateStyle.header(g, font, l, t, switch (overall) {
            case OFF -> CreateStyle.Header.GRAY;
            case TRIPPED, OVERVOLT, OVERLOAD, HOT -> CreateStyle.Header.RED;
            case HIGH_INTAKE, NO_INPUT, BROWNOUT, SHEDDING -> CreateStyle.Header.AMBER;
            case LIVE -> CreateStyle.Header.SLATE;
        }, panel.panelTitle(), Lang.component(tagKey(overall)).getString());
        drawDrums(g, panel, l, t);
        drawLcd(g, panel, l, t);
        drawSelectors(g, panel, l, t, mouseX, mouseY);
        drawCard(g, panel, l, t, mouseX, mouseY);
        CreateStyle.footer(g, font, l, t, EXTRA, lampColor(overall), statusLine(panel, overall), mouseX, mouseY);

        Component tip = tooltip(panel, mouseX, mouseY);
        if (tip != null && dragging < 0) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            g.renderTooltip(font, font.split(tip, 200), mouseX, mouseY);
            g.pose().popPose();
        }
    }

    /** Odometers: intake volts, usage in kW, core temperature; the glow line is the busiest rail's load. */
    private void drawDrums(GuiGraphics g, PowerKitPanel panel, int l, int t) {
        CreateStyle.sunken(g, l + DRUMS_X0, t + DRUMS_Y0, l + DRUMS_X1, t + DRUMS_Y1);
        intakeShown = CreateStyle.settle(intakeShown, Math.round(panel.panelIntakeVolts()), 0.12f, 1);
        usageShown = CreateStyle.settle(usageShown, Math.round(panel.getTotalUsageWatts() / 100.0) / 10.0, 0.12f, 0.1);
        tempShown = CreateStyle.settle(tempShown, Math.round(panel.getTemperatureC()), 0.12f, 1);
        drumCaption(g, l + INTAKE_DRUMS_X, CreateStyle.drumsWidth(4, 0), "powerkit.panel.drum.intake", t);
        drumCaption(g, l + USAGE_DRUMS_X, CreateStyle.drumsWidth(4, 1), "powerkit.panel.drum.usage", t);
        drumCaption(g, l + TEMP_DRUMS_X, CreateStyle.drumsWidth(3, 0), "powerkit.panel.drum.temp", t);
        CreateStyle.digits(g, l + INTAKE_DRUMS_X, t + DRUM_Y, intakeShown, 4, 0);
        CreateStyle.digits(g, l + USAGE_DRUMS_X, t + DRUM_Y, usageShown * 10, 4, 1);
        CreateStyle.digits(g, l + TEMP_DRUMS_X, t + DRUM_Y, tempShown, 3, 0);
        double over = panel.overheatCelsius();
        float temp = panel.getTemperatureC();
        if (temp >= over * 0.55) {
            int tint = temp >= over * 0.8 ? 0x55FF4A3A : 0x45FFB238;
            g.fill(l + TEMP_DRUMS_X - 2, t + DRUM_Y - 2, l + TEMP_DRUMS_X + CreateStyle.drumsWidth(3, 0), t + DRUM_Y + CreateStyle.DRUM_H + 2, tint);
        }
        PowerKitGuard.Band band = panel.guard().band();
        if (band != PowerKitGuard.Band.NORMAL) {
            int tint = band == PowerKitGuard.Band.WARN ? 0x45FFB238 : 0x55FF4A3A;
            g.fill(l + INTAKE_DRUMS_X - 2, t + DRUM_Y - 2, l + INTAKE_DRUMS_X + CreateStyle.drumsWidth(4, 0), t + DRUM_Y + CreateStyle.DRUM_H + 2, tint);
        }
        double busiest = Math.max(panel.getRailLoad(Pool.MV), panel.getRailLoad(Pool.LV));
        CreateStyle.glowLine(g, l + DRUMS_X0 + 5, l + DRUMS_X1 - 5, t + GLOW_Y, panel.isSwitchedOff() ? 0 : busiest);
    }

    private void drumCaption(GuiGraphics g, int x, int w, String key, int t) {
        CreateStyle.fitCentered(g, font, Lang.component(key).getString(), x + w / 2.0, t + DRUMS_Y0 + 3, w + 8, CreateStyle.CAPTION, false);
    }

    /** The six face-plate readouts on an RTI-style LCD, states in their colours. */
    private void drawLcd(GuiGraphics g, PowerKitPanel panel, int l, int t) {
        int x0 = l + LCD_X0, y0 = t + LCD_Y0, x1 = l + LCD_X1, y1 = t + LCD_Y1;
        g.fill(x0, y0, x1, y1, BEZEL_DARK);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, BEZEL);
        for (int sx = x0 + 2; sx < x1 - 2; sx += 3) {
            g.fill(sx, y0 + 2 + (sx % 2), sx + 1, y0 + 3 + (sx % 2), BEZEL_SPECK);
            g.fill(sx + 1, y1 - 3 - (sx % 2), sx + 2, y1 - 2 - (sx % 2), BEZEL_SPECK);
        }
        for (int[] bolt : new int[][]{{x0 + 2, y0 + 2}, {x1 - 4, y0 + 2}, {x0 + 2, y1 - 4}, {x1 - 4, y1 - 4}}) {
            g.fill(bolt[0], bolt[1], bolt[0] + 2, bolt[1] + 2, BEZEL_DARK);
        }
        int ix0 = x0 + 5, iy0 = y0 + 5, ix1 = x1 - 5, iy1 = y1 - 5;
        g.fill(ix0 - 1, iy0 - 1, ix1 + 1, iy1 + 1, BEZEL_DARK);
        g.fillGradient(ix0, iy0, ix1, iy1, LCD_LIT, LCD_LIT_LOW);

        boolean off = panel.isSwitchedOff();
        double tapVolts = panel.intakeModeVolts(panel.modeIndex());
        String intake = Lang.component("powerkit.panel.volts_value", Math.round(panel.panelIntakeVolts())).getString();
        String offText = Lang.component("common.off_caps").getString();
        boolean at1kv = tapVolts >= 1000.0, at240 = tapVolts >= 240.0 && tapVolts < 1000.0;
        float temp = panel.getTemperatureC();
        double over = panel.overheatCelsius();
        Object[][] rows = {
                {"powerkit.panel.load_120", poolValue(panel, Pool.MV, Lever.MV), poolInk(panel, Pool.MV, Lever.MV)},
                {"powerkit.panel.load_12", poolValue(panel, Pool.LV, Lever.LV), poolInk(panel, Pool.LV, Lever.LV)},
                {"powerkit.panel.tap_1kv", at1kv ? intake : offText, at1kv ? VisorText.LCD_INK : VisorText.LCD_INK_DIM},
                {"powerkit.panel.tap_240", at240 ? intake : offText, at240 ? VisorText.LCD_INK : VisorText.LCD_INK_DIM},
                {"powerkit.panel.usage", off ? offText : Lang.component("unit.watts_value", Math.round(panel.getTotalUsageWatts())).getString(),
                        off ? INK_FAULT : VisorText.LCD_INK},
                {"powerkit.panel.temperature", Lang.component("powerkit.panel.temperature_value", Math.round(temp), (int) Math.round(over)).getString(),
                        temp >= over * 0.8 ? INK_FAULT : temp >= over * 0.55 ? INK_WARN : INK_LIVE},
        };
        for (int i = 0; i < rows.length; i++) {
            int y = iy0 + 3 + i * 10;
            String name = Lang.component((String) rows[i][0]).getString();
            String value = (String) rows[i][1];
            int nameW = Math.min(font.width(name), 60);
            g.pose().pushPose();
            float ns = Math.min(1f, 60f / Math.max(1, font.width(name)));
            g.pose().translate(ix0 + 3, y + (1 - ns) * 4, 0);
            g.pose().scale(ns, ns, 1f);
            VisorText.drawGui(g, font, name, 0, 0, VisorText.LCD_INK_DIM, VisorText.LCD_SHADOW);
            g.pose().popPose();
            int room = ix1 - ix0 - 9 - nameW;
            float vs = Math.min(1f, room / (float) Math.max(1, font.width(value)));
            g.pose().pushPose();
            g.pose().translate(ix1 - 3 - font.width(value) * vs, y + (1 - vs) * 4, 0);
            g.pose().scale(vs, vs, 1f);
            VisorText.drawGui(g, font, value, 0, 0, (int) rows[i][2], VisorText.LCD_SHADOW);
            g.pose().popPose();
        }
    }

    /** Intake tap and Line Outlet voltage, as segmented selectors on a dark panel. */
    private void drawSelectors(GuiGraphics g, PowerKitPanel panel, int l, int t, int mx, int my) {
        CreateStyle.sunken(g, l + SEL_X0, t + SEL_Y0, l + SEL_X1, t + SEL_Y1);
        CreateStyle.fitLeft(g, font, Lang.component("powerkit.intake_tap").getString().toUpperCase(java.util.Locale.ROOT),
                l + SEL_X0 + 4, t + SEL_Y0 + 3, SEL_X1 - SEL_X0 - 8, CreateStyle.CAPTION, false);
        int count = panel.intakeModeCount();
        for (int i = 0; i < count; i++) {
            int[] r = segmentRect(l, t, TAP_Y, count, i);
            CreateStyle.segment(g, font, r[0], r[1], r[2], SEG_H, panel.intakeModeDisplay(i), i == panel.modeIndex(),
                    CreateStyle.in(mx, my, r[0], r[1], r[2], SEG_H));
        }
        CreateStyle.fitLeft(g, font, Lang.component("powerkit.panel.line_outlet").getString().toUpperCase(java.util.Locale.ROOT),
                l + SEL_X0 + 4, t + LINE_Y - 10, SEL_X1 - SEL_X0 - 8, CreateStyle.CAPTION, false);
        int lineCount = panel.lineVoltsCount();
        if (lineCount == 0) {
            CreateStyle.fitLeft(g, font, Lang.component("powerkit.panel.no_line_outlet").getString(), l + SEL_X0 + 4, t + LINE_Y + 3,
                    SEL_X1 - SEL_X0 - 8, CreateStyle.DIM, false);
            return;
        }
        for (int i = 0; i < lineCount; i++) {
            int[] r = segmentRect(l, t, LINE_Y, lineCount, i);
            CreateStyle.segment(g, font, r[0], r[1], r[2], SEG_H, PowerKitLabels.volts(panel.lineVoltsAt(i)), i == panel.lineVoltsIndex(),
                    CreateStyle.in(mx, my, r[0], r[1], r[2], SEG_H));
        }
        String watts = Lang.component("unit.watts_value", Math.round(panel.getLineFeedWatts())).getString();
        CreateStyle.fitRight(g, font, watts, l + SEL_X1 - 4, t + LINE_Y + SEG_H + 4, SEL_X1 - SEL_X0 - 8, CreateStyle.BRIGHT, false);
    }

    /** {x, y, w} of selector cell {@code i} of {@code count} in the row at {@code rowY}. */
    private static int[] segmentRect(int l, int t, int rowY, int count, int i) {
        int x0 = l + SEL_X0 + 4, room = SEL_X1 - SEL_X0 - 8;
        int w = room / Math.max(1, count);
        return new int[]{x0 + i * w, t + rowY, i == count - 1 ? room - i * w : w - 1};
    }

    /** The four power levers on a schedule card. */
    private void drawLevers(GuiGraphics g, int l, int t, int mx, int my) {
        for (int i = 0; i < LEVERS.length; i++) {
            int x = l + leverX(i), y = t + LEVER_Y, cx = x + LEVER_W / 2;
            CreateStyle.fitCentered(g, font, Lang.component(LEVER_KEYS[i]).getString(), cx, t + LEVER_LABEL_Y, 44, CreateStyle.TEXT_DARK, false);
            g.fill(cx - 2, y, cx + 2, y + LEVER_H, 0xFF1E1E20);
            g.fill(cx - 1, y + 1, cx + 1, y + LEVER_H - 1, 0xFF46454C);
            for (int s = 0; s <= PowerKitControls.OFF_STEP; s++) {
                int dy = detentY(y, s);
                int tick = s == PowerKitControls.OFF_STEP ? 0xFF9E4A40 : 0xFF8A8A8E;
                g.fill(x + 1, dy, x + 5, dy + 1, tick);
                g.fill(x + LEVER_W - 5, dy, x + LEVER_W - 1, dy + 1, tick);
            }
            int step = shown[i];
            boolean hover = dragging == i || CreateStyle.in(mx, my, x, y - 2, LEVER_W, LEVER_H + 4);
            int knob = step == PowerKitControls.OFF_STEP ? 0xFFB03030 : step == 0 ? 0xFF3FA34D : 0xFFC08A2E;
            int ky = detentY(y, step);
            g.fill(x + 2, ky - KNOB_H / 2 - 1, x + LEVER_W - 2, ky + KNOB_H / 2 + 1, hover ? 0xFFFFFFFF : 0xFF1E1E20);
            g.fill(x + 3, ky - KNOB_H / 2, x + LEVER_W - 3, ky + KNOB_H / 2, knob);
            g.fill(x + 3, ky - KNOB_H / 2, x + LEVER_W - 3, ky - KNOB_H / 2 + 1, 0x60FFFFFF);
            String value = step == PowerKitControls.OFF_STEP ? Lang.component("common.off_caps").getString()
                    : Lang.component("unit.percent_value", Math.round(PowerKitControls.powerAtStep(step) * 100)).getString();
            CreateStyle.fitCentered(g, font, value, cx, y + LEVER_H + 3, 44,
                    step == PowerKitControls.OFF_STEP ? 0xFF9E3A30 : CreateStyle.TEXT_DARK, false);
        }
    }

    // --- the tabbed card -----------------------------------------------------------------

    private static final IndustrialControls.Setting[] RELAY = {
            IndustrialControls.Setting.OV, IndustrialControls.Setting.UV,
            IndustrialControls.Setting.OC, IndustrialControls.Setting.OT};
    private static final IndustrialControls.Setting[] MODES = {
            IndustrialControls.Setting.AUTO_TAP, IndustrialControls.Setting.SHED, IndustrialControls.Setting.DERATE};
    private static final int ROW_A = 157, ROW_B = 175, ROW_C = 195, ROW_D = 207, KEY_H = 14;
    private static final int RESET_X = 176, RESET_W = 53;
    private static final int LAMP_SLOT = 42;
    private static final String[] LAMP_KEYS = {"trip", "overvolt", "tap", "fan", "line"};
    private static final int METER_ROW = 158, METER_PITCH = 11, METER_RESET_Y = 213, LOG_X = 130, LOG_ROWS = 6;

    private static int relayX(int i) {
        return 54 + i * 30;
    }

    private static int modeX(int i) {
        return 22 + i * 70;
    }

    private static int modeW(int i) {
        return i == MODES.length - 1 ? 67 : 66;
    }

    /** The schedule card with its folder tabs, then whichever tab is in front. */
    private void drawCard(GuiGraphics g, PowerKitPanel panel, int l, int t, int mx, int my) {
        CreateStyle.card(g, l + CARD_X0, t + CARD_Y0, CARD_X1 - CARD_X0, CARD_Y1 - CARD_Y0);
        String[] labels = new String[TAB_KEYS.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Lang.component(TAB_KEYS[i]).getString();
        }
        CreateStyle.tabs(g, font, l + TAB_X, t + TAB_Y, TAB_W, TAB_H, labels, tab, mx, my);
        switch (tab) {
            case 1 -> drawProtection(g, panel, l, t, mx, my);
            case 2 -> drawMeter(g, panel, l, t, mx, my);
            default -> drawLevers(g, l, t, mx, my);
        }
    }

    /** Relay elements + RESET, the three modes, five lamps, the last two log entries. */
    private void drawProtection(GuiGraphics g, PowerKitPanel panel, int l, int t, int mx, int my) {
        IndustrialControls ic = panel.industrial();
        CreateStyle.fitLeft(g, font, Lang.component("powerkit.panel.relay").getString(), l + 22, t + ROW_A + 3, 30,
                CreateStyle.TEXT_DARK, false);
        for (int i = 0; i < RELAY.length; i++) {
            int x = l + relayX(i), y = t + ROW_A;
            CreateStyle.key(g, font, x, y, 28, KEY_H, settingLabel(RELAY[i]), ic.on(RELAY[i]),
                    CreateStyle.in(mx, my, x, y, 28, KEY_H), 0);
        }
        int rx = l + RESET_X, ry = t + ROW_A;
        boolean resettable = ic.tripped() || ic.lineTripped();
        CreateStyle.key(g, font, rx, ry, RESET_W, KEY_H, Lang.component("powerkit.panel.reset").getString(), false,
                CreateStyle.in(mx, my, rx, ry, RESET_W, KEY_H), 12);
        CreateStyle.lamp(g, rx + 4, ry + 4, 5, CreateStyle.LAMP_RED, resettable);
        for (int i = 0; i < MODES.length; i++) {
            int x = l + modeX(i), y = t + ROW_B;
            CreateStyle.key(g, font, x, y, modeW(i), KEY_H, settingLabel(MODES[i]), ic.on(MODES[i]),
                    CreateStyle.in(mx, my, x, y, modeW(i), KEY_H), 12);
            CreateStyle.lamp(g, x + 4, y + 4, 5, CreateStyle.LAMP_GREEN, ic.on(MODES[i]));
        }
        for (int i = 0; i < LAMP_KEYS.length; i++) {
            int x = l + 22 + i * LAMP_SLOT, y = t + ROW_C;
            int[] lamp = lampState(panel, i);
            CreateStyle.lamp(g, x, y + 1, 6, lamp[0], lamp[1] == 1);
            CreateStyle.fitLeft(g, font, Lang.component("powerkit.panel.lamp." + LAMP_KEYS[i]).getString(), x + 9, y, LAMP_SLOT - 11,
                    CreateStyle.TEXT_DARK, false);
        }
        java.util.List<IndustrialControls.Event> log = ic.log();
        for (int i = 0; i < 2; i++) {
            String line = i < log.size() ? eventText(log.get(i))
                    : i == 0 ? Lang.component("powerkit.panel.log_empty").getString() : "";
            CreateStyle.fitLeft(g, font, line, l + 22, t + ROW_D + i * 10, CARD_X1 - CARD_X0 - 8,
                    i == 0 ? CreateStyle.TEXT_DARK : 0xFF7A7A7E, false);
        }
    }

    /** {colour, lit} of lamp {@code i}: TRIP, OVERVOLT, TAP mismatch, FAN wanted, LINE breaker / shed. */
    private static int[] lampState(PowerKitPanel panel, int i) {
        IndustrialControls ic = panel.industrial();
        PowerKitGuard.Band band = panel.guard().band();
        return switch (i) {
            case 0 -> new int[]{CreateStyle.LAMP_RED, ic.tripped() ? 1 : 0};
            case 1 -> new int[]{band == PowerKitGuard.Band.WARN ? CreateStyle.LAMP_AMBER : CreateStyle.LAMP_RED,
                    band != PowerKitGuard.Band.NORMAL ? 1 : 0};
            case 2 -> new int[]{CreateStyle.LAMP_AMBER, ic.mismatch() ? 1 : 0};
            case 3 -> new int[]{CreateStyle.LAMP_AMBER, panel.getTemperatureC() >= panel.overheatCelsius() * 0.55 ? 1 : 0};
            default -> new int[]{ic.lineTripped() ? CreateStyle.LAMP_RED : CreateStyle.LAMP_AMBER,
                    ic.lineTripped() || ic.shedLine() || ic.shedMv() ? 1 : 0};
        };
    }

    /** Energy per outlet set and peak demand on the left, the trip log on the right. */
    private void drawMeter(GuiGraphics g, PowerKitPanel panel, int l, int t, int mx, int my) {
        IndustrialControls ic = panel.industrial();
        String[] names = {"powerkit.panel.meter.intake", "powerkit.panel.meter.mv", "powerkit.panel.meter.lv",
                "powerkit.panel.meter.line", "powerkit.panel.meter.peak"};
        String[] values = {kwh(ic.whIntake()), kwh(ic.whMv()), kwh(ic.whLv()), kwh(ic.whLine()),
                Lang.component("powerkit.panel.kw_value", String.format(java.util.Locale.ROOT, "%.1f", ic.peakWatts() / 1000.0)).getString()};
        for (int i = 0; i < names.length; i++) {
            int y = t + METER_ROW + i * METER_PITCH;
            CreateStyle.fitLeft(g, font, Lang.component(names[i]).getString(), l + 22, y, 50, CreateStyle.TEXT_DARK, false);
            CreateStyle.fitRight(g, font, values[i], l + 124, y, 52, CreateStyle.TEXT_DARK, false);
        }
        int kx = l + 22, ky = t + METER_RESET_Y;
        CreateStyle.key(g, font, kx, ky, 102, 13, Lang.component("powerkit.panel.meter.reset").getString(), false,
                CreateStyle.in(mx, my, kx, ky, 102, 13), 0);
        g.fill(l + LOG_X - 3, t + METER_ROW - 1, l + LOG_X - 2, t + CARD_Y1 - 4, 0xFFA8A6A2);
        CreateStyle.fitLeft(g, font, Lang.component("powerkit.panel.log").getString(), l + LOG_X, t + METER_ROW, 99,
                CreateStyle.TEXT_DARK, false);
        java.util.List<IndustrialControls.Event> log = ic.log();
        if (log.isEmpty()) {
            CreateStyle.fitLeft(g, font, Lang.component("powerkit.panel.log_empty").getString(), l + LOG_X, t + METER_ROW + 11, 99,
                    0xFF7A7A7E, false);
        }
        for (int i = 0; i < Math.min(LOG_ROWS, log.size()); i++) {
            IndustrialControls.Event e = log.get(i);
            int ink = e.cause().isTrip() || e.cause() == IndustrialControls.Cause.LINE_BREAKER ? 0xFF9E3A30 : CreateStyle.TEXT_DARK;
            CreateStyle.fitLeft(g, font, eventText(e), l + LOG_X, t + METER_ROW + 11 + i * 10, 99, ink, false);
        }
    }

    private static String kwh(double wh) {
        double kwh = wh / 1000.0;
        String n = kwh >= 100 ? String.format(java.util.Locale.ROOT, "%.0f", kwh) : String.format(java.util.Locale.ROOT, "%.2f", kwh);
        return Lang.component("powerkit.panel.kwh_value", n).getString();
    }

    private static String settingLabel(IndustrialControls.Setting setting) {
        return Lang.component("powerkit.panel.setting." + setting.key()).getString();
    }

    /** "3m Overvoltage 412 V": age, what, the value. */
    private String eventText(IndustrialControls.Event e) {
        long now = minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : e.time();
        return Lang.component("powerkit.panel.log_entry", age(now - e.time()),
                Lang.component("powerkit.cause." + e.cause().key()), eventValue(e)).getString();
    }

    private static String age(long ticks) {
        long s = Math.max(0, ticks / 20);
        return s < 60 ? Lang.component("powerkit.panel.age_seconds", s).getString()
                : s < 3600 ? Lang.component("powerkit.panel.age_minutes", s / 60).getString()
                : Lang.component("powerkit.panel.age_hours", s / 3600).getString();
    }

    private static String eventValue(IndustrialControls.Event e) {
        float v = e.value();
        return switch (e.cause()) {
            case OVERVOLTAGE, UNDERVOLTAGE, AUTO_TAP -> PowerKitLabels.volts(v);
            case OVERLOAD, SHED_LINE, SHED_120, RESTORED_LINE, RESTORED_120 ->
                    Lang.component("powerkit.panel.kw_value", String.format(java.util.Locale.ROOT, "%.1f", v / 1000.0)).getString();
            case OVERHEAT, DERATE -> Lang.component("powerkit.panel.celsius_value", Math.round(v)).getString();
            case LINE_BREAKER -> Lang.component("powerkit.panel.amps_value", Math.round(v)).getString();
            default -> "";
        };
    }

    @Nullable
    private Component cardTooltip(PowerKitPanel panel, int l, int t, int mx, int my) {
        int tabAt = CreateStyle.tabAt(l + TAB_X, t + TAB_Y, TAB_W, TAB_H, TAB_KEYS.length, mx, my);
        if (tabAt >= 0) {
            return Lang.component(TAB_KEYS[tabAt] + "_tooltip");
        }
        if (tab == 0) {
            for (int i = 0; i < LEVERS.length; i++) {
                if (CreateStyle.in(mx, my, l + leverX(i) - 8, t + LEVER_LABEL_Y - 2, LEVER_W + 16, CARD_Y1 - LEVER_LABEL_Y)) {
                    return Lang.component("powerkit.panel.lever_tooltip");
                }
            }
            return null;
        }
        if (tab == 1) {
            for (int i = 0; i < RELAY.length; i++) {
                if (CreateStyle.in(mx, my, l + relayX(i), t + ROW_A, 28, KEY_H)) {
                    return settingTooltip(RELAY[i]);
                }
            }
            if (CreateStyle.in(mx, my, l + RESET_X, t + ROW_A, RESET_W, KEY_H)) {
                return Lang.component("powerkit.panel.reset_tooltip");
            }
            for (int i = 0; i < MODES.length; i++) {
                if (CreateStyle.in(mx, my, l + modeX(i), t + ROW_B, modeW(i), KEY_H)) {
                    return settingTooltip(MODES[i]);
                }
            }
            for (int i = 0; i < LAMP_KEYS.length; i++) {
                if (CreateStyle.in(mx, my, l + 20 + i * LAMP_SLOT, t + ROW_C - 2, LAMP_SLOT, 11)) {
                    return Lang.component("powerkit.panel.lamp." + LAMP_KEYS[i] + "_tooltip",
                            (int) Math.round(IndustrialControls.LINE_AMPS));
                }
            }
            if (CreateStyle.in(mx, my, l + CARD_X0, t + ROW_D, CARD_X1 - CARD_X0, 20)) {
                return Lang.component("powerkit.panel.log_tooltip");
            }
            return null;
        }
        if (CreateStyle.in(mx, my, l + 22, t + METER_RESET_Y, 102, 13)) {
            return Lang.component("powerkit.panel.meter.reset_tooltip");
        }
        if (CreateStyle.in(mx, my, l + 20, t + METER_ROW - 1, 106, METER_PITCH * 5)) {
            long since = panel.industrial().meterSince();
            long now = minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : since;
            return Lang.component("powerkit.panel.meter_tooltip", since < 0 ? "-" : age(now - since));
        }
        if (CreateStyle.in(mx, my, l + LOG_X - 2, t + METER_ROW - 1, CARD_X1 - LOG_X, CARD_Y1 - METER_ROW)) {
            return Lang.component("powerkit.panel.log_tooltip");
        }
        return null;
    }

    private static Component settingTooltip(IndustrialControls.Setting setting) {
        return Lang.component("powerkit.panel.setting." + setting.key() + "_tooltip",
                Math.round(IndustrialControls.OV_PICKUP * 100), Math.round(IndustrialControls.UV_PICKUP * 100),
                Math.round(IndustrialControls.OT_PICKUP * 100));
    }

    /** Clicks on the PROTECTION / METER tabs. */
    private boolean cardClicked(PowerKitPanel panel, int l, int t, double mx, double my) {
        IndustrialControls ic = panel.industrial();
        if (tab == 1) {
            IndustrialControls.Setting hit = null;
            for (int i = 0; i < RELAY.length; i++) {
                if (CreateStyle.in(mx, my, l + relayX(i), t + ROW_A, 28, KEY_H)) {
                    hit = RELAY[i];
                }
            }
            for (int i = 0; i < MODES.length; i++) {
                if (CreateStyle.in(mx, my, l + modeX(i), t + ROW_B, modeW(i), KEY_H)) {
                    hit = MODES[i];
                }
            }
            if (hit != null) {
                boolean on = !ic.on(hit);
                ic.set(hit, on);
                PacketDistributor.sendToServer(new PowerKitPanelPacket(pos, PowerKitPanelPacket.SETTING, hit.ordinal() * 2 + (on ? 1 : 0)));
                click(on ? 1.1f : 0.9f);
                return true;
            }
            if (CreateStyle.in(mx, my, l + RESET_X, t + ROW_A, RESET_W, KEY_H)) {
                PacketDistributor.sendToServer(new PowerKitPanelPacket(pos, PowerKitPanelPacket.RESET, 0));
                click(0.8f);
                return true;
            }
        } else if (tab == 2 && CreateStyle.in(mx, my, l + 22, t + METER_RESET_Y, 102, 13)) {
            PacketDistributor.sendToServer(new PowerKitPanelPacket(pos, PowerKitPanelPacket.METER_RESET, 0));
            click(0.8f);
            return true;
        }
        return false;
    }

    private static int detentY(int leverY, int step) {
        return leverY + KNOB_H / 2 + step * DETENT_SPACING;
    }

    // --- state words ----------------------------------------------------------------

    private static Overall overall(PowerKitPanel panel) {
        if (panel.industrial().tripped()) {
            return Overall.TRIPPED;
        }
        if (panel.isSwitchedOff() || panel.controls().feedPower(Lever.MAIN) <= 0.0) {
            return Overall.OFF;
        }
        PowerKitGuard.Band band = panel.guard().band();
        if (band == PowerKitGuard.Band.UNREGULATED || band == PowerKitGuard.Band.FLASHOVER) {
            return Overall.OVERVOLT;
        }
        if (panel.isRailFaulted(Pool.MV) || panel.isRailFaulted(Pool.LV)) {
            return Overall.OVERLOAD;
        }
        if (panel.getTemperatureC() >= panel.overheatCelsius() * 0.8) {
            return Overall.HOT;
        }
        if (band == PowerKitGuard.Band.WARN) {
            return Overall.HIGH_INTAKE;
        }
        if (panel.panelIntakeVolts() < 1f) {
            return Overall.NO_INPUT;
        }
        for (Lever lever : new Lever[]{Lever.MV, Lever.LV}) {
            Pool pool = lever == Lever.MV ? Pool.MV : Pool.LV;
            if (panel.controls().feedPower(lever) > 0.0 && !panel.sourceRailLive(pool)) {
                return Overall.BROWNOUT;
            }
        }
        if (panel.industrial().shedLine() || panel.industrial().shedMv() || panel.industrial().lineTripped()) {
            return Overall.SHEDDING;
        }
        return Overall.LIVE;
    }

    private static String tagKey(Overall overall) {
        return switch (overall) {
            case TRIPPED -> "powerkit.panel.state_tripped";
            case OFF -> "common.off_caps";
            case OVERVOLT, HIGH_INTAKE -> "powerkit.panel.state_overvolt";
            case SHEDDING -> "powerkit.panel.state_shedding";
            case OVERLOAD -> "powerkit.panel.state_overload";
            case HOT -> "powerkit.panel.state_hot";
            case NO_INPUT -> "powerkit.panel.state_no_input";
            case BROWNOUT -> "powerkit.panel.state_brownout";
            case LIVE -> "powerkit.panel.state_live";
        };
    }

    private static int lampColor(Overall overall) {
        return switch (overall) {
            case OFF -> 0xFF5A5A5A;
            case TRIPPED, OVERVOLT, OVERLOAD, HOT -> CreateStyle.LAMP_RED;
            case HIGH_INTAKE, NO_INPUT, BROWNOUT, SHEDDING -> CreateStyle.LAMP_AMBER;
            case LIVE -> CreateStyle.LAMP_GREEN;
        };
    }

    /** One sentence for the footer: what the kit is doing, or what to fix. */
    private static Component statusLine(PowerKitPanel panel, Overall overall) {
        double tapVolts = panel.intakeModeVolts(panel.modeIndex());
        String tap = PowerKitLabels.volts(tapVolts);
        long intake = Math.round(panel.guard().ratio() * tapVolts);
        return switch (overall) {
            case TRIPPED -> Lang.component("powerkit.panel.status.tripped",
                    Lang.component("powerkit.cause." + panel.industrial().tripCause().key()));
            case OVERVOLT -> Lang.component("powerkit.panel.status.overvolt", intake, tap);
            case HIGH_INTAKE -> Lang.component("powerkit.panel.status.high_intake", intake, tap);
            case SHEDDING -> Lang.component(panel.industrial().lineTripped() ? "powerkit.panel.status.line_breaker"
                    : panel.industrial().shedMv() ? "powerkit.panel.status.shedding_120" : "powerkit.panel.status.shedding_line");
            case OFF -> Lang.component("powerkit.panel.status.off");
            case OVERLOAD -> Lang.component("powerkit.panel.status.overload",
                    Lang.component(panel.isRailFaulted(Pool.MV) ? "powerkit.panel.lever_120" : "powerkit.panel.lever_12"));
            case HOT -> Lang.component("powerkit.panel.status.hot", Math.round(panel.getTemperatureC()), (int) Math.round(panel.overheatCelsius()));
            case NO_INPUT -> Lang.component("powerkit.panel.status.no_input");
            case BROWNOUT -> Lang.component("powerkit.panel.status.brownout", Math.round(panel.panelIntakeVolts()));
            case LIVE -> Lang.component("powerkit.panel.status.live", Math.round(panel.panelIntakeVolts()), Math.round(panel.getTotalUsageWatts()));
        };
    }

    /** Pool load as a percentage plus its state word. */
    private static String poolValue(PowerKitPanel panel, Pool pool, Lever feed) {
        return Lang.component("unit.percent_value", PowerKitReadout.percent(panel.getRailLoad(pool))).getString() + " "
                + Lang.component(poolStateKey(panel, pool, feed)).getString();
    }

    private static int poolInk(PowerKitPanel panel, Pool pool, Lever feed) {
        return switch (poolStateKey(panel, pool, feed)) {
            case "powerkit.panel.state_live" -> INK_LIVE;
            case "powerkit.panel.state_overload" -> INK_FAULT;
            case "common.off_caps", "powerkit.panel.state_no_input" -> VisorText.LCD_INK_DIM;
            default -> INK_WARN;
        };
    }

    private static String poolStateKey(PowerKitPanel panel, Pool pool, Lever feed) {
        if (panel.isSwitchedOff() || panel.controls().feedPower(feed) <= 0.0) {
            return "common.off_caps";
        }
        if (panel.isRailFaulted(pool)) {
            return "powerkit.panel.state_overload";
        }
        if (panel.sourceRailLive(pool)) {
            return "powerkit.panel.state_live";
        }
        return panel.panelIntakeVolts() < 1f ? "powerkit.panel.state_no_input" : "powerkit.panel.state_brownout";
    }

    @Nullable
    private Component tooltip(PowerKitPanel panel, int mx, int my) {
        int l = left(), t = top();
        if (CreateStyle.in(mx, my, l + INTAKE_DRUMS_X - 2, t + DRUMS_Y0, CreateStyle.drumsWidth(4, 0) + 4, DRUM_Y + CreateStyle.DRUM_H - DRUMS_Y0 + 2)) {
            return Lang.component("powerkit.panel.drum.intake_tooltip");
        }
        if (CreateStyle.in(mx, my, l + USAGE_DRUMS_X - 2, t + DRUMS_Y0, CreateStyle.drumsWidth(4, 1) + 4, DRUM_Y + CreateStyle.DRUM_H - DRUMS_Y0 + 2)) {
            return Lang.component("powerkit.panel.drum.usage_tooltip");
        }
        if (CreateStyle.in(mx, my, l + TEMP_DRUMS_X - 2, t + DRUMS_Y0, CreateStyle.drumsWidth(3, 0) + 4, DRUM_Y + CreateStyle.DRUM_H - DRUMS_Y0 + 2)) {
            return Lang.component("powerkit.panel.drum.temp_tooltip", (int) Math.round(panel.overheatCelsius()));
        }
        if (CreateStyle.in(mx, my, l + DRUMS_X0, t + GLOW_Y - 2, DRUMS_X1 - DRUMS_X0, 6)) {
            return Lang.component("powerkit.panel.glow_tooltip");
        }
        if (CreateStyle.in(mx, my, l + LCD_X0, t + LCD_Y0, LCD_X1 - LCD_X0, LCD_Y1 - LCD_Y0)) {
            return Lang.component("powerkit.panel.readouts_tooltip");
        }
        if (CreateStyle.in(mx, my, l + SEL_X0, t + TAP_Y - 12, SEL_X1 - SEL_X0, SEG_H + 12)) {
            return Lang.component("powerkit.panel.intake_tooltip");
        }
        if (CreateStyle.in(mx, my, l + SEL_X0, t + LINE_Y - 12, SEL_X1 - SEL_X0, SEG_H + 24)) {
            return Lang.component("powerkit.panel.line_volts_tooltip");
        }
        Component cardTip = cardTooltip(panel, l, t, mx, my);
        if (cardTip != null) {
            return cardTip;
        }
        if (CreateStyle.overSlot(mx, my, l, t, EXTRA)) {
            return statusLine(panel, overall(panel));
        }
        if (CreateStyle.overDone(mx, my, l, t, EXTRA)) {
            return Lang.component("powerkit.panel.done");
        }
        return null;
    }

    // --- input ------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        PowerKitPanel panel = panel();
        if (button != 0 || panel == null) {
            return super.mouseClicked(mx, my, button);
        }
        int l = left(), t = top();
        int clickedTab = CreateStyle.tabAt(l + TAB_X, t + TAB_Y, TAB_W, TAB_H, TAB_KEYS.length, mx, my);
        if (clickedTab >= 0) {
            if (clickedTab != tab) {
                tab = clickedTab;
                click(1.2f);
            }
            return true;
        }
        if (tab == 0) {
            for (int i = 0; i < LEVERS.length; i++) {
                if (CreateStyle.in(mx, my, l + leverX(i), t + LEVER_Y - 4, LEVER_W, LEVER_H + 8)) {
                    dragging = i;
                    aim(i, my);
                    return true;
                }
            }
        } else if (cardClicked(panel, l, t, mx, my)) {
            return true;
        }
        int count = panel.intakeModeCount();
        for (int i = 0; i < count; i++) {
            int[] r = segmentRect(l, t, TAP_Y, count, i);
            if (CreateStyle.in(mx, my, r[0], r[1], r[2], SEG_H)) {
                if (i != panel.modeIndex()) {
                    PacketDistributor.sendToServer(new PowerKitPanelPacket(pos, PowerKitPanelPacket.INTAKE, i));
                    click(1f);
                }
                return true;
            }
        }
        int lineCount = panel.lineVoltsCount();
        for (int i = 0; i < lineCount; i++) {
            int[] r = segmentRect(l, t, LINE_Y, lineCount, i);
            if (CreateStyle.in(mx, my, r[0], r[1], r[2], SEG_H)) {
                if (i != panel.lineVoltsIndex()) {
                    PacketDistributor.sendToServer(new PowerKitPanelPacket(pos, PowerKitPanelPacket.LINE_VOLTS, i));
                    click(1.1f);
                }
                return true;
            }
        }
        if (CreateStyle.overDone(mx, my, l, t, EXTRA)) {
            click(1f);
            onClose();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (dragging >= 0) {
            aim(dragging, my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = -1;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        int l = left(), t = top();
        for (int i = 0; i < LEVERS.length && tab == 0; i++) {
            if (scrollY != 0 && CreateStyle.in(mx, my, l + leverX(i) - 8, t + LEVER_LABEL_Y - 2, LEVER_W + 16, CARD_Y1 - LEVER_LABEL_Y)) {
                target[i] = Mth.clamp(target[i] - (int) Math.signum(scrollY), 0, PowerKitControls.OFF_STEP);
                return true;
            }
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    /** Points lever {@code i} at the detent nearest the mouse; it travels there a detent at a time. */
    private void aim(int i, double my) {
        target[i] = Mth.clamp((int) Math.round((my - top() - LEVER_Y - KNOB_H / 2.0) / DETENT_SPACING), 0, PowerKitControls.OFF_STEP);
    }

    private void click(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4f));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
