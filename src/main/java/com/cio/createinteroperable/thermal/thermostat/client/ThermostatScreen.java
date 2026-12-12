package com.cio.createinteroperable.thermal.thermostat.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.client.VisorText;
import com.cio.createinteroperable.thermal.climate.RoomEscapes;
import com.cio.createinteroperable.thermal.climate.RoomParticles;
import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;
import com.cio.createinteroperable.thermal.climate.RoomDemand;
import com.cio.createinteroperable.thermal.thermostat.AutoDoors;
import com.cio.createinteroperable.thermal.thermostat.ThermostatAdvice;
import com.cio.createinteroperable.thermal.thermostat.ThermostatAutoDoorsPacket;
import com.cio.createinteroperable.thermal.thermostat.ThermostatBlockEntity;
import com.cio.createinteroperable.thermal.thermostat.ThermostatDial;
import com.cio.createinteroperable.thermal.thermostat.ThermostatIdentityPacket;
import com.cio.createinteroperable.thermal.thermostat.ThermostatMapPacket;
import com.cio.createinteroperable.thermal.thermostat.ThermostatMapRequestPacket;
import com.cio.createinteroperable.thermal.thermostat.ThermostatParticlesPacket;
import com.cio.createinteroperable.thermal.thermostat.ThermostatSettingsPacket;
import com.cio.createinteroperable.thermal.thermostat.ThermostatTurboPacket;
import com.cio.createinteroperable.thermal.thermostat.ThermostatZonePacket;

/**
 * The Thermostat's panel in CIO's Create style (the {@code cio-create-style-ui} skill), drawn
 * through {@link CreateStyle} like the CEE Inverter and the signal screens.
 *
 * <ul>
 *   <li><b>Header</b>: grey switched off, amber when the room can't be served (radiators
 *   outmatched, steam running thin, nothing to control), slate otherwise; the mode as the tag.</li>
 *   <li><b>Odometer card</b>: room, set and outside temperature (signed drums, panel's scale),
 *   over the glow line lit as far as the room's heaters (or air conditioners) are working.</li>
 *   <li><b>Dial</b>: the block's own scale (up 20 C, a quarter turn per 20 C), coloured cold to
 *   hot, the room (white hand) and the target (red hand). Click or drag to set the target, or
 *   scroll over it (half a degree C, or a degree F, a notch; Shift ten).</li>
 *   <li><b>LCD</b> (the RTI's bezel): room size, leaks, heaters and their throttle, steam and its
 *   SU cost, AC units on, their draw and efficiency, how many thermostats share the room.</li>
 *   <li><b>Control card</b>: OFF / ON for every heater and air conditioner of the room, the SET
 *   window with - / +, the °C / °F toggle.</li>
 *   <li><b>Footer</b>: status lamp, what the room is doing or what is short, the Done tick.</li>
 * </ul>
 * A <b>MAP</b> tab (folder tabs under the header) swaps the panel for the zone's floor plan, one storey at a time
 * ({@link ThermostatMapPacket}, asked for every two seconds while open): rooms coloured by what they are to this
 * thermostat (its own room, its zone, another zone, free to join, unheated), doors by state, devices as dots. A click on
 * a free room joins it to the zone, on a zone room takes it out ({@link ThermostatZonePacket}); the strip below says
 * what is under the mouse, or why a join was refused.
 * Changes go to the server once a tick while they happen ({@link ThermostatSettingsPacket}); the
 * panel follows the block again a second after the last change.
 */
public class ThermostatScreen extends Screen {
    /** The panel's own extra height; the frame adds {@link #TAB_SHIFT} more above it for the tab row. */
    private static final int EXTRA = 56;
    /** The PANEL / MAP tabs sit in a row under the header; everything below them moves down this much. */
    private static final int TAB_SHIFT = 16, FRAME_EXTRA = EXTRA + TAB_SHIFT;
    /** Tabs, GUI px from the frame's own top (not shifted). */
    private static final int TAB_X = 20, TAB_Y = 17, TAB_W = 51, TAB_H = 13, TAB_COUNT = 4;
    // The MAP tab, GUI px from top() like the panel.
    private static final int LAYER_Y0 = 18, LAYER_Y1 = 34, MAP_X0 = 18, MAP_Y0 = 37, MAP_X1 = 233, MAP_Y1 = 188;
    private static final int INFO_Y0 = 209, INFO_Y1 = 244, ARROW_W = 16, HL_W = 78;
    private static final int MAP_REFRESH_TICKS = 40;
    /** The MAP tab's AUTO DOORS strip, between the floor plan and the info strip (OFF / ON as on the panel's TURBO). */
    private static final int DOORS_Y0 = 191, DOORS_Y1 = 206;
    /** The EFFICIENCY tab: the inputs on an LCD, the advice on a paper note below (GUI px from top()). */
    private static final int EFF_LCD_Y0 = 18, EFF_LCD_Y1 = 96, EFF_NOTE_Y0 = 101, EFF_NOTE_Y1 = 242;
    /** The EFFECTS tab: a heading strip, then one key + description per particle setting, then a note (GUI px from top()). */
    private static final int FX_HEAD_Y0 = 18, FX_HEAD_Y1 = 34, FX_ROW_Y0 = 37, FX_ROW_H = 43, FX_KEY_H = 14;
    private static final int FX_NOTE_Y0 = 213, FX_NOTE_Y1 = 244;
    /** The tab in front (0 panel, 1 map, 2 efficiency, 3 effects), remembered while the game runs. */
    private static int tab;

    // Layout, GUI px from the frame's top left.
    private static final int DRUMS_X0 = 18, DRUMS_Y0 = 18, DRUMS_X1 = 233, DRUMS_Y1 = 62;
    private static final int DRUM_Y = 31, ROOM_X = 23, SET_X = 99, OUT_X = 177, GLOW_Y = 56;
    private static final int DIAL_X0 = 18, DIAL_Y0 = 65, DIAL_X1 = 112, DIAL_Y1 = 151, DIAL_R = 36;
    private static final int LCD_X0 = 116, LCD_Y0 = 65, LCD_X1 = 233, LCD_Y1 = 151;
    // The identity strip: label and role (thermostat or auxiliary thermometer).
    // Two full-width rows, so labels and role names fit at full size in every language.
    private static final int ID_X0 = 18, ID_Y0 = 155, ID_X1 = 233, ID_Y1 = 171, ROLE_Y0 = 173, ROLE_Y1 = 189;
    private static final int CAPTION_W = 40, LABEL_X = 64, LABEL_W = 165;
    private static final int ROLE_X = 64, ROLE_W = 81, ROLE_STEP = 84, ROLE_H = 12;
    private static final int CARD_X0 = 18, CARD_Y0 = 191, CARD_X1 = 233, CARD_Y1 = 224;
    private static final int CTRL_Y = 195, CTRL_H = 14;
    /** The sensor's checkbox: leave doors into its own network out of the escape warnings. */
    private static final int CHECK_X = 24, CHECK_Y = 197, CHECK_S = 9;
    private static final int POWER_X = 26, POWER_W = 44;
    private static final int MINUS_X = 84, WIN_X0 = 100, WIN_X1 = 156, PLUS_X = 158, STEP_W = 14;
    private static final int SCALE_X = 182, SCALE_W = 44;
    /** TURBO OFF / ON for the zone's HVAC units and what it is doing, under the control card (as on the unit's panel). */
    private static final int TURBO_Y0 = 227, TURBO_Y1 = 242, TURBO_X = 145, TURBO_W = 41, TURBO_STEP = 42, TURBO_H = 11;

    private static final int INK = VisorText.LCD_INK, INK_DIM = VisorText.LCD_INK_DIM, SHADOW = VisorText.LCD_SHADOW;
    private static final int DIAL_FACE = 0xFF1E2024, DIAL_RIM = 0xFF8E9298;
    private static final int TARGET = 0xFFE8473C, LAMP_GREY = 0xFF5A5A5A;

    private final BlockPos pos;
    private boolean on, fahrenheit;
    private boolean thermometer;
    private boolean ignoreNetworkDoors = true;
    private boolean identityDirty;
    private EditBox labelBox;
    private float setpointC;
    private boolean dirty;
    private long followAfter;
    private boolean dragging;
    /** TURBO as just clicked, shown until the units confirm it or {@link #turboUntil} passes (null = follow the block). */
    @Nullable
    private Boolean turboPending;
    private long turboUntil;
    /** AUTO DOORS as just clicked, until the block confirms it. */
    @Nullable
    private Boolean doorsPending;
    private long doorsUntil;
    /** EFFECTS as just clicked, until the block confirms it. */
    @Nullable
    private RoomParticles particlesPending;
    private long particlesUntil;
    /** The storey the map shows (a world Y), and when it last asked the server for a fresh plan. */
    private int layerY;
    private long lastMapRequest = Long.MIN_VALUE / 2;
    /** Drum readings eased towards the synced ones, so the odometers roll. */
    private double roomShown = Double.NaN, setShown, outShown;

    ThermostatScreen(BlockPos pos) {
        super(Component.translatable("block.createinteroperable.thermostat"));
        this.pos = pos;
        this.layerY = pos.getY() - 1; // where the thermostat reads, where a player stands
    }

    @Nullable
    private ThermostatBlockEntity thermostat() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof ThermostatBlockEntity t ? t : null;
    }

    @Override
    protected void init() {
        ThermostatBlockEntity t = thermostat();
        if (t != null) {
            follow(t);
            thermometer = t.isThermometer();
            ignoreNetworkDoors = t.ignoresNetworkDoors();
        }
        labelBox = new EditBox(font, left() + LABEL_X + 4, top() + ID_Y0 + 4, LABEL_W - 8, 10, Lang.component("thermostat.screen.label"));
        labelBox.setBordered(false);
        labelBox.setMaxLength(ThermostatBlockEntity.MAX_LABEL);
        labelBox.setTextColor(CreateStyle.BRIGHT);
        labelBox.setValue(t == null ? "" : t.getLabel());
        labelBox.setHint(Lang.component("thermostat.screen.label_hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        labelBox.setResponder(text -> identityDirty = true);
        addRenderableWidget(labelBox);
    }

    private void follow(ThermostatBlockEntity t) {
        on = t.isOn();
        fahrenheit = t.isFahrenheit();
        setpointC = t.getSetpointC();
    }

    private int left() {
        return (width - CreateStyle.BG_W) / 2;
    }

    /** The frame's own top. */
    private int frameTop() {
        return (height - CreateStyle.frameHeight(FRAME_EXTRA)) / 2;
    }

    /** Where the panel's coordinates start: under the tab row. The footer drawn from here with {@link #EXTRA} lands where the frame's is. */
    private int top() {
        return frameTop() + TAB_SHIFT;
    }

    private boolean in(double mx, double my, int x, int y, int w, int h) {
        return CreateStyle.in(mx, my, left() + x, top() + y, w, h);
    }

    private double dialCx() {
        return left() + (DIAL_X0 + DIAL_X1) / 2.0;
    }

    private double dialCy() {
        return top() + (DIAL_Y0 + DIAL_Y1) / 2.0;
    }

    private boolean overDial(double mx, double my) {
        double dx = mx - dialCx(), dy = my - dialCy();
        return dx * dx + dy * dy <= (DIAL_R + 2) * (DIAL_R + 2);
    }

    // --- screen plumbing ---

    /** No world blur behind CIO panels (user rule). */
    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        super.removed();
        ThermostatMapClient.clear();
    }

    @Override
    public void tick() {
        ThermostatBlockEntity t = thermostat();
        if (t == null) {
            onClose();
            return;
        }
        long now = minecraft.level.getGameTime();
        if ((tab == 1 || tab == 2) && (now - lastMapRequest >= MAP_REFRESH_TICKS
                || (ThermostatMapClient.mapFor(pos) == null && now - lastMapRequest >= 10))) {
            lastMapRequest = now;
            PacketDistributor.sendToServer(new ThermostatMapRequestPacket(pos));
        }
        if (identityDirty) {
            identityDirty = false;
            PacketDistributor.sendToServer(new ThermostatIdentityPacket(pos, labelBox == null ? t.getLabel() : labelBox.getValue(),
                    thermometer, ignoreNetworkDoors));
        }
        if (doorsPending != null && (now >= doorsUntil || doorsPending == t.autoDoors())) {
            doorsPending = null;
        }
        if (particlesPending != null && (now >= particlesUntil || particlesPending == t.particles())) {
            particlesPending = null;
        }
        if (turboPending != null && (now >= turboUntil || turboPending == turboAll(t) && !turboSome(t))) {
            turboPending = null;
        }
        if (dirty) {
            PacketDistributor.sendToServer(new ThermostatSettingsPacket(pos, on, setpointC, fahrenheit));
            dirty = false;
            followAfter = now + 20;
        } else if (now >= followAfter && !dragging) {
            follow(t);
        }
    }

    private void changed() {
        dirty = true;
        if (minecraft != null && minecraft.level != null) {
            followAfter = minecraft.level.getGameTime() + 20;
        }
    }

    // --- drawing ---

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        CreateStyle.frame(g, left(), frameTop(), FRAME_EXTRA);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        ThermostatBlockEntity t = thermostat();
        if (t == null) {
            return;
        }
        int l = left(), tp = top();
        Component heading = Component.literal(t.displayName());
        String tag = thermometer ? Lang.component("thermostat.screen.aux").getString()
                : Lang.component("thermostat.mode." + t.mode().name().toLowerCase(Locale.ROOT)).getString().toUpperCase(Locale.ROOT);
        CreateStyle.header(g, font, l, frameTop(), headerColour(t), heading, tag);
        // The tabs stand on a strip of card that runs the panel's width.
        CreateStyle.card(g, l + DRUMS_X0, frameTop() + TAB_Y + TAB_H, DRUMS_X1 - DRUMS_X0, 3);
        CreateStyle.tabs(g, font, l + TAB_X, frameTop() + TAB_Y, TAB_W, TAB_H,
                new String[]{Lang.component("thermostat.screen.tab.panel").getString(), Lang.component("thermostat.screen.tab.map").getString(),
                        Lang.component("thermostat.screen.tab.efficiency").getString(), Lang.component("thermostat.screen.tab.effects").getString()},
                tab, mouseX, mouseY);
        if (labelBox != null) {
            labelBox.visible = tab == 0;
            if (tab != 0 && labelBox.isFocused()) {
                labelBox.setFocused(false);
            }
        }
        if (tab == 1) {
            drawMap(g, l, tp, mouseX, mouseY);
        } else if (tab == 2) {
            drawEfficiency(g, l, tp);
        } else if (tab == 3) {
            drawEffects(g, t, l, tp, mouseX, mouseY);
        } else {
            drawDrums(g, t, l, tp);
            drawDial(g, t, l, tp, partialTick);
            drawLcd(g, t, l, tp);
            drawIdentity(g, l, tp, mouseX, mouseY);
            drawControls(g, t, l, tp, mouseX, mouseY);
            drawTurbo(g, t, l, tp, mouseX, mouseY);
            if (labelBox != null) {
                labelBox.render(g, mouseX, mouseY, partialTick);
            }
        }
        CreateStyle.footer(g, font, l, tp, EXTRA, footerLamp(t), statusLine(t), mouseX, mouseY);

        Component tip = tab >= 1 ? footerTooltip(t, mouseX, mouseY) : tooltip(t, mouseX, mouseY);
        if (tip != null && !dragging) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            g.renderTooltip(font, font.split(tip, 200), mouseX, mouseY);
            g.pose().popPose();
        }
    }

    /** Something keeps the room from being served: radiators outmatched, steam short, or nothing to control. */
    private boolean warning(ThermostatBlockEntity t) {
        if (thermometer) {
            return t.thermostatPeers() == 0 || RoomEscapes.anySealed(t.escapes());
        }
        return on && (t.shortfallScreenKey() != null || (t.heaters() == 0 && t.motors() == 0) || RoomEscapes.anySealed(t.escapes()));
    }

    /** Heat or cold draining to the outside: the one red condition. */
    private boolean leaking(ThermostatBlockEntity t) {
        return (on || thermometer) && RoomEscapes.anyOutside(t.escapes());
    }

    private CreateStyle.Header headerColour(ThermostatBlockEntity t) {
        if (leaking(t)) {
            return CreateStyle.Header.RED;
        }
        if (thermometer) {
            return warning(t) ? CreateStyle.Header.AMBER : CreateStyle.Header.SLATE;
        }
        return !on ? CreateStyle.Header.GRAY : warning(t) ? CreateStyle.Header.AMBER : CreateStyle.Header.SLATE;
    }

    private int footerLamp(ThermostatBlockEntity t) {
        if (leaking(t)) {
            return CreateStyle.LAMP_RED;
        }
        if (thermometer) {
            return warning(t) ? CreateStyle.LAMP_AMBER : CreateStyle.LAMP_BLUE;
        }
        return !on ? LAMP_GREY : warning(t) ? CreateStyle.LAMP_AMBER : CreateStyle.LAMP_GREEN;
    }

    /** Whether it is heat (rather than cold) that leaves the room. */
    private static boolean heatLeaving(ThermostatBlockEntity t) {
        if (t.mode() == ThermostatBlockEntity.Mode.COOLING) {
            return false;
        }
        return t.mode() == ThermostatBlockEntity.Mode.HEATING || Float.isNaN(t.averageC()) || Float.isNaN(t.naturalC())
                || t.averageC() >= t.naturalC();
    }

    /** The worst escape as a sentence, or null. */
    @Nullable
    private static Component escapeLine(ThermostatBlockEntity t) {
        if (t.escapes().isEmpty()) {
            return null;
        }
        RoomEscapes.Escape worst = t.escapes().get(0);
        return Lang.component(worst.langKey(heatLeaving(t)), worst.size());
    }

    /** The footer's sentence: what the room is doing, or what is short. */
    private Component statusLine(ThermostatBlockEntity t) {
        if (thermometer) {
            if (leaking(t)) {
                return escapeLine(t);
            }
            return Lang.component(t.thermostatPeers() > 0 ? "thermostat.screen.footer.thermometer"
                    : "thermostat.screen.footer.thermometer_alone", t.ventersNear());
        }
        if (leaking(t) && hasShiftDown()) {
            // Where the air gets out, only on request (Shift, like sneaking with goggles): the status stays readable.
            return escapeLine(t);
        }
        if (!on) {
            return Lang.component("thermostat.screen.footer.off");
        }
        String shortfall = t.shortfallScreenKey();
        if (shortfall != null) {
            return Lang.component(shortfall.equals("thermostat.screen.short_steam") ? "thermostat.tip.short_steam" : "thermostat.tip.short_radiators");
        }
        if (t.heaters() == 0 && t.motors() == 0) {
            return Lang.component("thermostat.screen.footer.nothing");
        }
        String now = ThermostatDial.format(t.actualC(), fahrenheit), set = ThermostatDial.format(setpointC, fahrenheit);
        switch (t.detail()) {
            case TURBO_HEATING -> {
                return Lang.component("thermostat.screen.footer.turbo_heating", now, set);
            }
            case TURBO_COOLING -> {
                return Lang.component("thermostat.screen.footer.turbo_cooling", now, set);
            }
            case COOLING_EASED -> {
                return Lang.component("thermostat.screen.footer.cooling_eased", now, set);
            }
            case HEATING_EASED -> {
                return Lang.component("thermostat.screen.footer.heating_eased", now, set);
            }
            case NONE -> {
            }
        }
        return switch (t.mode()) {
            case OFF -> Lang.component("thermostat.screen.footer.off");
            case IDLE -> t.atSetting() ? Lang.component("thermostat.screen.footer.idle", now)
                    : Lang.component("thermostat.screen.footer.idle_off", now, set);
            // At (or past) the setting the air still has to keep coming to hold it: say so, never "cooling to" a
            // higher figure than the room reads (or "warming to" a lower one).
            case HEATING -> Lang.component(reached(t, true) ? "thermostat.screen.footer.heating_hold"
                    : "thermostat.screen.footer.heating", now, set);
            case COOLING -> Lang.component(reached(t, false) ? "thermostat.screen.footer.cooling_hold"
                    : "thermostat.screen.footer.cooling", now, set);
            case VENTILATING -> Lang.component("thermostat.screen.footer.ventilating", set);
        };
    }

    /** Whether the room already reads the setting (within a quarter degree) from the side it is driven toward. */
    private boolean reached(ThermostatBlockEntity t, boolean heating) {
        float now = t.actualC();
        if (Float.isNaN(now)) {
            return false;
        }
        return heating ? now >= setpointC - 0.25f : now <= setpointC + 0.25f;
    }

    /** How hard the room's hearths and HVAC units work together, 0..1 (computed by the thermostat from their output). */
    private static double effort(ThermostatBlockEntity t) {
        return t.mode() == ThermostatBlockEntity.Mode.HEATING || t.mode() == ThermostatBlockEntity.Mode.COOLING ? t.effort() : 0;
    }

    private double scaled(float c) {
        if (Float.isNaN(c)) {
            return 0;
        }
        return fahrenheit ? AirconMotorUnit.toFahrenheit(c) : c;
    }

    private String symbol() {
        return fahrenheit ? "°F" : "°C";
    }

    /** The odometer card: room, set and outside temperature, over the effort's glow line. */
    private void drawDrums(GuiGraphics g, ThermostatBlockEntity t, int l, int tp) {
        CreateStyle.sunken(g, l + DRUMS_X0, tp + DRUMS_Y0, l + DRUMS_X1, tp + DRUMS_Y1);
        double room = Math.round(scaled(t.actualC()) * 10) / 10.0;
        double set = Math.round(scaled(setpointC) * 10) / 10.0;
        double out = Math.round(scaled(t.naturalC()));
        if (Double.isNaN(roomShown)) {
            roomShown = room;
            setShown = set;
            outShown = out;
        }
        roomShown = CreateStyle.settle(roomShown, room, 0.12f, 0.1);
        setShown = CreateStyle.settle(setShown, set, 0.2f, 0.1);
        outShown = CreateStyle.settle(outShown, out, 0.12f, 1);

        // Room and set to a tenth; outside in whole degrees (three drums: up to 140 F fits).
        int wide = CreateStyle.signedDrumsWidth(4, 1), narrow = CreateStyle.signedDrumsWidth(3, 0);
        drumCaption(g, "thermostat.screen.drum.room", l + ROOM_X, wide, tp);
        drumCaption(g, "thermostat.screen.drum.set", l + SET_X, wide, tp);
        drumCaption(g, "thermostat.screen.drum.outside", l + OUT_X, narrow, tp);
        CreateStyle.signedDrums(g, font, l + ROOM_X, tp + DRUM_Y, roomShown * 10, 4, 1);
        CreateStyle.signedDrums(g, font, l + SET_X, tp + DRUM_Y, setShown * 10, 4, 1);
        CreateStyle.signedDrums(g, font, l + OUT_X, tp + DRUM_Y, outShown, 3, 0);
        CreateStyle.glowLine(g, l + DRUMS_X0 + 5, l + DRUMS_X1 - 5, tp + GLOW_Y, on ? effort(t) : 0);
    }

    private void drumCaption(GuiGraphics g, String key, int x, int w, int tp) {
        String text = Lang.component(key).getString() + " " + symbol();
        CreateStyle.fitCentered(g, font, text, x + w / 2.0, tp + DRUMS_Y0 + 3, w + 4, CreateStyle.CAPTION, false);
    }

    /** The dial: the block's scale, coloured cold to hot, the room's hand and the target's. */
    private void drawDial(GuiGraphics g, ThermostatBlockEntity t, int l, int tp, float partialTick) {
        CreateStyle.sunken(g, l + DIAL_X0, tp + DIAL_Y0, l + DIAL_X1, tp + DIAL_Y1);
        double cx = dialCx(), cy = dialCy();
        CreateStyle.disc(g, cx, cy, DIAL_R + 2, DIAL_RIM);
        CreateStyle.disc(g, cx, cy, DIAL_R, DIAL_FACE);
        for (int c = (int) Math.ceil(ThermostatDial.MIN_C / 5) * 5; c <= ThermostatDial.MAX_C; c += 5) {
            double rad = Math.toRadians((ThermostatDial.CENTRE_C - c) * ThermostatDial.DEG_PER_C);
            boolean major = c % 20 == 0;
            int colour = heatColour(c);
            for (double d = DIAL_R - (major ? 7 : 4); d < DIAL_R - 1; d += 0.5) {
                CreateStyle.dot(g, cx - Math.sin(rad) * d, cy - Math.cos(rad) * d, colour);
                if (major) {
                    CreateStyle.dot(g, cx - Math.sin(rad) * d + Math.cos(rad), cy - Math.cos(rad) * d - Math.sin(rad), colour);
                }
            }
            if (major) {
                String label = String.valueOf(Math.round(fahrenheit ? AirconMotorUnit.toFahrenheit(c) : c));
                double r = DIAL_R - 15;
                CreateStyle.fitCentered(g, font, label, cx - Math.sin(rad) * r, cy - Math.cos(rad) * r - 4, 18, CreateStyle.CAPTION, false);
            }
        }
        CreateStyle.fitCentered(g, font, symbol(), cx, cy + 12, 16, CreateStyle.DIM, false);
        float time = minecraft.level.getGameTime() + partialTick;
        hand(g, cx, cy, ThermostatDial.pointerDegrees(t.actualC(), time), DIAL_R - 12, CreateStyle.BRIGHT);
        hand(g, cx, cy, ThermostatDial.pointerDegrees(setpointC, 0f), DIAL_R - 4, on ? TARGET : 0xFF8A4A44);
        CreateStyle.disc(g, cx, cy, 2.5, 0xFFB8BCC2);
    }

    /** A hand from the dial's centre, {@code degrees} from straight up (positive = left). */
    private static void hand(GuiGraphics g, double cx, double cy, float degrees, double length, int colour) {
        double rad = Math.toRadians(degrees);
        CreateStyle.line(g, cx - 1, cy - 1, cx - Math.sin(rad) * length - 1, cy - Math.cos(rad) * length - 1, colour);
    }

    /** The dial's colours: blue cold, green mild, amber warm, red hot. */
    private static int heatColour(int c) {
        int[][] stops = {{-20, 0x4A8CFF}, {5, 0x5CC8FF}, {18, 0x7DFF8A}, {30, 0xFFB238}, {55, 0xFF4A3A}};
        if (c <= stops[0][0]) {
            return 0xFF000000 | stops[0][1];
        }
        for (int i = 1; i < stops.length; i++) {
            if (c <= stops[i][0]) {
                float f = (c - stops[i - 1][0]) / (float) (stops[i][0] - stops[i - 1][0]);
                return 0xFF000000 | mix(stops[i - 1][1], stops[i][1], f);
            }
        }
        return 0xFF000000 | stops[stops.length - 1][1];
    }

    private static int mix(int a, int b, float f) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * f);
        int gg = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * f);
        int bb = Math.round((a & 255) + ((b & 255) - (a & 255)) * f);
        return r << 16 | gg << 8 | bb;
    }

    /** The RTI LCD: what serves the room, name left, value right; dim ink while switched off. */
    private void drawLcd(GuiGraphics g, ThermostatBlockEntity t, int l, int tp) {
        int x0 = l + LCD_X0, y0 = tp + LCD_Y0, x1 = l + LCD_X1, y1 = tp + LCD_Y1;
        CreateStyle.lcd(g, x0, y0, x1, y1, true, false);
        List<String[]> rows = new ArrayList<>();
        List<Integer> inks = new ArrayList<>();
        var room = t.room();
        if (room.known()) {
            rows.add(new String[]{"thermostat.screen.row.room", Lang.component("thermostat.screen.val.blocks", room.airBlocks()).getString()});
            inks.add(INK);
            boolean outside = RoomEscapes.anyOutside(t.escapes()), sealed = RoomEscapes.anySealed(t.escapes());
            String leakText = outside ? Lang.component("thermostat.screen.val.outside").getString()
                    : sealed ? Lang.component("thermostat.screen.val.next_room").getString()
                    : Lang.component(room.majorLeak() ? "thermostat.screen.val.major" : "thermostat.screen.val.faces", room.leakFaces()).getString();
            if (t.rescanSecs() > 0) {
                // When the room is looked at again: a hole just closed clears then.
                leakText = Lang.component("thermostat.screen.val.recheck", leakText, t.rescanSecs()).getString();
            }
            rows.add(new String[]{"thermostat.screen.row.leaks", leakText});
            inks.add(outside ? CreateStyle.LCD_INK_FAULT : sealed || room.majorLeak() ? CreateStyle.LCD_INK_WARN : INK);
        }
        // Only while something moves the room's numbers, and saying what: a door counting down its grace (amber), then
        // the air catching up with the change, as a percentage that climbs (plain ink: nothing to fix).
        if (t.doorGraceSecs() > 0) {
            rows.add(new String[]{"thermostat.screen.row.status", Lang.component("thermostat.screen.val.door_grace", t.doorGraceSecs()).getString()});
            inks.add(CreateStyle.LCD_INK_WARN);
        } else if (t.mixPercent() < 100) {
            rows.add(new String[]{"thermostat.screen.row.status", Lang.component("thermostat.screen.val.mixing", t.mixPercent() + "%").getString()});
            inks.add(INK);
        }
        if (thermometer) {
            // A sensor: what it reads, its room's mean, its network and the venters it steers.
            rows.add(new String[]{"thermostat.screen.row.here", ThermostatDial.format(t.actualC(), fahrenheit)});
            inks.add(INK);
            rows.add(new String[]{"thermostat.screen.row.average", ThermostatDial.format(t.averageC(), fahrenheit)});
            inks.add(INK);
            rows.add(new String[]{"thermostat.screen.row.target", ThermostatDial.format(setpointC, fahrenheit)});
            inks.add(t.thermostatPeers() > 0 ? INK : INK_DIM);
            rows.add(new String[]{"thermostat.screen.row.network", networkValue(t)});
            inks.add(t.roomsCold() + t.roomsWarm() > 0 ? CreateStyle.LCD_INK_WARN : INK);
            rows.add(new String[]{"thermostat.screen.row.venters", String.valueOf(t.ventersNear())});
            inks.add(INK);
            drawRows(g, rows, inks, x0, y0, x1);
            return;
        }
        boolean shortHeat = t.shortfallScreenKey() != null;
        rows.add(new String[]{"thermostat.screen.row.heaters", t.heaters() + " @ " + Math.round(t.throttle() * 100) + "%"});
        inks.add(shortHeat ? CreateStyle.LCD_INK_WARN : INK);
        rows.add(new String[]{"thermostat.screen.row.steam", String.format(Locale.ROOT, "%.1f", t.steam()) + " mB/t ~" + Math.round(t.su()) + " SU"});
        inks.add("thermostat.screen.short_steam".equals(t.shortfallScreenKey()) ? CreateStyle.LCD_INK_WARN : INK);
        rows.add(new String[]{"thermostat.screen.row.ac", t.motorsOn() + "/" + t.motors() + " " + Lang.component("thermostat.on").getString()});
        inks.add(INK);
        // Every unit serving the zone together: what they draw, and that as a share of what they could draw (the work
        // bar's own rule: two units at a fifth each read a fifth, not "all they have").
        String draw = Math.round(t.watts()) + " W";
        if (t.maxWatts() > 1f) {
            draw += "  " + Math.round(Math.min(1f, t.watts() / t.maxWatts()) * 100) + "%";
        }
        rows.add(new String[]{"thermostat.screen.row.draw", draw});
        inks.add(INK);
        if (t.peers() > 0) {
            rows.add(new String[]{"thermostat.screen.row.sync", (t.peers() + 1) + "  " + ThermostatDial.format(t.averageC(), fahrenheit)});
            inks.add(CreateStyle.LCD_INK_LIVE);
        }
        if (t.networkRooms() > 1 && rows.size() < 7) {
            rows.add(new String[]{"thermostat.screen.row.network", networkValue(t)});
            inks.add(t.roomsCold() + t.roomsWarm() > 0 ? CreateStyle.LCD_INK_WARN : INK);
        }
        drawRows(g, rows, inks, x0, y0, x1);
    }

    /** "3: 1v 0^": rooms in the network, how many too cold (v) and too warm (^). */
    private static String networkValue(ThermostatBlockEntity t) {
        return t.networkRooms() + ": " + t.roomsCold() + "v " + t.roomsWarm() + "^";
    }

    private void drawRows(GuiGraphics g, List<String[]> rows, List<Integer> inks, int x0, int y0, int x1) {
        int ix0 = x0 + 5, ix1 = x1 - 5, iy0 = y0 + 5;
        for (int i = 0; i < Math.min(7, rows.size()); i++) {
            int y = iy0 + 3 + i * 10;
            String name = Lang.component(rows.get(i)[0]).getString();
            VisorText.drawGui(g, font, name, ix0 + 3, y, INK_DIM, SHADOW);
            String value = rows.get(i)[1];
            int room0 = ix1 - ix0 - 9 - font.width(name);
            float scale = Math.min(1f, room0 / (float) Math.max(1, font.width(value)));
            g.pose().pushPose();
            g.pose().translate(ix1 - 3 - font.width(value) * scale, y + (1 - scale) * 4, 0);
            g.pose().scale(scale, scale, 1f);
            VisorText.drawGui(g, font, value, 0, 0, on || thermometer ? inks.get(i) : INK_DIM, SHADOW);
            g.pose().popPose();
        }
    }

    /** The identity rows: the label window, then CONTROL / SENSOR (thermostat or auxiliary thermometer). */
    private void drawIdentity(GuiGraphics g, int l, int tp, int mx, int my) {
        CreateStyle.sunken(g, l + ID_X0, tp + ID_Y0, l + ID_X1, tp + ID_Y1);
        CreateStyle.fitLeft(g, font, Lang.component("thermostat.screen.label").getString(), l + ID_X0 + 4, tp + ID_Y0 + 4,
                CAPTION_W, CreateStyle.CAPTION, false);
        CreateStyle.sunken(g, l + LABEL_X, tp + ID_Y0 + 2, l + LABEL_X + LABEL_W, tp + ID_Y1 - 2);

        CreateStyle.sunken(g, l + ID_X0, tp + ROLE_Y0, l + ID_X1, tp + ROLE_Y1);
        CreateStyle.fitLeft(g, font, Lang.component("thermostat.screen.role").getString(), l + ID_X0 + 4, tp + ROLE_Y0 + 4,
                CAPTION_W, CreateStyle.CAPTION, false);
        String[] roles = {"thermostat.screen.role.control", "thermostat.screen.role.sensor"};
        for (int i = 0; i < 2; i++) {
            int x = l + ROLE_X + i * ROLE_STEP, y = tp + ROLE_Y0 + 2;
            CreateStyle.segment(g, font, x, y, ROLE_W, ROLE_H, Lang.component(roles[i]).getString(), thermometer == (i == 1),
                    CreateStyle.in(mx, my, x, y, ROLE_W, ROLE_H));
        }
    }

    /** The checkbox's label: wrapped into the space left of the scale toggle, two lines, shrunk only if it must. */
    private void drawCheckLabel(GuiGraphics g, int x, int y, int width) {
        Component text = Lang.component("thermostat.screen.ignore_network_doors");
        var lines = font.split(text, width);
        float scale = lines.size() <= 2 ? 1f : 0.75f;
        if (scale < 1f) {
            lines = font.split(text, (int) (width / scale));
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);
        int ly = 0;
        for (var line : lines) {
            g.drawString(font, line, 0, ly, CreateStyle.TEXT_DARK, false);
            ly += 9;
        }
        g.pose().popPose();
    }

    /** The control card: OFF / ON, the SET window with - / +, the °C / °F toggle; a sensor has its checkbox and the scale. */
    private void drawControls(GuiGraphics g, ThermostatBlockEntity t, int l, int tp, int mx, int my) {
        CreateStyle.card(g, l + CARD_X0, tp + CARD_Y0, CARD_X1 - CARD_X0, CARD_Y1 - CARD_Y0);
        if (thermometer) {
            int bx = l + CHECK_X, by = tp + CHECK_Y;
            boolean hover = in(mx, my, CHECK_X - 1, CHECK_Y - 1, SCALE_X - CHECK_X - 4, 20);
            g.fill(bx, by, bx + CHECK_S, by + CHECK_S, 0xFF5A5854);
            g.fill(bx + 1, by + 1, bx + CHECK_S - 1, by + CHECK_S - 1, hover ? 0xFFF4F2EE : 0xFFE4E2DE);
            if (ignoreNetworkDoors) {
                // A tick mark.
                int ink = 0xFF2E7D32;
                g.fill(bx + 2, by + 4, bx + 3, by + 6, ink);
                g.fill(bx + 3, by + 5, bx + 4, by + 7, ink);
                g.fill(bx + 4, by + 4, bx + 5, by + 6, ink);
                g.fill(bx + 5, by + 3, bx + 6, by + 5, ink);
                g.fill(bx + 6, by + 2, bx + 7, by + 4, ink);
            }
            drawCheckLabel(g, bx + CHECK_S + 4, by, SCALE_X - CHECK_X - CHECK_S - 10);
            CreateStyle.toggle(g, font, l + SCALE_X, tp + CTRL_Y, SCALE_W, CTRL_H, "°C", "°F", fahrenheit,
                    in(mx, my, SCALE_X, CTRL_Y, SCALE_W, CTRL_H));
            caption(g, "thermostat.screen.caption.scale", l + SCALE_X + SCALE_W / 2, SCALE_W + 6);
            return;
        }
        CreateStyle.toggle(g, font, l + POWER_X, tp + CTRL_Y, POWER_W, CTRL_H, Lang.component("thermostat.off").getString(),
                Lang.component("thermostat.on").getString(), on, in(mx, my, POWER_X, CTRL_Y, POWER_W, CTRL_H));
        caption(g, "thermostat.screen.caption.power", l + POWER_X + POWER_W / 2, POWER_W + 6);

        CreateStyle.segment(g, font, l + MINUS_X, tp + CTRL_Y, STEP_W, CTRL_H, "-", false, in(mx, my, MINUS_X, CTRL_Y, STEP_W, CTRL_H));
        CreateStyle.segment(g, font, l + PLUS_X, tp + CTRL_Y, STEP_W, CTRL_H, "+", false, in(mx, my, PLUS_X, CTRL_Y, STEP_W, CTRL_H));
        CreateStyle.sunken(g, l + WIN_X0, tp + CTRL_Y, l + WIN_X1, tp + CTRL_Y + CTRL_H);
        CreateStyle.fitCentered(g, font, ThermostatDial.format(setpointC, fahrenheit), l + (WIN_X0 + WIN_X1) / 2.0, tp + CTRL_Y + 3,
                WIN_X1 - WIN_X0 - 4, on ? CreateStyle.BRIGHT : CreateStyle.DIM, false);
        caption(g, "thermostat.screen.drum.set", l + (WIN_X0 + WIN_X1) / 2, WIN_X1 - WIN_X0);

        CreateStyle.toggle(g, font, l + SCALE_X, tp + CTRL_Y, SCALE_W, CTRL_H, "°C", "°F", fahrenheit,
                in(mx, my, SCALE_X, CTRL_Y, SCALE_W, CTRL_H));
        caption(g, "thermostat.screen.caption.scale", l + SCALE_X + SCALE_W / 2, SCALE_W + 6);
    }

    /** Every HVAC unit serving the zone has TURBO on (and there is at least one). */
    private static boolean turboAll(ThermostatBlockEntity t) {
        return t.motors() > 0 && t.turboUnits() >= t.motors();
    }

    /** Some of the zone's units have TURBO on and some not (each was switched on its own panel). */
    private static boolean turboSome(ThermostatBlockEntity t) {
        return t.turboUnits() > 0 && t.turboUnits() < t.motors();
    }

    /**
     * TURBO for the zone: the same switch as on each HVAC unit's panel, so ON here turns it on at every unit serving the
     * zone and a unit switched at its own panel shows here. Between the caption and OFF / ON: what it is doing.
     */
    private void drawTurbo(GuiGraphics g, ThermostatBlockEntity t, int l, int tp, int mx, int my) {
        CreateStyle.sunken(g, l + CARD_X0, tp + TURBO_Y0, l + CARD_X1, tp + TURBO_Y1);
        boolean some = turboPending == null && turboSome(t);
        boolean lit = turboPending != null ? turboPending : turboAll(t);
        CreateStyle.fitLeft(g, font, Lang.component("aircon.ui.turbo").getString(), l + CARD_X0 + 4, tp + TURBO_Y0 + 4, 40,
                lit || some ? CreateStyle.BRIGHT : CreateStyle.CAPTION, false);
        String state;
        int ink = CreateStyle.DIM;
        if (thermometer) {
            state = Lang.component("thermostat.screen.turbo.sensor").getString();
        } else if (t.motors() == 0) {
            state = Lang.component("thermostat.screen.turbo.none").getString();
        } else if (some) {
            state = Lang.component("thermostat.screen.turbo.some", t.turboUnits(), t.motors()).getString();
            ink = CreateStyle.LAMP_AMBER;
        } else if (!lit) {
            state = Lang.component("aircon.ui.turbo.off").getString();
        } else if (!on) {
            state = Lang.component("thermostat.screen.turbo.waiting").getString();
        } else if (t.turboVenters() > 0) {
            state = Lang.component("aircon.ui.turbo.boosting", t.turboVenters()).getString();
            ink = CreateStyle.LAMP_AMBER;
        } else {
            state = Lang.component("aircon.ui.turbo.holding").getString();
            ink = CreateStyle.LAMP_GREEN;
        }
        int stateX = CARD_X0 + 48;
        CreateStyle.fitLeft(g, font, state, l + stateX, tp + TURBO_Y0 + 4, (thermometer ? CARD_X1 - 4 : TURBO_X - 4) - stateX, ink, false);
        if (thermometer) {
            return;
        }
        String[] keys = {"aircon.ui.off", "aircon.ui.on"};
        for (int i = 0; i < 2; i++) {
            int x = l + TURBO_X + i * TURBO_STEP, y = tp + TURBO_Y0 + 2;
            CreateStyle.segment(g, font, x, y, TURBO_W, TURBO_H, Lang.component(keys[i]).getString(), !some && lit == (i == 1),
                    CreateStyle.in(mx, my, x, y, TURBO_W, TURBO_H));
        }
    }

    private void caption(GuiGraphics g, String key, int centerX, int maxWidth) {
        CreateStyle.fitCentered(g, font, Lang.component(key).getString(), centerX, top() + CARD_Y1 - 13, maxWidth,
                CreateStyle.TEXT_DARK, false);
    }

    @Nullable
    private Component tooltip(ThermostatBlockEntity t, int mx, int my) {
        if (in(mx, my, ROLE_X, ROLE_Y0, ROLE_STEP + ROLE_W, ROLE_Y1 - ROLE_Y0)) {
            return Lang.component("thermostat.screen.role_tooltip");
        }
        if (thermometer && in(mx, my, CHECK_X - 1, CHECK_Y - 1, SCALE_X - CHECK_X - 4, 20)) {
            return Lang.component("thermostat.screen.ignore_network_doors_tooltip");
        }
        if (thermometer && in(mx, my, CARD_X0, CARD_Y0, CARD_X1 - CARD_X0, CARD_Y1 - CARD_Y0)
                && !in(mx, my, SCALE_X, CTRL_Y, SCALE_W, CTRL_H)) {
            return Lang.component("thermostat.screen.thermometer_card");
        }
        if (in(mx, my, LABEL_X, ID_Y0, LABEL_W, ID_Y1 - ID_Y0)) {
            return Lang.component("thermostat.screen.label_tooltip");
        }
        if (in(mx, my, LCD_X0, LCD_Y0, LCD_X1 - LCD_X0, LCD_Y1 - LCD_Y0) && !t.escapes().isEmpty()) {
            Component line = escapeLine(t);
            for (int i = 1; i < t.escapes().size(); i++) {
                RoomEscapes.Escape e = t.escapes().get(i);
                line = line.copy().append("\n").append(Lang.component(e.langKey(heatLeaving(t)), e.size()));
            }
            return line;
        }
        if (in(mx, my, CARD_X0, TURBO_Y0, CARD_X1 - CARD_X0, TURBO_Y1 - TURBO_Y0)) {
            return Lang.component(thermometer ? "thermostat.tip.turbo_sensor" : "thermostat.tip.turbo", fahrenheit ? "0.5 °F" : "0.25 °C");
        }
        if (overDial(mx, my)) {
            return Lang.component("thermostat.tip.dial");
        }
        if (in(mx, my, POWER_X, CTRL_Y, POWER_W, CTRL_H)) {
            return Lang.component("thermostat.tip.power");
        }
        if (in(mx, my, MINUS_X, CTRL_Y, PLUS_X + STEP_W - MINUS_X, CTRL_H)
                || in(mx, my, SET_X - 2, DRUM_Y - 12, CreateStyle.signedDrumsWidth(4, 1) + 4, CreateStyle.DRUM_H + 14)) {
            return Lang.component("thermostat.screen.set_tooltip", ThermostatDial.format(ThermostatDial.MIN_SET_C, fahrenheit),
                    ThermostatDial.format(ThermostatDial.MAX_SET_C, fahrenheit));
        }
        if (in(mx, my, SCALE_X, CTRL_Y, SCALE_W, CTRL_H)) {
            return Lang.component("thermostat.screen.units_tooltip");
        }
        if (in(mx, my, DRUMS_X0, GLOW_Y - 3, DRUMS_X1 - DRUMS_X0, 7)) {
            double effort = effort(t);
            return effort >= 0.98 ? Lang.component("thermostat.screen.effort_tooltip_full")
                    : Lang.component("thermostat.screen.effort_tooltip", Math.round(effort * 100));
        }
        int l = left(), tp = top();
        if (CreateStyle.overSlot(mx, my, l, tp, EXTRA)) {
            return statusLine(t);
        }
        if (CreateStyle.overDone(mx, my, l, tp, EXTRA)) {
            return Lang.component("inverter.cee_screen.done");
        }
        return null;
    }

    /** The footer's own tooltips (the MAP tab shows everything else in its info strip). */
    @Nullable
    private Component footerTooltip(ThermostatBlockEntity t, int mx, int my) {
        if (tab == 1 && in(mx, my, MAP_X0, DOORS_Y0, MAP_X1 - MAP_X0, DOORS_Y1 - DOORS_Y0)) {
            return Lang.component(thermometer ? "thermostat.tip.doors_sensor" : "thermostat.tip.doors", AutoDoors.CLOSE_AFTER_TICKS / 20);
        }
        if (CreateStyle.overSlot(mx, my, left(), top(), EXTRA)) {
            return statusLine(t);
        }
        if (CreateStyle.overDone(mx, my, left(), top(), EXTRA)) {
            return Lang.component("inverter.cee_screen.done");
        }
        return null;
    }

    // --- the MAP tab ---

    private static final int ROOM_HOME = 0xFF5FB86A, ROOM_ZONE = 0xFF3F8F4C, ROOM_OTHER = 0xFF4A6FA0, ROOM_FREE = 0xFFB08A3C,
            ROOM_PASSIVE = 0xFF55555C;
    /** Doors: shut = yellow (a seal); open = red (a leak), blinking during its grace before the air starts to pass. */
    private static final int DOOR_SHUT = 0xFFFFD84A, DOOR_OPEN = 0xFFFF3A2A;

    /** Storey arrows at the bar's left, the in-world highlight key at its right. */
    private static final int DOWN_X = MAP_X0 + 3, UP_X = DOWN_X + ARROW_W + 2, HL_X = MAP_X1 - 3 - HL_W;
    private static final int LEAK_SKY = 0xFFFF3A2A, LEAK_HUGE = 0xFFFF9A2A;

    /** The leak on the shown storey at the map cell under the mouse, or null. */
    @Nullable
    private ThermostatMapPacket.Leak leakAt(ThermostatMapPacket map, MapView v, double mx, double my) {
        int[] cell = cellAt(v, mx, my);
        if (cell == null) {
            return null;
        }
        for (ThermostatMapPacket.Leak leak : map.leaks()) {
            if (leak.cell().getY() == layerY && leak.cell().getX() == cell[0] && leak.cell().getZ() == cell[1]) {
                return leak;
            }
        }
        return null;
    }

    private static int roomColour(ThermostatMapPacket.Kind kind) {
        return switch (kind) {
            case HOME -> ROOM_HOME;
            case ZONE -> ROOM_ZONE;
            case OTHER -> ROOM_OTHER;
            case FREE -> ROOM_FREE;
            case PASSIVE -> ROOM_PASSIVE;
        };
    }

    private static int deviceColour(ThermostatMapPacket.DeviceType type) {
        return switch (type) {
            case THERMOSTAT -> 0xFFFFFFFF;
            case THERMOMETER -> 0xFF9FE8FF;
            case VENTER -> 0xFF5CC8FF;
            case HEARTH -> 0xFFFF8A3A;
            case OTHER -> 0xFFC8C8C8;
        };
    }

    /** How the shown storey maps onto the map panel: the world column at its top left, the cell size, the screen origin. */
    private record MapView(int minX, int minZ, int cols, int rows, int cell, int ox, int oy) {
        int sx(int x) {
            return ox + (x - minX) * cell;
        }

        int sy(int z) {
            return oy + (z - minZ) * cell;
        }

        boolean shows(int x, int z) {
            return x >= minX && x < minX + cols && z >= minZ && z < minZ + rows;
        }
    }

    private static boolean onLayer(ThermostatMapPacket.Room r, int y) {
        return y >= r.min().getY() && y < r.min().getY() + r.sy();
    }

    /** The view of the storey {@link #layerY}: every room and door on it fitted into the panel, north up. */
    private MapView mapView(ThermostatMapPacket map) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (ThermostatMapPacket.Room r : map.rooms()) {
            if (!onLayer(r, layerY)) {
                continue;
            }
            minX = Math.min(minX, r.min().getX());
            maxX = Math.max(maxX, r.min().getX() + r.sx() - 1);
            minZ = Math.min(minZ, r.min().getZ());
            maxZ = Math.max(maxZ, r.min().getZ() + r.sz() - 1);
        }
        for (ThermostatMapPacket.Door d : map.doors()) {
            if (d.pos().getY() == layerY) {
                minX = Math.min(minX, d.pos().getX());
                maxX = Math.max(maxX, d.pos().getX());
                minZ = Math.min(minZ, d.pos().getZ());
                maxZ = Math.max(maxZ, d.pos().getZ());
            }
        }
        if (minX > maxX) {
            minX = maxX = pos.getX();
            minZ = maxZ = pos.getZ();
        }
        int aw = MAP_X1 - MAP_X0 - 6, ah = MAP_Y1 - MAP_Y0 - 6;
        int cols = maxX - minX + 1, rows = maxZ - minZ + 1;
        int cell = Mth.clamp(Math.min(aw / cols, ah / rows), 1, 8);
        if (cols * cell > aw) {
            cols = aw / cell; // wider than the panel: keep the part around the thermostat
            minX = Mth.clamp(pos.getX() - cols / 2, minX, maxX - cols + 1);
        }
        if (rows * cell > ah) {
            rows = ah / cell;
            minZ = Mth.clamp(pos.getZ() - rows / 2, minZ, maxZ - rows + 1);
        }
        int ox = left() + MAP_X0 + 3 + (aw - cols * cell) / 2, oy = top() + MAP_Y0 + 3 + (ah - rows * cell) / 2;
        return new MapView(minX, minZ, cols, rows, cell, ox, oy);
    }

    /** The lowest and highest storey any shown room reaches. */
    private static int[] layerRange(ThermostatMapPacket map) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (ThermostatMapPacket.Room r : map.rooms()) {
            lo = Math.min(lo, r.min().getY());
            hi = Math.max(hi, r.min().getY() + r.sy() - 1);
        }
        return lo > hi ? new int[]{Integer.MIN_VALUE / 2, Integer.MAX_VALUE / 2} : new int[]{lo, hi};
    }

    /** The world column (x, z) under the mouse, or null off the map. */
    private static int @Nullable [] cellAt(MapView v, double mx, double my) {
        if (mx < v.ox() || my < v.oy()) {
            return null;
        }
        int x = v.minX() + (int) ((mx - v.ox()) / v.cell()), z = v.minZ() + (int) ((my - v.oy()) / v.cell());
        return v.shows(x, z) ? new int[]{x, z} : null;
    }

    /** The room under the mouse on the shown storey, or null. */
    @Nullable
    private ThermostatMapPacket.Room roomAt(ThermostatMapPacket map, MapView v, double mx, double my) {
        int[] cell = cellAt(v, mx, my);
        if (cell == null) {
            return null;
        }
        for (ThermostatMapPacket.Room r : map.rooms()) {
            if (r.has(cell[0], layerY, cell[1])) {
                return r;
            }
        }
        return null;
    }

    @Nullable
    private ThermostatMapPacket.Door doorAt(ThermostatMapPacket map, MapView v, double mx, double my) {
        int[] cell = cellAt(v, mx, my);
        if (cell == null) {
            return null;
        }
        for (ThermostatMapPacket.Door d : map.doors()) {
            if (d.pos().getY() == layerY && d.pos().getX() == cell[0] && d.pos().getZ() == cell[1]) {
                return d;
            }
        }
        return null;
    }

    /** The MAP tab: the storey bar, the floor plan, and the strip that says what is under the mouse. */
    private void drawMap(GuiGraphics g, int l, int tp, int mx, int my) {
        ThermostatMapPacket map = ThermostatMapClient.mapFor(pos);
        // Storey bar: arrows either side of "Storey Y 64" (bright on the thermostat's own reading storey).
        CreateStyle.sunken(g, l + MAP_X0, tp + LAYER_Y0, l + MAP_X1, tp + LAYER_Y1);
        int ky = tp + LAYER_Y0 + 2, kh = LAYER_Y1 - LAYER_Y0 - 4;
        boolean overDown = in(mx, my, DOWN_X, LAYER_Y0 + 2, ARROW_W, kh);
        boolean overUp = in(mx, my, UP_X, LAYER_Y0 + 2, ARROW_W, kh);
        CreateStyle.key(g, font, l + DOWN_X, ky, ARROW_W, kh, "", false, overDown, 0);
        CreateStyle.arrow(g, l + DOWN_X + ARROW_W / 2, ky + kh / 2, 3, -1, CreateStyle.TEXT_DARK);
        CreateStyle.key(g, font, l + UP_X, ky, ARROW_W, kh, "", false, overUp, 0);
        CreateStyle.arrow(g, l + UP_X + ARROW_W / 2, ky + kh / 2, 3, 1, CreateStyle.TEXT_DARK);
        int labelX0 = UP_X + ARROW_W + 4, labelX1 = HL_X - 4;
        CreateStyle.fitCentered(g, font, Lang.component("thermostat.screen.map.storey", layerY).getString(),
                l + (labelX0 + labelX1) / 2.0, tp + LAYER_Y0 + 4, labelX1 - labelX0,
                layerY == pos.getY() - 1 ? CreateStyle.BRIGHT : CreateStyle.CAPTION, false);
        boolean highlight = ThermostatMapClient.overlayOn(pos);
        CreateStyle.key(g, font, l + HL_X, ky, HL_W, kh, Lang.component("thermostat.screen.map.highlight").getString(),
                highlight, in(mx, my, HL_X, LAYER_Y0 + 2, HL_W, kh), 12);
        CreateStyle.lamp(g, l + HL_X + 3, ky + (kh - 7) / 2, 7, CreateStyle.LAMP_RED, highlight);
        drawAutoDoors(g, l, tp, mx, my);

        CreateStyle.sunken(g, l + MAP_X0, tp + MAP_Y0, l + MAP_X1, tp + MAP_Y1);
        CreateStyle.sunken(g, l + MAP_X0, tp + INFO_Y0, l + MAP_X1, tp + INFO_Y1);
        int infoW = MAP_X1 - MAP_X0 - 8;
        if (map == null) {
            CreateStyle.fitCentered(g, font, Lang.component("thermostat.screen.map.loading").getString(), l + (MAP_X0 + MAP_X1) / 2.0,
                    tp + (MAP_Y0 + MAP_Y1) / 2.0 - 4, MAP_X1 - MAP_X0 - 8, CreateStyle.DIM, false);
            return;
        }
        MapView v = mapView(map);
        ThermostatMapPacket.Room hovered = roomAt(map, v, mx, my);
        ThermostatMapPacket.Door hoveredDoor = doorAt(map, v, mx, my);
        for (ThermostatMapPacket.Room r : map.rooms()) {
            if (!onLayer(r, layerY)) {
                continue;
            }
            int colour = roomColour(r.kind());
            if (r == hovered) {
                colour = CreateStyle.mix(colour, 0xFFFFFFFF, 0.35f);
            }
            int x0 = Math.max(r.min().getX(), v.minX()), x1 = Math.min(r.min().getX() + r.sx(), v.minX() + v.cols());
            int z0 = Math.max(r.min().getZ(), v.minZ()), z1 = Math.min(r.min().getZ() + r.sz(), v.minZ() + v.rows());
            for (int z = z0; z < z1; z++) {
                for (int x = x0; x < x1; x++) {
                    if (r.has(x, layerY, z)) {
                        g.fill(v.sx(x), v.sy(z), v.sx(x) + v.cell(), v.sy(z) + v.cell(), colour);
                    }
                }
            }
        }
        for (ThermostatMapPacket.Door d : map.doors()) {
            if (d.pos().getY() != layerY || !v.shows(d.pos().getX(), d.pos().getZ())) {
                continue;
            }
            int colour = switch (d.state()) {
                case SHUT -> DOOR_SHUT;
                case GRACE -> (net.minecraft.Util.getMillis() / 400) % 2 == 0 ? DOOR_OPEN : CreateStyle.mix(DOOR_OPEN, 0xFF000000, 0.45f);
                case FLOWING -> DOOR_OPEN;
            };
            int x = v.sx(d.pos().getX()), y = v.sy(d.pos().getZ());
            g.fill(x, y, x + v.cell(), y + v.cell(), d == hoveredDoor ? CreateStyle.mix(colour, 0xFFFFFFFF, 0.35f) : colour);
        }
        int inset = v.cell() >= 4 ? 1 : 0;
        for (ThermostatMapPacket.Device d : map.devices()) {
            if (Math.abs(d.pos().getY() - layerY) > 1 || !v.shows(d.pos().getX(), d.pos().getZ())) {
                continue;
            }
            int x = v.sx(d.pos().getX()), y = v.sy(d.pos().getZ());
            g.fill(x + inset, y + inset, x + v.cell() - inset, y + v.cell() - inset, deviceColour(d.type()));
        }
        // Where the zone's air gets out on this storey: red for open sky, orange where the room runs on past the scan.
        // A leak one storey up or down (a hole in the ceiling or floor) shows as a dot, so nothing hides off-layer.
        ThermostatMapPacket.Leak hoveredLeak = leakAt(map, v, mx, my);
        for (ThermostatMapPacket.Leak leak : map.leaks()) {
            int dy = leak.cell().getY() - layerY;
            if (Math.abs(dy) > 1 || !v.shows(leak.cell().getX(), leak.cell().getZ())) {
                continue;
            }
            int x = v.sx(leak.cell().getX()), y = v.sy(leak.cell().getZ());
            int colour = leak.sky() ? LEAK_SKY : LEAK_HUGE;
            if (dy == 0) {
                g.fill(x, y, x + v.cell(), y + v.cell(), leak == hoveredLeak ? CreateStyle.mix(colour, 0xFFFFFFFF, 0.35f) : colour);
            } else {
                int d = Math.max(1, v.cell() / 3), c0 = (v.cell() - d) / 2;
                g.fill(x + c0, y + c0, x + c0 + d, y + c0 + d, colour);
            }
        }
        if (v.shows(pos.getX(), pos.getZ())) {
            // This thermostat: a white frame round its column, on every storey.
            int x = v.sx(pos.getX()), y = v.sy(pos.getZ()), c = 0xFFFFFFFF, s = v.cell();
            g.fill(x - 1, y - 1, x + s + 1, y, c);
            g.fill(x - 1, y + s, x + s + 1, y + s + 1, c);
            g.fill(x - 1, y, x, y + s, c);
            g.fill(x + s, y, x + s + 1, y + s, c);
        }

        // Info strip: a refusal first, then what is under the mouse, else the legend; the hint below.
        String notice = ThermostatMapClient.notice();
        String line;
        int ink = CreateStyle.BRIGHT;
        if (notice != null) {
            line = Lang.component(notice).getString();
            ink = CreateStyle.LAMP_AMBER;
        } else if (hoveredLeak != null) {
            line = Lang.component(hoveredLeak.sky() ? "thermostat.screen.map.leak.sky"
                    : hoveredLeak.from() == Direction.DOWN.get3DDataValue() ? "thermostat.screen.map.leak.below"
                    : "thermostat.screen.map.leak.far").getString();
            if (minecraft != null && minecraft.level != null) {
                // Name what stands there, so a leak through a block that should seal is plain to see.
                var there = minecraft.level.getBlockState(hoveredLeak.cell());
                if (!there.isAir()) {
                    line += " (" + there.getBlock().getName().getString() + ")";
                }
            }
            ink = CreateStyle.LAMP_RED;
        } else if (hoveredDoor != null) {
            line = Lang.component("thermostat.screen.map.door." + hoveredDoor.state().name().toLowerCase(Locale.ROOT)).getString();
        } else if (hovered != null) {
            line = Lang.component("thermostat.screen.map.room." + hovered.kind().name().toLowerCase(Locale.ROOT), hovered.air(),
                    ThermostatDial.format(hovered.temperatureC(), fahrenheit), hovered.owner()).getString();
        } else {
            ThermostatBlockEntity t = thermostat();
            int recheck = t == null ? 0 : t.rescanSecs();
            line = map.leaks().isEmpty() ? Lang.component("thermostat.screen.map.legend").getString()
                    : recheck > 0 ? Lang.component("thermostat.screen.map.leaks_recheck", map.leaks().size(), recheck).getString()
                    : Lang.component("thermostat.screen.map.leaks", map.leaks().size()).getString();
            ink = map.leaks().isEmpty() ? CreateStyle.CAPTION : CreateStyle.LAMP_RED;
        }
        CreateStyle.fitLeft(g, font, line, l + MAP_X0 + 4, tp + INFO_Y0 + 5, infoW, ink, false);
        CreateStyle.fitLeft(g, font, Lang.component(thermometer ? "thermostat.screen.map.hint_thermometer"
                        : "thermostat.screen.map.hint").getString(), l + MAP_X0 + 4, tp + INFO_Y0 + 19, infoW, CreateStyle.DIM, false);
    }

    /**
     * AUTO DOORS: OFF / ON for the zone (on by default); in between, what it does. A thermometer shows it read-only.
     */
    private void drawAutoDoors(GuiGraphics g, int l, int tp, int mx, int my) {
        ThermostatBlockEntity t = thermostat();
        if (t == null) {
            return;
        }
        boolean lit = doorsPending != null ? doorsPending : t.autoDoors();
        CreateStyle.sunken(g, l + MAP_X0, tp + DOORS_Y0, l + MAP_X1, tp + DOORS_Y1);
        CreateStyle.fitLeft(g, font, Lang.component("thermostat.screen.doors").getString(), l + MAP_X0 + 4, tp + DOORS_Y0 + 4, 58,
                lit ? CreateStyle.BRIGHT : CreateStyle.CAPTION, false);
        String state;
        int ink = CreateStyle.DIM;
        if (thermometer) {
            state = Lang.component("thermostat.screen.turbo.sensor").getString();
        } else if (!lit) {
            state = Lang.component("thermostat.screen.doors.off").getString();
        } else if (!on) {
            state = Lang.component("thermostat.screen.turbo.waiting").getString();
        } else if (t.doorCloseSecs() > 0) {
            state = Lang.component("thermostat.screen.doors.closing", t.doorCloseSecs()).getString();
            ink = CreateStyle.LAMP_AMBER;
        } else if (t.doorsWatched() == 0) {
            state = Lang.component("thermostat.screen.doors.none").getString();
        } else {
            state = Lang.component("thermostat.screen.doors.watching", t.doorsWatched(), AutoDoors.CLOSE_AFTER_TICKS / 20).getString();
            ink = CreateStyle.LAMP_GREEN;
        }
        int stateX = MAP_X0 + 64;
        CreateStyle.fitLeft(g, font, state, l + stateX, tp + DOORS_Y0 + 4, (thermometer ? MAP_X1 - 4 : TURBO_X - 4) - stateX, ink, false);
        if (thermometer) {
            return;
        }
        String[] keys = {"aircon.ui.off", "aircon.ui.on"};
        for (int i = 0; i < 2; i++) {
            int x = l + TURBO_X + i * TURBO_STEP, y = tp + DOORS_Y0 + 2;
            CreateStyle.segment(g, font, x, y, TURBO_W, TURBO_H, Lang.component(keys[i]).getString(), lit == (i == 1),
                    CreateStyle.in(mx, my, x, y, TURBO_W, TURBO_H));
        }
    }

    /** A click on the MAP tab: the storey arrows, the in-world highlight, or a room to join to the zone or take out of it. */
    private boolean mapClicked(double mx, double my) {
        int kh = LAYER_Y1 - LAYER_Y0 - 4;
        if (in(mx, my, DOWN_X, LAYER_Y0 + 2, ARROW_W, kh)) {
            stepLayer(-1);
            return true;
        }
        if (in(mx, my, UP_X, LAYER_Y0 + 2, ARROW_W, kh)) {
            stepLayer(1);
            return true;
        }
        for (int i = 0; i < 2 && !thermometer; i++) {
            if (in(mx, my, TURBO_X + i * TURBO_STEP, DOORS_Y0 + 2, TURBO_W, TURBO_H)) {
                ThermostatBlockEntity t = thermostat();
                boolean want = i == 1;
                if (t != null && minecraft != null && minecraft.level != null
                        && (doorsPending != null ? doorsPending : t.autoDoors()) != want) {
                    doorsPending = want;
                    doorsUntil = minecraft.level.getGameTime() + 40;
                    PacketDistributor.sendToServer(new ThermostatAutoDoorsPacket(pos, want));
                    click(want ? 1.2f : 0.9f);
                }
                return true;
            }
        }
        if (in(mx, my, HL_X, LAYER_Y0 + 2, HL_W, kh)) {
            boolean on = !ThermostatMapClient.overlayOn(pos);
            ThermostatMapClient.setOverlay(pos, on);
            click(on ? 1.2f : 0.9f);
            return true;
        }
        ThermostatMapPacket map = ThermostatMapClient.mapFor(pos);
        if (map == null || !in(mx, my, MAP_X0, MAP_Y0, MAP_X1 - MAP_X0, MAP_Y1 - MAP_Y0)) {
            return false;
        }
        MapView v = mapView(map);
        ThermostatMapPacket.Room room = roomAt(map, v, mx, my);
        int[] cell = cellAt(v, mx, my);
        if (room == null || cell == null || thermometer) {
            return true;
        }
        boolean join = room.kind() == ThermostatMapPacket.Kind.FREE;
        if (join || room.kind() == ThermostatMapPacket.Kind.ZONE) {
            PacketDistributor.sendToServer(new ThermostatZonePacket(pos, new BlockPos(cell[0], layerY, cell[1]), join));
            click(join ? 1.2f : 0.9f);
        } else {
            click(0.6f); // its own room, another zone's, or an unheated space: nothing to do
        }
        return true;
    }

    private void stepLayer(int dir) {
        ThermostatMapPacket map = ThermostatMapClient.mapFor(pos);
        int[] range = map == null ? new int[]{layerY - 32, layerY + 32} : layerRange(map);
        int next = Mth.clamp(layerY + dir, range[0], range[1]);
        if (next != layerY) {
            layerY = next;
            click(dir > 0 ? 1.1f : 0.95f);
        }
    }

    // --- the EFFICIENCY tab ---

    private static String hu(double value) {
        return Math.round(value) + " HU/t";
    }

    /**
     * The EFFICIENCY tab: what the advice works from (outside, target, volume, load per degree, what holding the target
     * takes, what serves the zone, its venters) on an LCD, and the advice itself on a paper note: whether the zone's
     * units can hold the target, how hard and how fast, and what to add if they can't ({@link ThermostatAdvice}).
     */
    private void drawEfficiency(GuiGraphics g, int l, int tp) {
        ThermostatMapPacket map = ThermostatMapClient.mapFor(pos);
        int x0 = l + MAP_X0, x1 = l + MAP_X1;
        CreateStyle.lcd(g, x0, tp + EFF_LCD_Y0, x1, tp + EFF_LCD_Y1, true, false);
        if (map == null) {
            CreateStyle.lcdText(g, font, Lang.component("thermostat.screen.map.loading").getString(), (x0 + x1) / 2.0,
                    tp + (EFF_LCD_Y0 + EFF_LCD_Y1) / 2.0 - 4, x1 - x0 - 12, INK, 1);
            return;
        }
        ThermostatMapPacket.Analysis a = map.analysis();
        ThermostatBlockEntity owner = thermostat();
        boolean turbo = owner != null && turboAll(owner);
        ThermostatAdvice.Advice advice = ThermostatAdvice.advise(a, turbo);
        int units = a.units().size();
        String[][] rows = {
                {"thermostat.eff.row.outside", ThermostatDial.format(a.outsideC(), fahrenheit)},
                {"thermostat.eff.row.target", ThermostatDial.format(a.targetC(), fahrenheit)},
                {"thermostat.eff.row.volume", Lang.component("thermostat.screen.val.blocks", a.volume()).getString()},
                {"thermostat.eff.row.loss", String.format(Locale.ROOT, "%.1f HU/t/°", advice.cooling() ? a.loadCool() : a.loadHeat())},
                {"thermostat.eff.row.need", advice.verdict() == ThermostatAdvice.Verdict.IDLE ? "0 HU/t"
                        : hu(advice.needHU()) + (advice.cooling() ? " ↓" : " ↑")},
                {"thermostat.eff.row.power", hu(advice.deliverHU()) + "  ×" + units},
                {"thermostat.eff.row.venters", a.venters() + "  " + hu(a.venters() * RoomDemand.VENTER_AIR_HU)},
        };
        int y = tp + EFF_LCD_Y0 + 6;
        for (String[] row : rows) {
            CreateStyle.lcdRow(g, font, Lang.component(row[0]).getString(), row[1], x0 + 6, x1 - 6, y, INK);
            y += 10;
        }

        // The advice, as a note pinned below.
        CreateStyle.Paper paper = switch (advice.verdict()) {
            case EASY -> CreateStyle.Paper.TIP;
            case TIGHT -> CreateStyle.Paper.STICKY;
            case SHORT, NOTHING -> CreateStyle.Paper.WARN;
            default -> CreateStyle.Paper.NOTE;
        };
        int nx = l + MAP_X0 + 4, ny = tp + EFF_NOTE_Y0, nw = MAP_X1 - MAP_X0 - 8, nh = EFF_NOTE_Y1 - EFF_NOTE_Y0;
        CreateStyle.paper(g, nx, ny, nw, nh, paper, pos.hashCode(), 0xFF2B2A30, 0, 0); // no ruled lines: they never line up with scaled text
        int textX = nx + 7, textW = nw - 14, top = ny + (paper == CreateStyle.Paper.WARN ? 9 : 6);
        g.drawString(font, Lang.component("thermostat.eff.title").withStyle(net.minecraft.ChatFormatting.BOLD), textX, top, paper.accent, false);
        List<Component> lines = adviceLines(a, advice, turbo);
        List<net.minecraft.util.FormattedCharSequence> wrapped = new ArrayList<>();
        for (Component line : lines) {
            wrapped.addAll(font.split(line, textW));
        }
        int room = (ny + nh - 4) - (top + 12);
        float scale = wrapped.size() * 10 > room ? Math.max(0.6f, room / (wrapped.size() * 10f)) : 1f;
        if (scale < 1f) {
            wrapped.clear();
            for (Component line : lines) {
                wrapped.addAll(font.split(line, (int) (textW / scale)));
            }
            scale = Math.max(0.6f, Math.min(scale, room / (wrapped.size() * 10f)));
        }
        g.pose().pushPose();
        g.pose().translate(textX, top + 12, 0);
        g.pose().scale(scale, scale, 1f);
        int ly = 0;
        for (var line : wrapped) {
            g.drawString(font, line, 0, ly, paper.ink, false);
            ly += 10;
        }
        g.pose().popPose();
    }

    /** The note's sentences, in order: the verdict, how long, what to add, the leaks, the rule of thumb. */
    /** A wait as "40 s" or "3 min". */
    private static Component waitText(int seconds) {
        return seconds < 90 ? Lang.component("thermostat.eff.secs", seconds)
                : Lang.component("thermostat.eff.mins", Math.round(seconds / 60.0f));
    }

    private List<Component> adviceLines(ThermostatMapPacket.Analysis a, ThermostatAdvice.Advice advice, boolean turbo) {
        List<Component> out = new ArrayList<>();
        String target = ThermostatDial.format(a.targetC(), fahrenheit);
        String kw = String.format(Locale.ROOT, "%.1f", advice.holdKW());
        switch (advice.verdict()) {
            case NO_DATA -> out.add(Lang.component("thermostat.eff.no_data"));
            case IDLE -> out.add(Lang.component("thermostat.eff.idle", target));
            case NOTHING -> out.add(Lang.component(advice.cooling() ? "thermostat.eff.nothing_cool" : "thermostat.eff.nothing_heat"));
            case EASY -> out.add(Lang.component("thermostat.eff.easy", target, advice.percent(), kw));
            case TIGHT -> out.add(Lang.component("thermostat.eff.tight", target, advice.percent(), kw));
            case SHORT -> out.add(Lang.component(advice.cooling() ? "thermostat.eff.short_cool" : "thermostat.eff.short_heat", target,
                    ThermostatDial.format((float) advice.settleC(), fahrenheit)));
        }
        if (advice.verdict() == ThermostatAdvice.Verdict.EASY || advice.verdict() == ThermostatAdvice.Verdict.TIGHT) {
            String from = ThermostatDial.format(a.readingC(), fahrenheit);
            out.add(advice.seconds() <= 0 ? Lang.component("thermostat.eff.there")
                    : turbo ? Lang.component("thermostat.eff.eta_turbo", from, waitText(advice.seconds()))
                    : Lang.component("thermostat.eff.eta_normal", from, waitText(advice.seconds()), waitText(advice.secondsTurbo())));
        }
        if (advice.addMotors() > 0) {
            Component tier = Lang.component(AirconMotorUnit.TIER_KEYS[Math.max(0, Math.min(advice.motorTier(), AirconMotorUnit.TIER_KEYS.length - 1))]);
            out.add(advice.cooling()
                    ? Lang.component("thermostat.eff.rec_cool", Math.round(advice.addHU()), advice.addMotors(), tier)
                    : Lang.component("thermostat.eff.rec_heat", Math.round(advice.addHU()), advice.addMotors(), tier, advice.addHeaters()));
        }
        if (advice.addVenters() > 0) {
            out.add(Lang.component("thermostat.eff.rec_venters", advice.addVenters(), Math.round(RoomDemand.VENTER_AIR_HU)));
        }
        if (advice.leakPercent() >= 20 && advice.verdict() != ThermostatAdvice.Verdict.NO_DATA) {
            out.add(Lang.component("thermostat.eff.seal", advice.leakPercent(), Math.round(advice.sealHU())));
        }
        if (advice.recommends()) {
            out.add(Lang.component("thermostat.eff.headroom", Math.round(ThermostatAdvice.HEADROOM * 100)));
        }
        return out;
    }

    // --- the EFFECTS tab ---

    private static final String[] FX_KEYS = {"full", "reduced", "venters", "none"};

    /**
     * The EFFECTS tab: how much of the zone's in-room particles are drawn (the warm / cold air drifting through the
     * rooms, Cold Sweat's included, and what the venters blow). One key per {@link RoomParticles} with a line on what it
     * keeps; a thermometer shows its zone's choice read-only.
     */
    private void drawEffects(GuiGraphics g, ThermostatBlockEntity t, int l, int tp, int mx, int my) {
        RoomParticles chosen = particlesPending != null ? particlesPending : t.particles();
        int x0 = l + MAP_X0, x1 = l + MAP_X1;
        CreateStyle.sunken(g, x0, tp + FX_HEAD_Y0, x1, tp + FX_HEAD_Y1);
        CreateStyle.fitLeft(g, font, Lang.component("thermostat.screen.fx.title").getString(), x0 + 4, tp + FX_HEAD_Y0 + 4,
                x1 - x0 - 8, CreateStyle.BRIGHT, false);
        CreateStyle.sunken(g, x0, tp + FX_ROW_Y0, x1, tp + FX_ROW_Y0 + FX_ROW_H * FX_KEYS.length);
        for (int i = 0; i < FX_KEYS.length; i++) {
            RoomParticles mode = RoomParticles.byId(i);
            boolean selected = mode == chosen;
            int ky = tp + FX_ROW_Y0 + 3 + i * FX_ROW_H;
            CreateStyle.segment(g, font, x0 + 4, ky, x1 - x0 - 8, FX_KEY_H, Lang.component("thermostat.screen.fx." + FX_KEYS[i]).getString(),
                    selected, !thermometer && CreateStyle.in(mx, my, x0 + 4, ky, x1 - x0 - 8, FX_KEY_H));
            int dy = ky + FX_KEY_H + 3;
            for (var line : font.split(Lang.component("thermostat.screen.fx." + FX_KEYS[i] + ".desc"), x1 - x0 - 12).stream().limit(2).toList()) {
                g.drawString(font, line, x0 + 6, dy, selected ? CreateStyle.BRIGHT : CreateStyle.DIM, false);
                dy += 10;
            }
        }
        // What it covers, or (a thermometer) where it is set.
        int ny = tp + FX_NOTE_Y0 + 3;
        Component note = Lang.component(thermometer ? "thermostat.screen.fx.note_sensor" : "thermostat.screen.fx.note");
        CreateStyle.sunken(g, x0, tp + FX_NOTE_Y0, x1, tp + FX_NOTE_Y1);
        for (var line : font.split(note, x1 - x0 - 8).stream().limit(3).toList()) {
            g.drawString(font, line, x0 + 4, ny, CreateStyle.CAPTION, false);
            ny += 9;
        }
    }

    /** A click on an EFFECTS key: sends the choice for the zone (a thermometer only shows it). */
    private boolean effectsClicked(double mx, double my) {
        for (int i = 0; i < FX_KEYS.length; i++) {
            if (in(mx, my, MAP_X0 + 4, FX_ROW_Y0 + 3 + i * FX_ROW_H, MAP_X1 - MAP_X0 - 8, FX_KEY_H)) {
                ThermostatBlockEntity t = thermostat();
                RoomParticles want = RoomParticles.byId(i);
                if (thermometer) {
                    click(0.6f);
                } else if (t != null && minecraft != null && minecraft.level != null
                        && (particlesPending != null ? particlesPending : t.particles()) != want) {
                    particlesPending = want;
                    particlesUntil = minecraft.level.getGameTime() + 40;
                    PacketDistributor.sendToServer(new ThermostatParticlesPacket(pos, want.ordinal()));
                    click(1.0f + 0.1f * (FX_KEYS.length - 1 - i));
                }
                return true;
            }
        }
        return false;
    }

    // --- input ---

    private float step() {
        return fahrenheit ? 5f / 9f : 0.5f;
    }

    private void setTarget(float celsius) {
        float next = Mth.clamp(celsius, ThermostatDial.MIN_SET_C, ThermostatDial.MAX_SET_C);
        if (fahrenheit) {
            next = AirconMotorUnit.toCelsius(Math.round(AirconMotorUnit.toFahrenheit(next)));
        } else {
            next = Math.round(next * 2f) / 2f;
        }
        if (next != setpointC) {
            setpointC = next;
            changed();
        }
    }

    /** The temperature the dial shows at screen point (mx, my). */
    private float dialTemperature(double mx, double my) {
        double dx = mx - dialCx(), dy = my - dialCy();
        double deg = Math.toDegrees(Math.atan2(-dx, -dy));
        deg = Mth.clamp(deg, -ThermostatDial.STOP_DEG, ThermostatDial.STOP_DEG);
        return (float) (ThermostatDial.CENTRE_C - deg / ThermostatDial.DEG_PER_C);
    }

    private void click(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4f));
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int chosen = CreateStyle.tabAt(left() + TAB_X, frameTop() + TAB_Y, TAB_W, TAB_H, TAB_COUNT, mx, my);
            if (chosen >= 0) {
                if (chosen != tab) {
                    tab = chosen;
                    lastMapRequest = Long.MIN_VALUE / 2; // ask for a fresh plan straight away
                    click(1.0f);
                }
                return true;
            }
            if (tab == 3 && effectsClicked(mx, my)) {
                return true;
            }
            if (tab >= 2) {
                if (CreateStyle.overDone(mx, my, left(), top(), EXTRA)) {
                    click(1f);
                    onClose();
                    return true;
                }
                return super.mouseClicked(mx, my, button);
            }
            if (tab == 1) {
                if (mapClicked(mx, my)) {
                    return true;
                }
                if (CreateStyle.overDone(mx, my, left(), top(), EXTRA)) {
                    click(1f);
                    onClose();
                    return true;
                }
                return super.mouseClicked(mx, my, button);
            }
            for (int i = 0; i < 2; i++) {
                if (in(mx, my, ROLE_X + i * ROLE_STEP, ROLE_Y0 + 2, ROLE_W, ROLE_H)) {
                    if (thermometer != (i == 1)) {
                        thermometer = i == 1;
                        identityDirty = true;
                        click(1.0f);
                    }
                    return true;
                }
            }
            for (int i = 0; i < 2 && !thermometer; i++) {
                if (in(mx, my, TURBO_X + i * TURBO_STEP, TURBO_Y0 + 2, TURBO_W, TURBO_H)) {
                    ThermostatBlockEntity t = thermostat();
                    boolean want = i == 1;
                    if (t != null && minecraft != null && minecraft.level != null
                            && (turboPending != null ? turboPending != want : turboAll(t) != want || turboSome(t))) {
                        turboPending = want;
                        turboUntil = minecraft.level.getGameTime() + 40;
                        PacketDistributor.sendToServer(new ThermostatTurboPacket(pos, want));
                        click(want ? 1.25f : 0.9f);
                    }
                    return true;
                }
            }
            if (thermometer && in(mx, my, CHECK_X - 1, CHECK_Y - 1, SCALE_X - CHECK_X - 4, 20)) {
                ignoreNetworkDoors = !ignoreNetworkDoors;
                identityDirty = true;
                click(ignoreNetworkDoors ? 1.1f : 0.9f);
                return true;
            }
            if (thermometer && (overDial(mx, my) || in(mx, my, POWER_X, CTRL_Y, PLUS_X + STEP_W - POWER_X, CTRL_H))) {
                return true; // a thermometer has no setting
            }
            if (overDial(mx, my)) {
                dragging = true;
                setTarget(dialTemperature(mx, my));
                return true;
            }
            if (in(mx, my, POWER_X, CTRL_Y, POWER_W, CTRL_H)) {
                on = !on;
                changed();
                click(on ? 1.1f : 0.9f);
                return true;
            }
            if (in(mx, my, MINUS_X, CTRL_Y, STEP_W, CTRL_H)) {
                setTarget(setpointC - step());
                click(1.0f);
                return true;
            }
            if (in(mx, my, PLUS_X, CTRL_Y, STEP_W, CTRL_H)) {
                setTarget(setpointC + step());
                click(1.2f);
                return true;
            }
            if (in(mx, my, SCALE_X, CTRL_Y, SCALE_W, CTRL_H)) {
                fahrenheit = mx >= left() + SCALE_X + SCALE_W / 2.0;
                changed();
                click(1.0f);
                return true;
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
        if (dragging) {
            setTarget(dialTemperature(mx, my));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (tab == 1) {
            if (scrollY != 0 && in(mx, my, MAP_X0, LAYER_Y0, MAP_X1 - MAP_X0, MAP_Y1 - LAYER_Y0)) {
                stepLayer(scrollY > 0 ? 1 : -1);
                return true;
            }
            return super.mouseScrolled(mx, my, scrollX, scrollY);
        }
        if (!thermometer && scrollY != 0 && (overDial(mx, my) || in(mx, my, MINUS_X, CTRL_Y, PLUS_X + STEP_W - MINUS_X, CTRL_H)
                || in(mx, my, SET_X - 2, DRUM_Y - 12, CreateStyle.signedDrumsWidth(4, 1) + 4, CreateStyle.DRUM_H + 14))) {
            setTarget(setpointC + (float) Math.signum(scrollY) * step() * (hasShiftDown() ? 10 : 1));
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }
}
