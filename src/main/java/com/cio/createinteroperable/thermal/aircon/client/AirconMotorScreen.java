package com.cio.createinteroperable.thermal.aircon.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.client.VisorText;
import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.thermal.aircon.AirconLine;
import com.cio.createinteroperable.thermal.aircon.AirconMotorBottomInfo;
import com.cio.createinteroperable.thermal.aircon.AirconMotorSettingsPacket;
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;
import com.cio.createinteroperable.thermal.aircon.DuctHeaterCore;

/**
 * The HVAC line's control panel (opened from any of its motors or Heating Inverters; it always shows the lead motor)
 * in CIO's Create style (the {@code cio-create-style-ui} skill), drawn entirely through {@link CreateStyle}.
 *
 * <ul>
 *   <li><b>Header</b>: the unit's name by tier ({@link AirconMotorUnit#title()}: Air Conditioner, then Basic,
 *   Domestic, Commercial, Premium HVAC Unit with motors / inverters) and the state as the tag. Colour: slate cooling
 *   or idle, red heating hard or a fault, green under a wall thermostat, amber waiting or struggling, grey off.</li>
 *   <li><b>Readouts</b>: room and outside temperature and the draw in kW, over the load's glow line. Odometer drums
 *   up to Domestic; from Commercial on, the green LED digits of the Industrial Power Kit.</li>
 *   <li><b>LCD</b>: state, mode, set temperature, cooling or heating achieved, line volts against the rated supply,
 *   the line's make-up.</li>
 *   <li><b>LCD</b> (cont.): the duct heaters fed by the motor and fed on their own pins ("usable / all").</li>
 *   <li><b>Supply panel</b>: the 120 / 240 / 480 V / 1 kV (Premium) / 3 kV (Commercial) selector, OK / FAULT lamps,
 *   the °C / °F selector, DUCT HEATERS OFF / ON.</li>
 *   <li><b>Mode strip</b>: AUTO / COOL / HEAT (HEAT needs Reversing Valves or duct heaters) and AIR OUT: which end of
 *   the line the conditioned air leaves (left or right, seen facing the fans).</li>
 *   <li><b>Control card</b>: the SET TEMP knob and typed window, OFF / ON, the POWER / COOL / HEAT / CHECK lamps.</li>
 *   <li><b>Footer</b>: what the unit is doing or what to fix, the Done tick.</li>
 * </ul>
 */
public class AirconMotorScreen extends Screen {
    /** 40 keeps the frame at 266 px, inside a 1080p window at GUI scale 4 (270 px). */
    /** 40 for the panel, 16 more for the TURBO strip under the control card. */
    private static final int EXTRA = 58;
    /** TURBO OFF / ON and what it is doing, under the control card. */
    private static final int TURBO_Y0 = 231, TURBO_Y1 = 246, TURBO_X = 145, TURBO_W = 41, TURBO_STEP = 42, TURBO_H = 11;

    // Layout, GUI px from the frame's top left.
    private static final int DRUMS_X0 = 18, DRUMS_Y0 = 18, DRUMS_X1 = 233, DRUMS_Y1 = 62;
    private static final int DRUM_Y = 31, ROOM_X = 24, OUT_X = 102, KW_X = 182, GLOW_Y = 56;
    private static final int LCD_X0 = 18, LCD_Y0 = 65, LCD_X1 = 139, LCD_Y1 = 153;
    private static final int SUP_X0 = 143, SUP_Y0 = 65, SUP_X1 = 233, SUP_Y1 = 153;
    private static final int VOLT_X = 147, VOLT_Y = 77, VOLT_W = 14, VOLT_STEP = 17, SEG_H = 14;
    private static final String[] VOLT_LABELS = {"120", "240", "480", "1k", "3k"};
    private static final int OK_X = 149, FAULT_X = 190, OKF_Y = 96;
    private static final int SCALE_X = 147, SCALE_Y = 113, SCALE_W = 40, SCALE_STEP = 42, SCALE_H = 12;
    /** DUCT HEATERS OFF / ON. */
    private static final int AUX_X = 147, AUX_Y = 138, AUX_W = 40, AUX_STEP = 42, AUX_H = 12;
    // The LCD rows of the duct heaters (6th and 7th).
    private static final int LCD_ROW_H = 10, HEATER_ROW = 5;
    // The mode strip.
    private static final int STRIP_X0 = 18, STRIP_Y0 = 157, STRIP_X1 = 233, STRIP_Y1 = 182;
    private static final int MODE_X = 22, MODE_Y = 166, MODE_W = 32, MODE_STEP = 33;
    private static final int OUT_SEL_X = 133, OUT_SEL_W = 47, OUT_SEL_STEP = 48;
    // The control card.
    private static final int CARD_X0 = 18, CARD_Y0 = 185, CARD_X1 = 233, CARD_Y1 = 228;
    private static final int KNOB_X = 38, KNOB_Y = 202, KNOB_R = 11;
    private static final int WIN_X0 = 58, WIN_X1 = 92, WIN_Y0 = 189, WIN_Y1 = 201;
    private static final int STEP_Y = 203, STEP_W = 16, MINUS_X = 58, PLUS_X = 76;
    private static final int POWER_X = 102, TOGGLE_Y = 195, TOGGLE_W = 40, TOGGLE_H = 14;
    private static final int LAMPS_X = 152, LAMPS_Y = 189, LAMP_STEP = 9;
    private static final float SWEEP = 270f;

    private static final int INK = VisorText.LCD_INK, INK_DIM = VisorText.LCD_INK_DIM, SHADOW = VisorText.LCD_SHADOW;
    private static final int LAMP_GREY = 0xFF5A5A5A;

    private final BlockPos pos;
    private boolean on;
    private AirconMotorUnit.Mode mode = AirconMotorUnit.Mode.AUTO;
    private boolean supplyEast;
    private boolean auxEnabled = true;
    private boolean turbo;
    /** The set temperature in C (float, so whole steps in F survive); the knob and field work in the shown scale. */
    private float setpointC;
    private boolean fahrenheit;
    private int voltageIndex;
    private EditBox setBox;
    private boolean updatingBox;
    private boolean dirty;
    private long followAfter;
    private boolean dragging;
    /** Readings eased towards the synced ones, so the drums roll (or the digits count). */
    private double roomShown = Double.NaN, outShown, kwShown;

    AirconMotorScreen(BlockPos pos) {
        super(Component.translatable("createinteroperable.aircon_power_setting"));
        this.pos = pos;
    }

    @Nullable
    private AirconMotorUnit unit() {
        BlockEntity be = minecraft != null && minecraft.level != null ? minecraft.level.getBlockEntity(pos) : null;
        return be instanceof AirconMotorBottomInfo info ? info.unit() : null;
    }

    @Override
    protected void init() {
        AirconMotorUnit unit = unit();
        if (unit != null) {
            follow(unit);
        }
        setBox = new EditBox(font, left() + WIN_X0 + 4, top() + WIN_Y0 + 3, 20, 9, Lang.component("aircon.ui.dial"));
        setBox.setBordered(false);
        setBox.setMaxLength(3);
        setBox.setTextColor(CreateStyle.BRIGHT);
        setBox.setFilter(s -> s.matches("-?\\d{0,3}"));
        setBox.setValue(String.valueOf(shown()));
        setBox.setResponder(this::typed);
        addRenderableWidget(setBox);
    }

    private void typed(String text) {
        if (updatingBox) {
            return;
        }
        try {
            int v = Integer.parseInt(text);
            if (v >= minShown() && v <= maxShown() && v != shown()) {
                setpointC = fromShown(v);
                changed();
            }
        } catch (NumberFormatException ignored) {
            // "-" or empty while typing
        }
    }

    private void showSetpoint() {
        if (setBox != null && !setBox.isFocused() && !setBox.getValue().equals(String.valueOf(shown()))) {
            updatingBox = true;
            setBox.setValue(String.valueOf(shown()));
            updatingBox = false;
        }
    }

    private int shown() {
        return Math.round(fahrenheit ? AirconMotorUnit.toFahrenheit(setpointC) : setpointC);
    }

    private float fromShown(int value) {
        return fahrenheit ? AirconMotorUnit.toCelsius(value) : value;
    }

    private int minShown() {
        return Math.round(fahrenheit ? AirconMotorUnit.toFahrenheit(AirconMotorUnit.MIN_SETPOINT_C) : AirconMotorUnit.MIN_SETPOINT_C);
    }

    private int maxShown() {
        return Math.round(fahrenheit ? AirconMotorUnit.toFahrenheit(AirconMotorUnit.MAX_SETPOINT_C) : AirconMotorUnit.MAX_SETPOINT_C);
    }

    private String symbol() {
        return fahrenheit ? "°F" : "°C";
    }

    private void follow(AirconMotorUnit unit) {
        on = unit.isOn();
        mode = unit.getMode();
        supplyEast = unit.isSupplyEast();
        auxEnabled = unit.isAuxEnabled();
        turbo = unit.isTurbo();
        setpointC = unit.getSetpointC();
        fahrenheit = unit.isFahrenheit();
        voltageIndex = unit.getVoltageIndex();
    }

    private void changed() {
        dirty = true;
        followAfter = Util.getMillis() + 1500;
    }

    private int left() {
        return (width - CreateStyle.BG_W) / 2;
    }

    private int top() {
        return (height - CreateStyle.frameHeight(EXTRA)) / 2;
    }

    private boolean overKnob(double mx, double my) {
        double dx = mx - (left() + KNOB_X), dy = my - (top() + KNOB_Y);
        return dx * dx + dy * dy <= (KNOB_R + 2) * (KNOB_R + 2);
    }

    private boolean in(double mx, double my, int x, int y, int w, int h) {
        return CreateStyle.in(mx, my, left() + x, top() + y, w, h);
    }

    // --- drawing --------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        CreateStyle.frame(g, left(), top(), EXTRA);
    }

    /** No world blur: the box stays in view (user rule for CIO screens). */
    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        AirconMotorUnit unit = unit();
        if (unit == null) {
            onClose();
            return;
        }
        if (!dirty && !dragging && (setBox == null || !setBox.isFocused()) && Util.getMillis() > followAfter) {
            follow(unit);
        }
        showSetpoint();
        renderBackground(g, mouseX, mouseY, partialTick);
        int l = left(), t = top();
        drawHeader(g, unit, l, t);
        drawReadouts(g, unit, l, t);
        drawLcd(g, unit, l, t);
        drawSupply(g, unit, l, t, mouseX, mouseY);
        drawModeStrip(g, unit, l, t, mouseX, mouseY);
        drawControls(g, unit, l, t, mouseX, mouseY);
        drawTurbo(g, unit, l, t, mouseX, mouseY);
        CreateStyle.footer(g, font, l, t, EXTRA, footerLamp(unit), statusLine(unit), mouseX, mouseY);
        for (var widget : renderables) {
            widget.render(g, mouseX, mouseY, partialTick);
        }

        Component tip = tooltip(unit, mouseX, mouseY);
        if (tip != null && !dragging) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            g.renderTooltip(font, font.split(tip, 220), mouseX, mouseY);
            g.pose().popPose();
        }
    }

    private boolean live(AirconMotorUnit unit) {
        return unit.active() && unit.getVoltage() >= 20f;
    }

    private boolean fault(AirconMotorUnit unit) {
        return unit.isWrongVoltage() || unit.getStress() > 0f;
    }

    private boolean ledReadouts(AirconMotorUnit unit) {
        return unit.tier() >= 3;
    }

    private CreateStyle.Header headerColour(AirconMotorUnit unit) {
        if (fault(unit)) {
            return CreateStyle.Header.RED;
        }
        AirconMotorUnit.Condition condition = unit.getCondition();
        if (condition == AirconMotorUnit.Condition.OFF) {
            return CreateStyle.Header.GRAY;
        }
        if (condition.needsCheck() || condition == AirconMotorUnit.Condition.NO_POWER || condition == AirconMotorUnit.Condition.PURGING
                || condition == AirconMotorUnit.Condition.DEFROSTING) {
            return CreateStyle.Header.AMBER;
        }
        if (unit.isThermostatControlled()) {
            return CreateStyle.Header.GREEN;
        }
        return condition.warm() ? CreateStyle.Header.RED : CreateStyle.Header.SLATE;
    }

    private void drawHeader(GuiGraphics g, AirconMotorUnit unit, int l, int t) {
        String tag = Lang.component(unit.getCondition().lcdKey()).getString();
        CreateStyle.header(g, font, l, t, headerColour(unit), unit.title(), tag);
    }

    /** Room, outside (signed, in the panel's scale) and the draw in kW, over the load's glow line. */
    private void drawReadouts(GuiGraphics g, AirconMotorUnit unit, int l, int t) {
        CreateStyle.sunken(g, l + DRUMS_X0, t + DRUMS_Y0, l + DRUMS_X1, t + DRUMS_Y1);
        double room = Math.round(scaled(unit.getInsideC()) * 10) / 10.0;
        double out = Math.round(scaled(unit.getOutsideC()) * 10) / 10.0;
        float watts = live(unit) ? unit.watts() : 0f;
        double kw = Math.round(watts / 100.0) / 10.0;
        if (Double.isNaN(roomShown)) {
            roomShown = room;
            outShown = out;
            kwShown = kw;
        }
        roomShown = CreateStyle.settle(roomShown, room, 0.12f, 0.1);
        outShown = CreateStyle.settle(outShown, out, 0.12f, 0.1);
        kwShown = CreateStyle.settle(kwShown, kw, 0.12f, 0.1);

        int signedW = CreateStyle.signedDrumsWidth(4, 1);
        drumCaption(g, Lang.component("aircon.row.room").getString() + " " + symbol(), l + ROOM_X, signedW, t);
        drumCaption(g, Lang.component("aircon.row.outside").getString() + " " + symbol(), l + OUT_X, signedW, t);
        drumCaption(g, Lang.component("aircon.row.draw").getString() + " kW", l + KW_X, CreateStyle.drumsWidth(3, 1), t);
        if (ledReadouts(unit)) {
            CreateStyle.signedDigits(g, l + ROOM_X, t + DRUM_Y, roomShown * 10, 4, 1);
            CreateStyle.signedDigits(g, l + OUT_X, t + DRUM_Y, outShown * 10, 4, 1);
            CreateStyle.digits(g, l + KW_X, t + DRUM_Y, kwShown * 10, 3, 1);
        } else {
            CreateStyle.signedDrums(g, font, l + ROOM_X, t + DRUM_Y, roomShown * 10, 4, 1);
            CreateStyle.signedDrums(g, font, l + OUT_X, t + DRUM_Y, outShown * 10, 4, 1);
            CreateStyle.drums(g, font, l + KW_X, t + DRUM_Y, kwShown * 10, 3, 1);
        }
        CreateStyle.glowLine(g, l + DRUMS_X0 + 5, l + DRUMS_X1 - 5, t + GLOW_Y, watts / Math.max(1f, unit.maxWatts()));
    }

    private double scaled(float c) {
        if (Float.isNaN(c)) {
            return 0;
        }
        return fahrenheit ? AirconMotorUnit.toFahrenheit(c) : c;
    }

    private void drumCaption(GuiGraphics g, String text, int x, int w, int t) {
        CreateStyle.fitCentered(g, font, text, x + w / 2.0, t + DRUMS_Y0 + 3, w + 4, CreateStyle.CAPTION, false);
    }

    private String modeText(AirconMotorUnit unit) {
        if (unit.isThermostatControlled()) {
            return Lang.component("aircon.mode.thermostat").getString();
        }
        return Lang.component(mode.lcdKey()).getString();
    }

    /** What the line achieves: the drop below outside while cooling, the rise above it while heating. */
    private String achieved(AirconMotorUnit unit) {
        if (unit.isCooling()) {
            return "-" + AirconMotorUnit.formatDelta(unit.dropC(), fahrenheit);
        }
        if (unit.isHeating()) {
            return "+" + AirconMotorUnit.formatDelta(unit.riseC(), fahrenheit);
        }
        return "--";
    }

    private void drawLcd(GuiGraphics g, AirconMotorUnit unit, int l, int t) {
        int x0 = l + LCD_X0, y0 = t + LCD_Y0, x1 = l + LCD_X1, y1 = t + LCD_Y1;
        boolean lit = on || unit.isWrongVoltage();
        CreateStyle.lcd(g, x0, y0, x1, y1, lit, unit.isThermostatControlled());
        if (!lit) {
            return;
        }
        float rated = AirconMotorUnit.VOLTS[voltageIndex];
        boolean heating = unit.getAir() == AirconMotorUnit.Air.HEAT;
        String[][] rows = {
                {"aircon.row.status", Lang.component(unit.getCondition().lcdKey()).getString()},
                {"aircon.row.mode", modeText(unit)},
                {"aircon.row.set", AirconMotorUnit.formatTemp(setpointC, fahrenheit, false)},
                {heating ? "aircon.row.heating" : "aircon.row.cooling", achieved(unit)},
                {"aircon.row.line", Math.round(unit.getVoltage()) + " / " + Math.round(rated) + " V"},
                {"aircon.row.heaters_motor", heaterValue(unit.heatersFedByMotor(), unit.heatersOverLimit())},
                {"aircon.row.heaters_own", heaterValue(unit.heatersIndependent(), unit.heatersIndependentWrongVoltage())},
        };
        int ix0 = x0 + 5, ix1 = x1 - 5, iy0 = y0 + 5;
        for (int i = 0; i < rows.length; i++) {
            int y = iy0 + 3 + i * LCD_ROW_H;
            String name = Lang.component(rows[i][0]).getString();
            // Names never push the value off: they shrink to at most 60 % of the row.
            float nameScale = Math.min(1f, (ix1 - ix0 - 6) * 0.6f / Math.max(1, font.width(name)));
            g.pose().pushPose();
            g.pose().translate(ix0 + 3, y + (1 - nameScale) * 4, 0);
            g.pose().scale(nameScale, nameScale, 1f);
            VisorText.drawGui(g, font, name, 0, 0, INK_DIM, SHADOW);
            g.pose().popPose();
            int ink = INK;
            if (i == 0) {
                ink = fault(unit) ? CreateStyle.LCD_INK_FAULT : unit.getCondition().needsCheck() ? CreateStyle.LCD_INK_WARN : INK;
            } else if (i == 4 && unit.isWrongVoltage()) {
                ink = CreateStyle.LCD_INK_FAULT;
            } else if ((i == HEATER_ROW && unit.heatersOverLimit() > 0) || (i == HEATER_ROW + 1 && unit.heatersIndependentWrongVoltage() > 0)) {
                ink = CreateStyle.LCD_INK_WARN;
            }
            String value = rows[i][1];
            if (i >= HEATER_ROW && !auxEnabled && unit.heaterCount() > 0) {
                value = Lang.component("aircon.ui.off").getString();
            }
            int room = ix1 - ix0 - 9 - Math.round(font.width(name) * nameScale);
            float scale = Math.min(1f, room / (float) Math.max(1, font.width(value)));
            g.pose().pushPose();
            g.pose().translate(ix1 - 3 - font.width(value) * scale, y + (1 - scale) * 4, 0);
            g.pose().scale(scale, scale, 1f);
            VisorText.drawGui(g, font, value, 0, 0, ink, SHADOW);
            g.pose().popPose();
        }
    }

    /** "2" or, with some left out, "2 / 3" (usable / all). */
    private static String heaterValue(int usable, int left) {
        return left > 0 ? usable + " / " + (usable + left) : String.valueOf(usable);
    }

    private void drawSupply(GuiGraphics g, AirconMotorUnit unit, int l, int t, int mx, int my) {
        CreateStyle.sunken(g, l + SUP_X0, t + SUP_Y0, l + SUP_X1, t + SUP_Y1);
        CreateStyle.fitLeft(g, font, Lang.component("aircon.ui.supply_volts").getString(), l + SUP_X0 + 4, t + SUP_Y0 + 3,
                SUP_X1 - SUP_X0 - 8, CreateStyle.CAPTION, false);
        int maxIndex = AirconMotorUnit.maxVoltageIndex(unit.tier());
        for (int i = 0; i < AirconMotorUnit.VOLTS.length; i++) {
            int x = l + VOLT_X + i * VOLT_STEP, y = t + VOLT_Y;
            CreateStyle.segment(g, font, x, y, VOLT_W, SEG_H, VOLT_LABELS[i], i == voltageIndex,
                    CreateStyle.in(mx, my, x, y, VOLT_W, SEG_H));
            if (i > maxIndex) {
                // Needs a higher tier: drawn crossed out, like HEAT without valves or heaters.
                g.fill(x + 2, y + SEG_H / 2, x + VOLT_W - 2, y + SEG_H / 2 + 1, CreateStyle.LAMP_RED);
            }
        }
        boolean fault = fault(unit);
        boolean flash = (Util.getMillis() / 300) % 2 == 0;
        CreateStyle.lamp(g, l + OK_X, t + OKF_Y, 5, CreateStyle.LAMP_GREEN, live(unit) && !fault);
        CreateStyle.lamp(g, l + FAULT_X, t + OKF_Y, 5, CreateStyle.LAMP_RED, fault && flash);
        CreateStyle.fitLeft(g, font, Lang.component("aircon.ui.lamp_ok").getString(), l + OK_X + 8, t + OKF_Y - 1, 30,
                live(unit) && !fault ? CreateStyle.BRIGHT : CreateStyle.DIM, false);
        CreateStyle.fitLeft(g, font, Lang.component("aircon.ui.lamp_fault").getString(), l + FAULT_X + 8, t + OKF_Y - 1, 32,
                fault ? CreateStyle.BRIGHT : CreateStyle.DIM, false);

        CreateStyle.fitLeft(g, font, Lang.component("aircon.screen.scale").getString(), l + SUP_X0 + 4, t + SCALE_Y - 9,
                SUP_X1 - SUP_X0 - 8, CreateStyle.CAPTION, false);
        for (int i = 0; i < 2; i++) {
            int x = l + SCALE_X + i * SCALE_STEP, y = t + SCALE_Y;
            CreateStyle.segment(g, font, x, y, SCALE_W, SCALE_H, i == 0 ? "°C" : "°F", fahrenheit == (i == 1),
                    CreateStyle.in(mx, my, x, y, SCALE_W, SCALE_H));
        }

        CreateStyle.fitLeft(g, font, Lang.component("aircon.ui.duct_heaters").getString(), l + SUP_X0 + 4, t + AUX_Y - 9,
                SUP_X1 - SUP_X0 - 8, CreateStyle.CAPTION, false);
        String[] aux = {"aircon.ui.off", "aircon.ui.on"};
        for (int i = 0; i < 2; i++) {
            int x = l + AUX_X + i * AUX_STEP, y = t + AUX_Y;
            CreateStyle.segment(g, font, x, y, AUX_W, AUX_H, Lang.component(aux[i]).getString(), auxEnabled == (i == 1),
                    CreateStyle.in(mx, my, x, y, AUX_W, AUX_H));
            if (i == 1 && auxEnabled && unit.isAuxHeating()) {
                // Switched in right now: a red line under ON, like the hot-air mark under AIR OUT.
                g.fill(x + 2, y + AUX_H - 3, x + AUX_W - 2, y + AUX_H - 2, CreateStyle.LAMP_RED);
            }
        }
    }

    /** AUTO / COOL / HEAT, and which end of the line the air goes out of. */
    private void drawModeStrip(GuiGraphics g, AirconMotorUnit unit, int l, int t, int mx, int my) {
        CreateStyle.sunken(g, l + STRIP_X0, t + STRIP_Y0, l + STRIP_X1, t + STRIP_Y1);
        CreateStyle.fitLeft(g, font, Lang.component("aircon.row.mode").getString(), l + MODE_X, t + STRIP_Y0 + 2,
                3 * MODE_STEP, CreateStyle.CAPTION, false);
        String[] modes = {"aircon.ui.auto", "aircon.ui.cool", "aircon.ui.heat"};
        for (int i = 0; i < modes.length; i++) {
            int x = l + MODE_X + i * MODE_STEP, y = t + MODE_Y;
            String label = Lang.component(modes[i]).getString();
            CreateStyle.segment(g, font, x, y, MODE_W, SEG_H - 1, label, mode.ordinal() == i, CreateStyle.in(mx, my, x, y, MODE_W, SEG_H - 1));
            if (i == 2 && !unit.canHeat()) {
                // HEAT needs Reversing Valves or duct heaters: drawn crossed out.
                g.fill(x + 3, y + (SEG_H - 1) / 2, x + MODE_W - 3, y + (SEG_H - 1) / 2 + 1, CreateStyle.LAMP_RED);
            }
        }
        CreateStyle.fitLeft(g, font, Lang.component("aircon.ui.air_out").getString(), l + OUT_SEL_X, t + STRIP_Y0 + 2,
                2 * OUT_SEL_STEP, CreateStyle.CAPTION, false);
        String[] sides = {"aircon.ui.left", "aircon.ui.right"};
        for (int i = 0; i < 2; i++) {
            int x = l + OUT_SEL_X + i * OUT_SEL_STEP, y = t + MODE_Y;
            boolean selected = supplyEast == (i == 1);
            CreateStyle.segment(g, font, x, y, OUT_SEL_W, SEG_H - 1, Lang.component(sides[i]).getString(), selected,
                    CreateStyle.in(mx, my, x, y, OUT_SEL_W, SEG_H - 1));
            if (selected) {
                // The air's colour: blue cold air, red hot air, like the tab on the motor.
                int colour = unit.isSupplyHot() ? CreateStyle.LAMP_RED : CreateStyle.LAMP_BLUE;
                g.fill(x + 2, y + SEG_H - 4, x + OUT_SEL_W - 2, y + SEG_H - 3, colour);
            }
        }
    }

    private void drawControls(GuiGraphics g, AirconMotorUnit unit, int l, int t, int mx, int my) {
        CreateStyle.card(g, l + CARD_X0, t + CARD_Y0, CARD_X1 - CARD_X0, CARD_Y1 - CARD_Y0);
        float fraction = (setpointC - AirconMotorUnit.MIN_SETPOINT_C) / (float) (AirconMotorUnit.MAX_SETPOINT_C - AirconMotorUnit.MIN_SETPOINT_C);
        CreateStyle.knob(g, l + KNOB_X, t + KNOB_Y, KNOB_R, SWEEP, fraction, CreateStyle.POINTER);
        caption(g, "aircon.ui.dial", l + (KNOB_X - 14 + WIN_X1) / 2, 72);

        CreateStyle.sunken(g, l + WIN_X0, t + WIN_Y0, l + WIN_X1, t + WIN_Y1);
        CreateStyle.fitRight(g, font, symbol(), l + WIN_X1 - 3, t + WIN_Y0 + 3, 12, CreateStyle.CAPTION, false);
        CreateStyle.segment(g, font, l + MINUS_X, t + STEP_Y, STEP_W, 11, "-", false, in(mx, my, MINUS_X, STEP_Y, STEP_W, 11));
        CreateStyle.segment(g, font, l + PLUS_X, t + STEP_Y, STEP_W, 11, "+", false, in(mx, my, PLUS_X, STEP_Y, STEP_W, 11));

        CreateStyle.toggle(g, font, l + POWER_X, t + TOGGLE_Y, TOGGLE_W, TOGGLE_H, Lang.component("aircon.ui.off").getString(),
                Lang.component("aircon.ui.on").getString(), on, in(mx, my, POWER_X, TOGGLE_Y, TOGGLE_W, TOGGLE_H));
        caption(g, "aircon.screen.switch", l + POWER_X + TOGGLE_W / 2, TOGGLE_W);

        boolean live = live(unit);
        boolean check = on && unit.getCondition().needsCheck();
        boolean blink = (Util.getMillis() / 400) % 2 == 0;
        boolean[] lit = {live, live && unit.isCooling(), live && unit.isHeating(), check && blink};
        int[] colour = {CreateStyle.LAMP_GREEN, CreateStyle.LAMP_BLUE, CreateStyle.LAMP_RED, CreateStyle.LAMP_AMBER};
        String[] keys = {"aircon.ui.lamp_power", "aircon.ui.lamp_cool", "aircon.ui.lamp_heat", "aircon.ui.lamp_check"};
        for (int i = 0; i < 4; i++) {
            int lx = l + LAMPS_X, ly = t + LAMPS_Y + i * LAMP_STEP;
            CreateStyle.lamp(g, lx, ly, 5, colour[i], lit[i]);
            CreateStyle.fitLeft(g, font, Lang.component(keys[i]).getString(), lx + 9, ly - 2, CARD_X1 - 4 - (LAMPS_X + 9),
                    CreateStyle.TEXT_DARK, false);
        }
    }

    /**
     * TURBO: OFF / ON, and in between what it does right now: how many venters it has wide open, or that the rooms are
     * at the setting (it holds them there like normal AUTO), or what it would do (OFF).
     */
    private void drawTurbo(GuiGraphics g, AirconMotorUnit unit, int l, int t, int mx, int my) {
        CreateStyle.sunken(g, l + STRIP_X0, t + TURBO_Y0, l + STRIP_X1, t + TURBO_Y1);
        CreateStyle.fitLeft(g, font, Lang.component("aircon.ui.turbo").getString(), l + MODE_X, t + TURBO_Y0 + 4, 40,
                turbo ? CreateStyle.BRIGHT : CreateStyle.CAPTION, false);
        String state;
        int ink = CreateStyle.DIM;
        if (!turbo) {
            state = Lang.component("aircon.ui.turbo.off").getString();
        } else if (mode != AirconMotorUnit.Mode.AUTO) {
            state = Lang.component("aircon.ui.turbo.manual").getString();
        } else if (unit.boostingVenters() > 0) {
            state = Lang.component("aircon.ui.turbo.boosting", unit.boostingVenters()).getString();
            ink = CreateStyle.LAMP_AMBER;
        } else {
            state = Lang.component("aircon.ui.turbo.holding").getString();
            ink = CreateStyle.LAMP_GREEN;
        }
        CreateStyle.fitLeft(g, font, state, l + MODE_X + 44, t + TURBO_Y0 + 4, TURBO_X - MODE_X - 50, ink, false);
        String[] keys = {"aircon.ui.off", "aircon.ui.on"};
        for (int i = 0; i < 2; i++) {
            int x = l + TURBO_X + i * TURBO_STEP, y = t + TURBO_Y0 + 2;
            CreateStyle.segment(g, font, x, y, TURBO_W, TURBO_H, Lang.component(keys[i]).getString(), turbo == (i == 1),
                    CreateStyle.in(mx, my, x, y, TURBO_W, TURBO_H));
        }
    }

    private void caption(GuiGraphics g, String key, int centerX, int maxWidth) {
        CreateStyle.fitCentered(g, font, Lang.component(key).getString(), centerX, top() + CARD_Y1 - 10, maxWidth,
                CreateStyle.TEXT_DARK, false);
    }

    private int footerLamp(AirconMotorUnit unit) {
        if (fault(unit)) {
            return CreateStyle.LAMP_RED;
        }
        AirconMotorUnit.Condition condition = unit.getCondition();
        if (condition == AirconMotorUnit.Condition.OFF) {
            return LAMP_GREY;
        }
        if (condition.needsCheck() || condition == AirconMotorUnit.Condition.NO_POWER || condition == AirconMotorUnit.Condition.PURGING
                || condition == AirconMotorUnit.Condition.DEFROSTING) {
            return CreateStyle.LAMP_AMBER;
        }
        return unit.isThermostatControlled() ? CreateStyle.LAMP_BLUE : CreateStyle.LAMP_GREEN;
    }

    /** The footer's sentence: what the unit is doing, or what to fix. */
    private Component statusLine(AirconMotorUnit unit) {
        String set = AirconMotorUnit.formatTemp(setpointC, fahrenheit, false);
        int rated = AirconMotorUnit.VOLTS[voltageIndex];
        AirconMotorUnit.Condition condition = unit.getCondition();
        if (unit.isWrongVoltage()) {
            return Lang.component("aircon.screen.footer.wrong_voltage", Math.round(unit.getVoltage()), rated);
        }
        if (unit.isThermostatControlled() && (condition == AirconMotorUnit.Condition.IDLE
                || condition == AirconMotorUnit.Condition.COOLING || condition == AirconMotorUnit.Condition.HEATING
                || condition == AirconMotorUnit.Condition.VENTILATING)) {
            return Lang.component("aircon.screen.footer.thermostat", set);
        }
        return switch (condition) {
            case OFF -> Lang.component("aircon.screen.footer.off");
            case LINKED -> Lang.component("aircon.screen.footer.linked");
            case NO_POWER -> Lang.component("aircon.screen.footer.no_power", rated);
            case WRONG_VOLTAGE -> Lang.component("aircon.screen.footer.wrong_voltage", Math.round(unit.getVoltage()), rated);
            case PIPES_JOINED -> Lang.component("aircon.screen.footer.pipes_joined");
            case PURGING -> Lang.component("aircon.screen.footer.purging");
            case IDLE -> Lang.component("aircon.screen.footer.idle", set);
            case IDLE_COLDER_OUTSIDE -> Lang.component("aircon.tip.check_colder");
            case COOLING -> Lang.component("aircon.screen.footer.cooling", set);
            case AT_LIMIT -> Lang.component("aircon.screen.footer.at_limit", set);
            case MAX_COOL -> Lang.component("aircon.screen.footer.max_cool");
            case VENTILATING -> Lang.component("aircon.screen.footer.ventilating");
            case HEATING -> Lang.component("aircon.screen.footer.heating", set);
            case HEAT_STRUGGLING -> Lang.component("aircon.screen.footer.heat_struggling", Math.round(unit.heatShare() * 100));
            case MAX_HEAT -> Lang.component("aircon.screen.footer.max_heat");
            case NO_HEATER -> Lang.component("aircon.screen.footer.no_heater");
            case OUTDOOR_INSIDE -> Lang.component("aircon.screen.footer.outdoor_inside");
            case VOLTAGE_LOCKED -> Lang.component("aircon.screen.footer.voltage_locked", rated);
            case DEFROSTING -> Lang.component(unit.isAuxHeating() ? "aircon.screen.footer.defrosting_aux" : "aircon.screen.footer.defrosting");
        };
    }

    @Nullable
    private Component tooltip(AirconMotorUnit unit, int mx, int my) {
        if (overKnob(mx, my) || in(mx, my, WIN_X0, WIN_Y0, WIN_X1 - WIN_X0, STEP_Y + 11 - WIN_Y0)) {
            return Lang.component("aircon.tip.dial", minShown() + symbol(), maxShown() + symbol());
        }
        if (in(mx, my, SCALE_X, SCALE_Y, SCALE_STEP + SCALE_W, SCALE_H)) {
            return Lang.component("aircon.tip.units");
        }
        if (in(mx, my, STRIP_X0, TURBO_Y0, STRIP_X1 - STRIP_X0, TURBO_Y1 - TURBO_Y0)) {
            return Lang.component("aircon.tip.turbo", fahrenheit ? "0.5 °F" : "0.25 °C");
        }
        if (in(mx, my, AUX_X, AUX_Y, AUX_STEP + AUX_W, AUX_H)) {
            return Lang.component("aircon.tip.aux", Math.round(AirconMotorUnit.FEED_LIMIT_AMPS), unit.feedableHeaters(),
                    AirconMotorUnit.VOLTS[voltageIndex]);
        }
        int heaterRowsY = LCD_Y0 + 8 + HEATER_ROW * LCD_ROW_H - 1;
        if (in(mx, my, LCD_X0, heaterRowsY, LCD_X1 - LCD_X0, 2 * LCD_ROW_H)) {
            return heaterTip(unit);
        }
        if (in(mx, my, MODE_X, MODE_Y, 3 * MODE_STEP, SEG_H)) {
            return Lang.component(unit.canHeat() ? "aircon.tip.mode" : "aircon.tip.mode_no_heater");
        }
        if (in(mx, my, OUT_SEL_X, MODE_Y, 2 * OUT_SEL_STEP, SEG_H)) {
            return Lang.component("aircon.tip.air_out");
        }
        if (in(mx, my, POWER_X, TOGGLE_Y, TOGGLE_W, TOGGLE_H)) {
            return Lang.component("aircon.tip.power");
        }
        for (int i = 0; i < AirconMotorUnit.VOLTS.length; i++) {
            if (in(mx, my, VOLT_X + i * VOLT_STEP, VOLT_Y, VOLT_W, SEG_H)) {
                if (i > AirconMotorUnit.maxVoltageIndex(unit.tier())) {
                    return Lang.component(i == AirconMotorUnit.VOLTS.length - 1 ? "aircon.tip.volt_locked_3k" : "aircon.tip.volt_locked_1k");
                }
                double amps = unit.maxWatts() / (double) AirconMotorUnit.VOLTS[i];
                return Lang.component("aircon.tip.supply_volts", AirconMotorUnit.VOLTS[i], Math.round(unit.maxWatts() / 100f) / 10f,
                        Math.round(amps));
            }
        }
        if (in(mx, my, DRUMS_X0, GLOW_Y - 3, DRUMS_X1 - DRUMS_X0, 7)) {
            return Lang.component("aircon.tip.bar_line", Math.round(unit.maxWatts()));
        }
        if (in(mx, my, KW_X - 2, DRUM_Y - 12, CreateStyle.drumsWidth(3, 1) + 4, CreateStyle.DRUM_H + 14)
                || in(mx, my, LCD_X0, LCD_Y0 + 8 + 4 * LCD_ROW_H - 1, LCD_X1 - LCD_X0, LCD_ROW_H)) {
            return plate(unit);
        }
        if (in(mx, my, LAMPS_X - 1, LAMPS_Y + 3 * LAMP_STEP - 2, CARD_X1 - LAMPS_X, LAMP_STEP)) {
            return switch (unit.getCondition()) {
                case IDLE_COLDER_OUTSIDE -> Lang.component("aircon.tip.check_colder");
                case AT_LIMIT -> Lang.component("aircon.tip.check_hot", Math.round(unit.motorCount() * AirconMotorUnit.MAX_WATTS));
                case HEAT_STRUGGLING -> Lang.component("aircon.tip.check_struggling", Math.round(unit.heatShare() * 100));
                case NO_HEATER -> Lang.component("aircon.screen.footer.no_heater");
                case PIPES_JOINED -> Lang.component("aircon.screen.footer.pipes_joined");
                case OUTDOOR_INSIDE -> Lang.component("aircon.tip.check_outdoor");
                case VOLTAGE_LOCKED -> Lang.component("aircon.tip.check_voltage_locked");
                default -> Lang.component("aircon.tip.check");
            };
        }
        if (in(mx, my, LAMPS_X - 1, LAMPS_Y - 2, CARD_X1 - LAMPS_X, 3 * LAMP_STEP)
                || in(mx, my, OK_X - 1, OKF_Y - 2, SUP_X1 - 4 - OK_X, 9)) {
            return Lang.component("aircon.tip.lamps");
        }
        int l = left(), t = top();
        if (CreateStyle.overSlot(mx, my, l, t, EXTRA)) {
            return statusLine(unit);
        }
        if (CreateStyle.overDone(mx, my, l, t, EXTRA)) {
            return Lang.component("inverter.cee_screen.done");
        }
        return null;
    }

    /**
     * The rating plate: what this line is, and what it does with the outdoor air it has right now (the COP and the
     * output both follow the outdoor temperature, see {@link HeatPump}).
     */
    private Component plate(AirconMotorUnit unit) {
        int m = unit.motorCount(), h = unit.valveCount();
        String outside = AirconMotorUnit.formatTemp(unit.outdoorC(), fahrenheit, false);
        Component line = Lang.component("aircon.tip.plate_line", m, h, m * AirconMotorUnit.MAX_WATTS / 1000,
                AirconLine.MAX_MOTORS, AirconLine.MAX_INVERTERS);
        Component cool = Lang.component("aircon.tip.plate_cool", outside, String.format("%.1f", unit.copCooling()),
                Math.round(unit.maxHU()));
        Component out = line.copy().append("\n").append(cool);
        if (h > 0) {
            out = out.copy().append("\n").append(Lang.component("aircon.tip.plate_heat", outside,
                    String.format("%.1f", unit.copHeating()), Math.round(unit.pumpHeatHU())));
        } else {
            out = out.copy().append("\n").append(Lang.component("aircon.tip.plate_no_valve"));
        }
        if (unit.heaterCount() > 0) {
            out = out.copy().append("\n").append(Lang.component("aircon.tip.plate_aux", Math.round(unit.auxHeatHU()),
                    Math.round(unit.usableHeaters() * DuctHeaterCore.RATED_WATTS / 100f) / 10f));
        }
        return out;
    }

    /** The duct heater rows: the full sentence (the LCD only has room for the numbers). */
    private Component heaterTip(AirconMotorUnit unit) {
        if (unit.heaterCount() == 0) {
            return Lang.component("aircon.tip.heaters_none");
        }
        Component tip = Lang.component("aircon.tip.heaters", unit.heatersFedByMotor() + unit.heatersOverLimit(),
                unit.heatersIndependent() + unit.heatersIndependentWrongVoltage());
        if (unit.heatersOverLimit() > 0) {
            tip = tip.copy().append("\n").append(Lang.component("aircon.tip.heaters_limit", unit.heatersOverLimit(),
                    Math.round(AirconMotorUnit.FEED_LIMIT_AMPS), unit.feedableHeaters()));
        }
        if (unit.heatersIndependentWrongVoltage() > 0) {
            tip = tip.copy().append("\n").append(Lang.component("aircon.tip.heaters_own_wrong", unit.heatersIndependentWrongVoltage(),
                    Math.round(DuctHeaterCore.MIN_VOLTS), Math.round(DuctHeaterCore.MAX_VOLTS)));
        }
        if (!auxEnabled) {
            tip = tip.copy().append("\n").append(Lang.component("aircon.tip.heaters_off"));
        }
        return tip;
    }

    // --- input ----------------------------------------------------------------------

    private void setSetpoint(int value) {
        int v = Mth.clamp(value, minShown(), maxShown());
        if (v != shown()) {
            setpointC = fromShown(v);
            changed();
        }
        if (setBox != null) {
            setBox.setFocused(false);
        }
        showSetpoint();
    }

    private void turnTo(double mx, double my) {
        double dx = mx - (left() + KNOB_X), dy = my - (top() + KNOB_Y);
        if (dx * dx + dy * dy < 9) {
            return;
        }
        double degrees = Math.toDegrees(Math.atan2(dx, -dy));
        double fraction = Mth.clamp((degrees + SWEEP / 2) / SWEEP, 0, 1);
        setSetpoint(minShown() + (int) Math.round(fraction * (maxShown() - minShown())));
    }

    private void click(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4f));
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (overKnob(mx, my)) {
                dragging = true;
                turnTo(mx, my);
                return true;
            }
            if (in(mx, my, PLUS_X, STEP_Y, STEP_W, 11)) {
                setSetpoint(shown() + 1);
                click(1.2f);
                return true;
            }
            if (in(mx, my, MINUS_X, STEP_Y, STEP_W, 11)) {
                setSetpoint(shown() - 1);
                click(1.0f);
                return true;
            }
            for (int i = 0; i < 3; i++) {
                if (in(mx, my, MODE_X + i * MODE_STEP, MODE_Y, MODE_W, SEG_H - 1)) {
                    AirconMotorUnit.Mode picked = AirconMotorUnit.Mode.of(i);
                    if (picked != mode) {
                        mode = picked;
                        changed();
                        click(1.0f + i * 0.1f);
                    }
                    return true;
                }
            }
            for (int i = 0; i < 2; i++) {
                if (in(mx, my, OUT_SEL_X + i * OUT_SEL_STEP, MODE_Y, OUT_SEL_W, SEG_H - 1)) {
                    if (supplyEast != (i == 1)) {
                        supplyEast = i == 1;
                        changed();
                        click(1.0f);
                    }
                    return true;
                }
            }
            if (in(mx, my, POWER_X, TOGGLE_Y, TOGGLE_W, TOGGLE_H)) {
                on = !on;
                changed();
                click(on ? 1.1f : 0.9f);
                return true;
            }
            for (int i = 0; i < 2; i++) {
                if (in(mx, my, TURBO_X + i * TURBO_STEP, TURBO_Y0 + 2, TURBO_W, TURBO_H)) {
                    if (turbo != (i == 1)) {
                        turbo = i == 1;
                        changed();
                        click(turbo ? 1.25f : 0.9f);
                    }
                    return true;
                }
            }
            for (int i = 0; i < 2; i++) {
                if (in(mx, my, AUX_X + i * AUX_STEP, AUX_Y, AUX_W, AUX_H)) {
                    if (auxEnabled != (i == 1)) {
                        auxEnabled = i == 1;
                        changed();
                        click(auxEnabled ? 1.1f : 0.9f);
                    }
                    return true;
                }
            }
            for (int i = 0; i < 2; i++) {
                if (in(mx, my, SCALE_X + i * SCALE_STEP, SCALE_Y, SCALE_W, SCALE_H)) {
                    if (fahrenheit != (i == 1)) {
                        fahrenheit = i == 1;
                        changed();
                        click(1.0f);
                        if (setBox != null) {
                            setBox.setFocused(false);
                        }
                        showSetpoint();
                    }
                    return true;
                }
            }
            for (int i = 0; i < AirconMotorUnit.VOLTS.length; i++) {
                if (in(mx, my, VOLT_X + i * VOLT_STEP, VOLT_Y, VOLT_W, SEG_H)) {
                    AirconMotorUnit unit = unit();
                    if (unit != null && i > AirconMotorUnit.maxVoltageIndex(unit.tier())) {
                        click(0.5f); // needs a higher tier: refused, the tooltip says why
                        return true;
                    }
                    if (i != voltageIndex) {
                        voltageIndex = i;
                        changed();
                        click(1.0f);
                    }
                    return true;
                }
            }
            if (CreateStyle.overDone(mx, my, left(), top(), EXTRA)) {
                click(1f);
                onClose();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging && button == 0) {
            turnTo(mx, my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging && button == 0) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (scrollY != 0 && (overKnob(mx, my) || in(mx, my, WIN_X0, WIN_Y0, WIN_X1 - WIN_X0, STEP_Y + 11 - WIN_Y0))) {
            setSetpoint(shown() + (scrollY > 0 ? 1 : -1) * (hasShiftDown() ? 5 : 1));
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public void tick() {
        super.tick();
        send();
    }

    private void send() {
        if (dirty) {
            dirty = false;
            PacketDistributor.sendToServer(new AirconMotorSettingsPacket(pos, on, mode.ordinal(), setpointC, voltageIndex, fahrenheit,
                    supplyEast, auxEnabled, turbo));
        }
    }

    @Override
    public void removed() {
        send();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
