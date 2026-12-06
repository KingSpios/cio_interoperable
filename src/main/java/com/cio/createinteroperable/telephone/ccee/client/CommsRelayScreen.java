package com.cio.createinteroperable.telephone.ccee.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.RadioTuning;
import com.cio.createinteroperable.telephone.RadioTuningPacket;
import com.cio.createinteroperable.telephone.client.VisorText;
import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.telephone.ccee.CommsRelayBlockEntity;
import com.cio.createinteroperable.telephone.ccee.CommsRelayPingPacket;
import com.cio.createinteroperable.telephone.ccee.CommsRelaySettingsPacket;

/**
 * The Radio Telephone Exchange's screen, in CIO's Create style ({@link CreateStyle}, the
 * {@code cio-create-style-ui} skill): Create's schedule frame with a header coloured by what the
 * box is doing, the RTI's lit LCD across the top, three tabs for the controls and the schedule's
 * footer saying what it does or what to fix.
 * <ul>
 *   <li><b>LCD</b> (always in view): the visor's six readings on the left (label, band high and
 *       low, on/off, area code, channels in use), the link readings on the right (ping target and
 *       answer, margin, lock, trunk calls). Unlit without power.</li>
 *   <li><b>Band</b>: the band start and TX power knobs (drag round or scroll; shift 100, ctrl 10
 *       channels a notch), each over its value window, and the band width stepper between them.</li>
 *   <li><b>Line</b>: label and area code windows, the on/off switch and Keep Chunk Loaded.</li>
 *   <li><b>Link</b>: station ID and target windows, PING and LOCK keys, LINK and LOCK lamps; the
 *       footer gives the last ping's answer in full.</li>
 * </ul>
 * Changes go to the server as they happen.
 */
public class CommsRelayScreen extends Screen {
    private static final int EXTRA = 0;
    /** The LCD, two columns split at {@link #LCD_SPLIT}. */
    private static final int LCD_X0 = 18, LCD_Y0 = 18, LCD_X1 = 233, LCD_Y1 = 91, LCD_SPLIT = 128, ROW_H = 10;
    /** Tabs on the card below them. */
    private static final int TAB_X = 20, TAB_Y = 94, TAB_W = 52, TAB_H = 13;
    private static final int CARD_X0 = 18, CARD_Y0 = TAB_Y + TAB_H, CARD_X1 = 233, CARD_Y1 = 187;
    private static final int TAB_BAND = 0, TAB_LINE = 1, TAB_LINK = 2;
    private static final String[] TAB_TOOLTIPS = {"comms_relay.screen.tab.band_tooltip", "comms_relay.screen.tab.line_tooltip",
            "comms_relay.screen.tab.link_tooltip"};

    // Band tab.
    private static final int FREQ_X = 56, LEVEL_X = 195, KNOB_Y = 140, KNOB_R = 13;
    private static final int VALUE_Y0 = 161, VALUE_H = 14, VALUE_W = 44;
    private static final int MINUS_X = 99, WIDTH_WIN_X0 = 115, WIDTH_WIN_X1 = 137, PLUS_X = 139, STEP_W = 14, STEPPER_Y = 128;
    // Line tab.
    private static final int FIELD_CAPTION_X = 26, FIELD_X0 = 82, LABEL_Y = 113, AREA_Y = 131, FIELD_H = 14, AREA_X1 = 116;
    private static final int SWITCH_X = 26, KEEP_X = 128, TOGGLE_CAPTION_Y = 152, TOGGLE_Y = 163, TOGGLE_W = 70, TOGGLE_H = 15;
    // Link tab.
    private static final int ID_X0 = 26, TARGET_X0 = 76, ID_W = 42, ID_CAPTION_Y = 114, ID_Y = 125;
    private static final int KEYS_Y = 147, KEY_W = 42, KEY_H = 17;
    private static final int LAMPS_X0 = 128, LAMPS_Y0 = 113, LAMPS_X1 = 226, LAMPS_Y1 = 165, LAMP = 7;

    /** Ticks the PING key stays down after a click. */
    private static final int PRESS_TICKS = 4;
    private static final float SWEEP = 270f;
    private static final int INK = VisorText.LCD_INK;

    /** The tab in front, remembered while the game runs. */
    private static int tab = TAB_BAND;

    private final BlockPos pos;
    private int channel;
    private int bandWidth;
    private int level;
    private boolean enabled;
    private EditBox labelBox;
    private EditBox areaBox;
    private EditBox idBox;
    private EditBox targetBox;
    private int lockId;
    private boolean keepLoaded;
    private int pressTicks;
    private boolean tuningDirty;
    private boolean settingsDirty;
    private int dragging;
    private final String initialLabel;
    private final String initialArea;
    private final String initialId;
    private final String initialTarget;

    CommsRelayScreen(CommsRelayBlockEntity relay) {
        super(Lang.component("comms_relay.name"));
        this.pos = relay.getBlockPos();
        this.channel = relay.channel();
        this.bandWidth = relay.bandWidth();
        this.level = relay.txLevel();
        this.enabled = relay.isEnabled();
        this.initialLabel = relay.label();
        this.initialArea = relay.areaCode() == CommsRelayBlockEntity.ANY_AREA ? "" : String.valueOf(relay.areaCode());
        this.lockId = relay.lockId();
        this.keepLoaded = relay.keepsChunkLoaded();
        this.initialId = relay.stationId() == CommsRelayBlockEntity.NO_ID ? "" : String.valueOf(relay.stationId());
        int target = relay.isLocked() ? relay.lockId() : relay.pingTarget();
        this.initialTarget = target == CommsRelayBlockEntity.NO_ID ? "" : String.valueOf(target);
    }

    @Override
    protected void init() {
        int l = left(), t = top();
        labelBox = field(l + FIELD_X0, t + LABEL_Y, CARD_X1 - 8 - FIELD_X0, CommsRelayBlockEntity.MAX_LABEL, "comms_relay.screen.label",
                "comms_relay.screen.label_hint", initialLabel);
        labelBox.setResponder(v -> settingsDirty = true);

        areaBox = field(l + FIELD_X0, t + AREA_Y, AREA_X1 - FIELD_X0, 3, "comms_relay.screen.area", "comms_relay.screen.area_hint", initialArea);
        areaBox.setFilter(s -> s.matches("\\d{0,3}"));
        areaBox.setResponder(v -> settingsDirty = true);

        idBox = field(l + ID_X0, t + ID_Y, ID_W, 4, "comms_relay.screen.id", "comms_relay.screen.id_hint", initialId);
        idBox.setFilter(s -> s.matches("\\d{0,4}"));
        idBox.setResponder(v -> settingsDirty = true);
        targetBox = field(l + TARGET_X0, t + ID_Y, ID_W, 4, "comms_relay.screen.target", "comms_relay.screen.id_hint", initialTarget);
        targetBox.setFilter(s -> s.matches("\\d{0,4}"));
        settingsDirty = false;
        showTab();
    }

    /** A typed window's box: bright text on a dark meter window {@code w} px wide at (x, y). */
    private EditBox field(int x, int y, int w, int maxLength, String name, String hint, String value) {
        EditBox box = new EditBox(font, x + 4, y + 3, w - 8, 10, Lang.component(name));
        box.setBordered(false);
        box.setMaxLength(maxLength);
        box.setTextColor(CreateStyle.BRIGHT);
        box.setHint(Lang.component(hint).withColor(CreateStyle.DIM));
        box.setValue(value);
        addRenderableWidget(box);
        return box;
    }

    /** Only the tab in front's windows take clicks and keys. */
    private void showTab() {
        labelBox.visible = areaBox.visible = tab == TAB_LINE;
        idBox.visible = targetBox.visible = tab == TAB_LINK;
        if (getFocused() instanceof EditBox box && !box.visible) {
            setFocused(null);
        }
    }

    /** A field's ID, or {@link CommsRelayBlockEntity#NO_ID} when blank or 0. */
    private static int idOf(EditBox box) {
        return box.getValue().isEmpty() ? CommsRelayBlockEntity.NO_ID : CommsRelayBlockEntity.clampId(Integer.parseInt(box.getValue()));
    }

    private int left() {
        return (width - CreateStyle.BG_W) / 2;
    }

    private int top() {
        return (height - CreateStyle.frameHeight(EXTRA)) / 2;
    }

    @Nullable
    private CommsRelayBlockEntity relay() {
        return minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(pos) instanceof CommsRelayBlockEntity relay ? relay : null;
    }

    private boolean powered() {
        CommsRelayBlockEntity relay = relay();
        return relay != null && relay.isPowered();
    }

    // --- drawing --------------------------------------------------------------------

    /** The frame, the card and the tab's wells under the widgets (the typed windows draw on them). */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int l = left(), t = top();
        CreateStyle.frame(g, l, t, EXTRA);
        CreateStyle.card(g, l + CARD_X0, t + CARD_Y0, CARD_X1 - CARD_X0, CARD_Y1 - CARD_Y0);
        CreateStyle.tabs(g, font, l + TAB_X, t + TAB_Y, TAB_W, TAB_H, tabNames(), tab, mouseX, mouseY);
        if (tab == TAB_LINE) {
            CreateStyle.sunken(g, l + FIELD_X0, t + LABEL_Y, l + CARD_X1 - 8, t + LABEL_Y + FIELD_H);
            CreateStyle.sunken(g, l + FIELD_X0, t + AREA_Y, l + AREA_X1, t + AREA_Y + FIELD_H);
        } else if (tab == TAB_LINK) {
            CreateStyle.sunken(g, l + ID_X0, t + ID_Y, l + ID_X0 + ID_W, t + ID_Y + FIELD_H);
            CreateStyle.sunken(g, l + TARGET_X0, t + ID_Y, l + TARGET_X0 + ID_W, t + ID_Y + FIELD_H);
        }
    }

    private static String[] tabNames() {
        return new String[]{Lang.component("comms_relay.screen.tab.band").getString(),
                Lang.component("comms_relay.screen.tab.line").getString(),
                Lang.component("comms_relay.screen.tab.link").getString()};
    }

    /** No world blur: the box stays in view (user rule for CIO screens). */
    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        CommsRelayBlockEntity relay = relay();
        int l = left(), t = top();
        State state = state(relay);
        CreateStyle.header(g, font, l, t, state.header, title, state.tag);
        drawLcd(g, relay, l, t);
        switch (tab) {
            case TAB_BAND -> drawBand(g, l, t, mouseX, mouseY);
            case TAB_LINE -> drawLine(g, l, t, mouseX, mouseY);
            default -> drawLink(g, relay, l, t, mouseX, mouseY);
        }
        CreateStyle.footer(g, font, l, t, EXTRA, state.lamp, footerLine(relay, state), mouseX, mouseY);

        Component tip = tooltip(relay, mouseX, mouseY, state);
        if (tip != null && dragging == 0) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            g.renderTooltip(font, font.split(tip, 200), mouseX, mouseY);
            g.pose().popPose();
        }
    }

    /** What the box is doing, as the header, its tag and the footer lamp show it. */
    private record State(String key, CreateStyle.Header header, String tag, int lamp) {
    }

    private State state(@Nullable CommsRelayBlockEntity relay) {
        if (relay == null || !relay.isPowered()) {
            return new State("unpowered", CreateStyle.Header.GRAY, tag("unpowered"), CreateStyle.LAMP_OFF);
        }
        if (!enabled) {
            return new State("off", CreateStyle.Header.GRAY, tag("off"), CreateStyle.LAMP_OFF);
        }
        if (level == 0) {
            return new State("silent", CreateStyle.Header.AMBER, tag("silent"), CreateStyle.LAMP_AMBER);
        }
        int calls = relay.channelsInUse();
        if (calls > 0 || relay.trunksInUse() > 0) {
            return new State("carrying", CreateStyle.Header.GREEN,
                    Lang.component("comms_relay.screen.tag.carrying", calls, bandWidth).getString(), CreateStyle.LAMP_GREEN);
        }
        return new State("ready", CreateStyle.Header.SLATE, tag("ready"), CreateStyle.LAMP_GREEN);
    }

    private static String tag(String key) {
        return Lang.component("comms_relay.screen.tag." + key).getString();
    }

    /** The footer's sentence: what it is doing or what to fix; on the Link tab, the last ping's answer once there is one. */
    private Component footerLine(@Nullable CommsRelayBlockEntity relay, State state) {
        if (tab == TAB_LINK && relay != null && relay.pingResult() != CommsRelayBlockEntity.PingResult.NONE) {
            return Lang.component("comms_relay.ping." + relay.pingResult().key(), CommsRelayBlockEntity.formatId(relay.pingTarget()));
        }
        return switch (state.key) {
            case "carrying" -> Lang.component("comms_relay.screen.status.carrying", relay.channelsInUse(), relay.trunksInUse());
            case "ready" -> Lang.component("comms_relay.screen.status.ready", String.format("%04d", channel), String.format("%04d", last()));
            default -> Lang.component("comms_relay.screen.status." + state.key);
        };
    }

    private int last() {
        return channel + RadioTuning.clampWidth(channel, bandWidth) - 1;
    }

    /** The RTI's lit LCD: the visor's six readings left, the link's five right; unlit without power. */
    private void drawLcd(GuiGraphics g, @Nullable CommsRelayBlockEntity relay, int l, int t) {
        int x0 = l + LCD_X0, y0 = t + LCD_Y0, x1 = l + LCD_X1, y1 = t + LCD_Y1;
        boolean lit = relay != null && relay.isPowered();
        CreateStyle.lcd(g, x0, y0, x1, y1, lit, lit && relay.trunkReady());
        if (!lit) {
            return;
        }
        String area = areaBox.getValue().isEmpty() ? "---" : String.format("%03d", Integer.parseInt(areaBox.getValue()));
        String[][] left = {
                {"comms_relay.screen.row.label", labelBox.getValue()},
                {"comms_relay.screen.row.high", String.format("%04d", last())},
                {"comms_relay.screen.row.low", String.format("%04d", channel)},
                {"comms_relay.screen.row.state", Lang.component(enabled ? "comms_relay.visor.on" : "comms_relay.visor.off").getString()},
                {"comms_relay.screen.row.area", area},
                {"comms_relay.screen.row.in_use", relay.channelsInUse() + "/" + bandWidth},
        };
        int split = l + LCD_SPLIT;
        int rowY = y0 + 9;
        for (int i = 0; i < left.length; i++) {
            CreateStyle.lcdRow(g, font, Lang.component(left[i][0]).getString(), left[i][1], x0 + 9, split - 6, rowY + i * ROW_H,
                    i == 3 && !enabled ? CreateStyle.LCD_INK_WARN : INK);
        }
        // The divider between the two columns.
        g.fill(split, y0 + 8, split + 1, y1 - 8, 0x5529467A);

        CommsRelayBlockEntity.PingResult result = relay.pingResult();
        boolean ok = result == CommsRelayBlockEntity.PingResult.OK;
        String answer = Lang.component("comms_relay.screen.ping." + result.key()).getString();
        if (result == CommsRelayBlockEntity.PingResult.PINGING) {
            answer += ".".repeat((int) (System.currentTimeMillis() / 300 % 4));
        }
        int answerInk = ok ? CreateStyle.LCD_INK_LIVE : result == CommsRelayBlockEntity.PingResult.NONE
                || result == CommsRelayBlockEntity.PingResult.PINGING ? INK : CreateStyle.LCD_INK_WARN;
        int rx0 = split + 6, rx1 = x1 - 9;
        CreateStyle.lcdRow(g, font, Lang.component("comms_relay.screen.row.ping").getString(),
                CommsRelayBlockEntity.formatId(relay.pingTarget()), rx0, rx1, rowY, INK);
        CreateStyle.lcdText(g, font, answer, (rx0 + rx1) / 2.0, rowY + ROW_H, rx1 - rx0, answerInk, 1);
        CreateStyle.lcdRow(g, font, Lang.component("comms_relay.screen.row.margin").getString(),
                ok ? String.valueOf(relay.pingMargin()) : "--", rx0, rx1, rowY + 2 * ROW_H, INK);
        CreateStyle.lcdRow(g, font, Lang.component("comms_relay.screen.row.lock").getString(), lockId == CommsRelayBlockEntity.NO_ID
                ? Lang.component("comms_relay.visor.off").getString() : CommsRelayBlockEntity.formatId(lockId), rx0, rx1, rowY + 3 * ROW_H, INK);
        CreateStyle.lcdRow(g, font, Lang.component("comms_relay.screen.row.trunk").getString(),
                String.valueOf(relay.trunksInUse()), rx0, rx1, rowY + 4 * ROW_H, INK);
    }

    /** Band: the two knobs over their value windows, the width stepper between them and the band it makes. */
    private void drawBand(GuiGraphics g, int l, int t, int mx, int my) {
        knob(g, l, t, FREQ_X, "comms_relay.screen.band", channel / (float) RadioTuning.MAX_CHANNEL, String.format("%04d", channel));
        knob(g, l, t, LEVEL_X, "comms_relay.screen.power", level / (float) RadioTuning.MAX_LEVEL, level + " / " + RadioTuning.MAX_LEVEL);

        int cx = l + (MINUS_X + PLUS_X + STEP_W) / 2;
        CreateStyle.fitCentered(g, font, Lang.component("comms_relay.screen.width").getString(), cx, t + STEPPER_Y - 12, 60,
                CreateStyle.TEXT_DARK, false);
        CreateStyle.segment(g, font, l + MINUS_X, t + STEPPER_Y, STEP_W, FIELD_H, "-", false, in(mx, my, MINUS_X, STEPPER_Y, STEP_W, FIELD_H));
        CreateStyle.sunken(g, l + WIDTH_WIN_X0, t + STEPPER_Y, l + WIDTH_WIN_X1, t + STEPPER_Y + FIELD_H);
        CreateStyle.fitCentered(g, font, String.valueOf(bandWidth), l + (WIDTH_WIN_X0 + WIDTH_WIN_X1) / 2.0, t + STEPPER_Y + 3,
                WIDTH_WIN_X1 - WIDTH_WIN_X0 - 4, CreateStyle.BRIGHT, false);
        CreateStyle.segment(g, font, l + PLUS_X, t + STEPPER_Y, STEP_W, FIELD_H, "+", false, in(mx, my, PLUS_X, STEPPER_Y, STEP_W, FIELD_H));
        CreateStyle.fitCentered(g, font, Lang.component("telephone.screen.band_range", String.format("%04d", channel),
                String.format("%04d", last())).getString(), cx, t + STEPPER_Y + FIELD_H + 6, 70, CreateStyle.TEXT_DARK, false);
    }

    /** A knob with its caption above and its value in a window below. */
    private void knob(GuiGraphics g, int l, int t, int x, String caption, float fraction, String value) {
        CreateStyle.fitCentered(g, font, Lang.component(caption).getString(), l + x, t + CARD_Y0 + 5, 70, CreateStyle.TEXT_DARK, false);
        CreateStyle.knob(g, l + x, t + KNOB_Y, KNOB_R, SWEEP, fraction, CreateStyle.POINTER);
        int wx0 = l + x - VALUE_W / 2;
        CreateStyle.sunken(g, wx0, t + VALUE_Y0, wx0 + VALUE_W, t + VALUE_Y0 + VALUE_H);
        CreateStyle.fitCentered(g, font, value, l + x, t + VALUE_Y0 + 3, VALUE_W - 4, CreateStyle.BRIGHT, false);
    }

    /** Line: the windows' captions, the on/off switch and Keep Chunk Loaded. */
    private void drawLine(GuiGraphics g, int l, int t, int mx, int my) {
        int captionW = FIELD_X0 - FIELD_CAPTION_X - 4;
        CreateStyle.fitLeft(g, font, Lang.component("comms_relay.screen.label").getString(), l + FIELD_CAPTION_X, t + LABEL_Y + 3,
                captionW, CreateStyle.TEXT_DARK, false);
        CreateStyle.fitLeft(g, font, Lang.component("comms_relay.screen.area").getString(), l + FIELD_CAPTION_X, t + AREA_Y + 3,
                captionW, CreateStyle.TEXT_DARK, false);
        String off = Lang.component("comms_relay.visor.off").getString(), on = Lang.component("comms_relay.visor.on").getString();
        CreateStyle.fitLeft(g, font, Lang.component("comms_relay.screen.switch").getString(), l + SWITCH_X, t + TOGGLE_CAPTION_Y,
                KEEP_X - SWITCH_X - 4, CreateStyle.TEXT_DARK, false);
        CreateStyle.toggle(g, font, l + SWITCH_X, t + TOGGLE_Y, TOGGLE_W, TOGGLE_H, off, on, enabled,
                in(mx, my, SWITCH_X, TOGGLE_Y, TOGGLE_W, TOGGLE_H));
        CreateStyle.fitLeft(g, font, Lang.component("comms_relay.screen.keep_loaded").getString(), l + KEEP_X, t + TOGGLE_CAPTION_Y,
                CARD_X1 - 6 - KEEP_X, CreateStyle.TEXT_DARK, false);
        CreateStyle.toggle(g, font, l + KEEP_X, t + TOGGLE_Y, TOGGLE_W, TOGGLE_H, off, on, keepLoaded,
                in(mx, my, KEEP_X, TOGGLE_Y, TOGGLE_W, TOGGLE_H));
    }

    /** Link: the two ID windows' captions, PING and LOCK, and the LINK / LOCK lamps. */
    private void drawLink(GuiGraphics g, @Nullable CommsRelayBlockEntity relay, int l, int t, int mx, int my) {
        CreateStyle.fitCentered(g, font, Lang.component("comms_relay.screen.id").getString(), l + ID_X0 + ID_W / 2.0, t + ID_CAPTION_Y,
                ID_W + 4, CreateStyle.TEXT_DARK, false);
        CreateStyle.fitCentered(g, font, Lang.component("comms_relay.screen.target").getString(), l + TARGET_X0 + ID_W / 2.0,
                t + ID_CAPTION_Y, ID_W + 4, CreateStyle.TEXT_DARK, false);
        boolean pingDown = pressTicks > 0 || (relay != null && relay.pingResult() == CommsRelayBlockEntity.PingResult.PINGING);
        CreateStyle.key(g, font, l + ID_X0, t + KEYS_Y, KEY_W, KEY_H, Lang.component("comms_relay.screen.ping").getString(), pingDown,
                in(mx, my, ID_X0, KEYS_Y, KEY_W, KEY_H), 0);
        CreateStyle.key(g, font, l + TARGET_X0, t + KEYS_Y, KEY_W, KEY_H, Lang.component("comms_relay.screen.lock").getString(),
                lockId != CommsRelayBlockEntity.NO_ID, in(mx, my, TARGET_X0, KEYS_Y, KEY_W, KEY_H), 0);

        boolean lit = relay != null && relay.isPowered();
        CreateStyle.sunken(g, l + LAMPS_X0, t + LAMPS_Y0, l + LAMPS_X1, t + LAMPS_Y1);
        int lx = l + LAMPS_X0 + 8;
        int linkY = t + LAMPS_Y0 + 10, lockY = t + LAMPS_Y0 + 30;
        CreateStyle.lamp(g, lx, linkY, LAMP, CreateStyle.LAMP_GREEN, lit && relay.trunkReady());
        CreateStyle.lamp(g, lx, lockY, LAMP, CreateStyle.LAMP_AMBER, lit && lockId != CommsRelayBlockEntity.NO_ID);
        int textX = lx + LAMP + 6, room = l + LAMPS_X1 - 6 - textX;
        CreateStyle.fitLeft(g, font, Lang.component("comms_relay.screen.link_lamp").getString(), textX, linkY, room,
                lit && relay.trunkReady() ? CreateStyle.BRIGHT : CreateStyle.CAPTION, false);
        CreateStyle.fitLeft(g, font, Lang.component("comms_relay.screen.lock_lamp").getString(), textX, lockY, room,
                lit && lockId != CommsRelayBlockEntity.NO_ID ? CreateStyle.BRIGHT : CreateStyle.CAPTION, false);
    }

    @Nullable
    private Component tooltip(@Nullable CommsRelayBlockEntity relay, int mx, int my, State state) {
        int l = left(), t = top();
        if (CreateStyle.overSlot(mx, my, l, t, EXTRA)) {
            return footerLine(relay, state);
        }
        int hoveredTab = CreateStyle.tabAt(l + TAB_X, t + TAB_Y, TAB_W, TAB_H, 3, mx, my);
        if (hoveredTab >= 0) {
            return Lang.component(TAB_TOOLTIPS[hoveredTab]);
        }
        if (in(mx, my, LCD_X0, LCD_Y0, LCD_SPLIT - LCD_X0, LCD_Y1 - LCD_Y0)) {
            return Lang.component("comms_relay.screen.lcd_tooltip");
        }
        if (in(mx, my, LCD_SPLIT, LCD_Y0, LCD_X1 - LCD_SPLIT, LCD_Y1 - LCD_Y0)) {
            return relay != null && relay.pingResult() != CommsRelayBlockEntity.PingResult.NONE
                    ? Lang.component("comms_relay.ping." + relay.pingResult().key(), CommsRelayBlockEntity.formatId(relay.pingTarget()))
                    : Lang.component("comms_relay.ping.none");
        }
        switch (tab) {
            case TAB_BAND -> {
                if (overKnob(mx, my, FREQ_X) || in(mx, my, FREQ_X - VALUE_W / 2, VALUE_Y0, VALUE_W, VALUE_H)) {
                    return Lang.component("comms_relay.screen.band_tooltip", channel, last());
                }
                if (overKnob(mx, my, LEVEL_X) || in(mx, my, LEVEL_X - VALUE_W / 2, VALUE_Y0, VALUE_W, VALUE_H)) {
                    return Lang.component("comms_relay.screen.power_tooltip", level, RadioTuning.MAX_LEVEL);
                }
                if (widthStep(mx, my) != 0 || overWidthWindow(mx, my)) {
                    return Lang.component("comms_relay.screen.width_tooltip", RadioTuning.MAX_WIDTH);
                }
            }
            case TAB_LINE -> {
                if (in(mx, my, SWITCH_X, TOGGLE_Y, TOGGLE_W, TOGGLE_H)) {
                    return Lang.component("comms_relay.screen.switch_tooltip");
                }
                if (in(mx, my, KEEP_X, TOGGLE_Y, TOGGLE_W, TOGGLE_H)) {
                    return Lang.component("comms_relay.screen.keep_loaded_tooltip");
                }
                if (in(mx, my, FIELD_X0, AREA_Y, AREA_X1 - FIELD_X0, FIELD_H)) {
                    return Lang.component("comms_relay.screen.area_tooltip");
                }
            }
            default -> {
                if (in(mx, my, ID_X0, ID_Y, ID_W, FIELD_H)) {
                    return Lang.component("comms_relay.screen.id_tooltip", CommsRelayBlockEntity.MAX_ID);
                }
                if (in(mx, my, TARGET_X0, ID_Y, ID_W, FIELD_H)) {
                    return Lang.component("comms_relay.screen.target_tooltip");
                }
                if (in(mx, my, ID_X0, KEYS_Y, KEY_W, KEY_H)) {
                    return Lang.component("comms_relay.screen.ping_tooltip");
                }
                if (in(mx, my, TARGET_X0, KEYS_Y, KEY_W, KEY_H)) {
                    return lockId == CommsRelayBlockEntity.NO_ID ? Lang.component("comms_relay.screen.lock_tooltip")
                            : Lang.component("comms_relay.screen.unlock_tooltip", CommsRelayBlockEntity.formatId(lockId));
                }
                if (in(mx, my, LAMPS_X0, LAMPS_Y0, LAMPS_X1 - LAMPS_X0, 24)) {
                    return Lang.component("comms_relay.screen.link_lamp_tooltip");
                }
                if (in(mx, my, LAMPS_X0, LAMPS_Y0 + 24, LAMPS_X1 - LAMPS_X0, LAMPS_Y1 - LAMPS_Y0 - 24)) {
                    return Lang.component("comms_relay.screen.lock_lamp_tooltip");
                }
            }
        }
        return null;
    }

    // --- input ------------------------------------------------------------------------

    /** Within (x, y, w, h), given relative to the frame's top left. */
    private boolean in(double mx, double my, int x, int y, int w, int h) {
        return CreateStyle.in(mx, my, left() + x, top() + y, w, h);
    }

    private boolean overKnob(double mx, double my, int cx) {
        double dx = mx - (left() + cx), dy = my - (top() + KNOB_Y);
        return dx * dx + dy * dy <= (KNOB_R + 3) * (KNOB_R + 3);
    }

    /** -1 over the width's minus, 1 over its plus, 0 elsewhere. */
    private int widthStep(double mx, double my) {
        if (in(mx, my, MINUS_X, STEPPER_Y, STEP_W, FIELD_H)) {
            return -1;
        }
        return in(mx, my, PLUS_X, STEPPER_Y, STEP_W, FIELD_H) ? 1 : 0;
    }

    private boolean overWidthWindow(double mx, double my) {
        return in(mx, my, WIDTH_WIN_X0, STEPPER_Y, WIDTH_WIN_X1 - WIDTH_WIN_X0, FIELD_H);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int l = left(), t = top();
            int clickedTab = CreateStyle.tabAt(l + TAB_X, t + TAB_Y, TAB_W, TAB_H, 3, mx, my);
            if (clickedTab >= 0) {
                if (clickedTab != tab) {
                    tab = clickedTab;
                    showTab();
                    click(1.1f);
                }
                return true;
            }
            if (CreateStyle.overDone(mx, my, l, t, EXTRA)) {
                click(1f);
                onClose();
                return true;
            }
            if (tab == TAB_BAND && clickBand(mx, my)) {
                return true;
            }
            if (tab == TAB_LINE && clickLine(mx, my)) {
                return true;
            }
            if (tab == TAB_LINK && clickLink(mx, my)) {
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private boolean clickBand(double mx, double my) {
        if (overKnob(mx, my, FREQ_X) || overKnob(mx, my, LEVEL_X)) {
            dragging = overKnob(mx, my, FREQ_X) ? 1 : 2;
            setFocused(null);
            turnTo(mx, my);
            return true;
        }
        int step = widthStep(mx, my);
        if (step != 0) {
            setWidth(bandWidth + step);
            click(1f);
            return true;
        }
        return false;
    }

    private boolean clickLine(double mx, double my) {
        if (in(mx, my, SWITCH_X, TOGGLE_Y, TOGGLE_W, TOGGLE_H)) {
            enabled = !enabled;
            settingsDirty = true;
            click(enabled ? 1.2f : 0.9f);
            return true;
        }
        if (in(mx, my, KEEP_X, TOGGLE_Y, TOGGLE_W, TOGGLE_H)) {
            keepLoaded = !keepLoaded;
            settingsDirty = true;
            click(keepLoaded ? 0.8f : 0.7f);
            return true;
        }
        return false;
    }

    private boolean clickLink(double mx, double my) {
        if (in(mx, my, ID_X0, KEYS_Y, KEY_W, KEY_H)) {
            settingsDirty = true;
            send(); // the ID typed counts before the ping goes out
            PacketDistributor.sendToServer(new CommsRelayPingPacket(pos, idOf(targetBox)));
            pressTicks = PRESS_TICKS;
            click(1.4f);
            return true;
        }
        if (in(mx, my, TARGET_X0, KEYS_Y, KEY_W, KEY_H)) {
            if (lockId != CommsRelayBlockEntity.NO_ID) {
                lockId = CommsRelayBlockEntity.NO_ID;
                click(0.9f);
            } else if (idOf(targetBox) != CommsRelayBlockEntity.NO_ID) {
                lockId = idOf(targetBox);
                click(1.2f);
            } else {
                click(0.6f); // nothing to lock to
                return true;
            }
            settingsDirty = true;
            return true;
        }
        return false;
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
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = 0;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        int step = (int) Math.signum(scrollY);
        if (step == 0 || tab != TAB_BAND) {
            return false;
        }
        if (overKnob(mx, my, FREQ_X) || in(mx, my, FREQ_X - VALUE_W / 2, VALUE_Y0, VALUE_W, VALUE_H)) {
            setChannel(channel + step * (hasShiftDown() ? 100 : hasControlDown() ? 10 : 1));
        } else if (overKnob(mx, my, LEVEL_X) || in(mx, my, LEVEL_X - VALUE_W / 2, VALUE_Y0, VALUE_W, VALUE_H)) {
            setLevel(level + step);
        } else if (widthStep(mx, my) != 0 || overWidthWindow(mx, my)) {
            setWidth(bandWidth + step);
        } else {
            return false;
        }
        return true;
    }

    /** Points the dragged knob at the mouse, within its sweep. */
    private void turnTo(double mx, double my) {
        int cx = dragging == 1 ? FREQ_X : LEVEL_X;
        double dx = mx - (left() + cx), dy = my - (top() + KNOB_Y);
        if (dx * dx + dy * dy < 9) {
            return; // the centre has no direction
        }
        double degrees = Math.toDegrees(Math.atan2(dx, -dy));
        double fraction = Math.max(0, Math.min(1, (degrees + SWEEP / 2) / SWEEP));
        if (dragging == 1) {
            setChannel((int) Math.round(fraction * RadioTuning.MAX_CHANNEL));
        } else {
            setLevel((int) Math.round(fraction * RadioTuning.MAX_LEVEL));
        }
    }

    private void setChannel(int value) {
        int clamped = RadioTuning.clampChannel(value);
        if (clamped != channel) {
            channel = clamped;
            bandWidth = RadioTuning.clampWidth(channel, bandWidth);
            tuningDirty = true;
        }
    }

    private void setLevel(int value) {
        int clamped = RadioTuning.clampLevel(value);
        if (clamped != level) {
            level = clamped;
            tuningDirty = true;
        }
    }

    private void setWidth(int value) {
        int clamped = RadioTuning.clampWidth(channel, value);
        if (clamped != bandWidth) {
            bandWidth = clamped;
            tuningDirty = true;
        }
    }

    private void click(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4f));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (pressTicks > 0) {
            pressTicks--;
        }
        send();
    }

    private void send() {
        if (tuningDirty) {
            tuningDirty = false;
            PacketDistributor.sendToServer(new RadioTuningPacket(pos, channel, level, bandWidth));
        }
        if (settingsDirty) {
            settingsDirty = false;
            String area = areaBox.getValue();
            PacketDistributor.sendToServer(new CommsRelaySettingsPacket(pos, labelBox.getValue(),
                    area.isEmpty() ? CommsRelayBlockEntity.ANY_AREA : Integer.parseInt(area), enabled, idOf(idBox), lockId, keepLoaded));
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
