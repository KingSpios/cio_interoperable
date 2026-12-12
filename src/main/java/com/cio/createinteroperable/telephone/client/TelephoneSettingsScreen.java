package com.cio.createinteroperable.telephone.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import com.cio.createinteroperable.telephone.CioTelephone;
import com.cio.createinteroperable.telephone.RadioKeepLoadedPacket;
import com.cio.createinteroperable.telephone.RadioRoutePacket;
import com.cio.createinteroperable.telephone.RadioRouting;
import com.cio.createinteroperable.telephone.RadioTuning;
import com.cio.createinteroperable.telephone.RadioTuningPacket;
import com.cio.createinteroperable.telephone.TelephoneCore;
import com.cio.createinteroperable.telephone.TelephoneDialPacket;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.TelephoneNumbers;
import com.cio.createinteroperable.telephone.TelephoneSettingsPacket;

/**
 * The Radio Telephone's screen (ordinary phones have {@link TelephoneScreen}), in CIO's Create
 * style ({@link CreateStyle}, the {@code cio-create-style-ui} skill): Create's schedule frame, a
 * header coloured by the line's state, folder tabs on a schedule card, the schedule's footer.
 * <ul>
 *   <li><b>Dial</b>: the number to call in the phone's green-lit windows, {@code <} and the Dial
 *       key (lit, reading Hang up, while the line is in use), the phone's own lit LCD (as its
 *       visors) and the route readout.</li>
 *   <li><b>This phone</b> (settings): its own Area Code + Number and Label, Auto-Answer and
 *       (CIO's own telephones) Pulse (3s) &mdash; a {@link TelephoneSettingsPacket}.</li>
 *   <li><b>Radio</b> (settings): the frequency dial ({@link RadioDialWidget}) and the typed band
 *       start, the band's width and transmit level, the band / reach readout, Keep Chunk Loaded
 *       &mdash; a {@link RadioTuningPacket} and a {@link RadioKeepLoadedPacket}.</li>
 *   <li><b>RTI</b> (settings): the route (Direct / RTI / Off, {@link RadioRouting}), the key-switch
 *       locking it to the exchange ID in the window beside it, PING RTI and the LCD with its
 *       answer &mdash; a {@link RadioRoutePacket}, sent as it changes.</li>
 * </ul>
 * Dial mode (CIO: right-click the front) has the Dial tab only and sends a {@link TelephoneDialPacket};
 * the dial tone plays until the first key. Field conventions: area code up to 3 digits; number up
 * to 6 of digits, {@code #} and {@code *}. Saved when the screen closes (Done or Esc).
 */
public class TelephoneSettingsScreen extends Screen {
    /** The black phone's sheet: only its RTI key-switch is still drawn from it. */
    private static final ResourceLocation TEXTURE = CreateInteroperable.rl("textures/gui/telephone.png");
    private static final int TEX = 512, RTI_KEY = 20, RTI_KEY_U = 400, RTI_KEY_V = 200, RTI_KEY_LOCKED_U = 424;
    private static final int S = 2;
    private static final int EXTRA = 0;

    private static final int TAB_X = 20, TAB_Y = 18, TAB_W = 50, TAB_H = 13;
    private static final int CARD_X0 = 18, CARD_Y0 = TAB_Y + TAB_H, CARD_X1 = 233, CARD_Y1 = 186;
    private static final int TAB_DIAL = 0, TAB_PHONE = 1, TAB_RADIO = 2, TAB_RTI = 3;
    private static final String[] TAB_TOOLTIPS = {"telephone.screen.tab.dial_tooltip", "telephone.screen.tab.phone_tooltip",
            "telephone.screen.tab.radio_tooltip", "telephone.screen.tab.rti_tooltip"};
    private static final int X0 = 26, X1 = 225, WINDOW_H = 14;

    // Dial tab (centred on the card).
    private static final int D_CAPTION_Y = 63, D_WIN_Y = 74, D_KEYS_Y = 94, D_KEY_H = 18;
    private static final int D_AREA_X1 = 52, D_NUMBER_X0 = 58, D_NUMBER_X1 = 140, BACK_W = 16, DIAL_KEY_X = X0 + BACK_W + 4;
    private static final int D_LCD_X0 = 148, D_LCD_Y0 = 63, D_LCD_Y1 = 127, D_ROUTE_Y = 135;
    // This phone tab.
    private static final int P_OWN_CAPTION_Y = 40, P_OWN_Y = 51, P_LABEL_CAPTION_Y = 73, P_LABEL_Y = 84;
    private static final int P_TOGGLE_CAPTION_Y = 108, P_TOGGLE_Y = 119, TOGGLE_W = 70, TOGGLE_H = 15, SECOND_X = 128;
    // Radio tab.
    private static final int R_WELL_X0 = 22, R_WELL_Y0 = 38, R_WELL_X1 = 96, R_WELL_Y1 = 112, R_DIAL_X = 27, R_DIAL_Y = 43;
    private static final int R_LABEL_X = 104, R_WIN_X0 = 160, R_BAND_Y = 40, R_WIDTH_Y = 58, R_LEVEL_Y = 76, R_READOUT_Y = 96;
    private static final int R_KEEP_CAPTION_Y = 122, R_KEEP_Y = 133;
    // RTI tab.
    private static final int T_ROUTE_CAPTION_Y = 40, T_ROUTE_Y = 51, ROUTE_W = 48, ROUTE_H = 15;
    private static final int T_LOCK_Y = 78, T_ID_CAPTION_X = 112, T_ID_X0 = 160, T_ID_X1 = 196;
    private static final int T_PING_Y = 110, T_PING_W = 70, T_LCD_X0 = 104, T_LCD_Y0 = 106, T_LCD_Y1 = 130;

    private final BlockPos pos;
    private final boolean dialOnly;
    private final String initialAreaCode;
    private final String initialNumber;
    private final String initialLabel;
    private final String initialDialArea;
    private final String initialDialNumber;
    private final boolean pulseSupported;
    private boolean autoAnswer;
    private boolean pulse;
    private boolean keepLoaded;
    @Nullable
    private final RadioTuning initialTuning;
    private int tab;
    private Component name;

    private EditBox areaCodeBox;
    private EditBox numberBox;
    private EditBox labelBox;
    private EditBox dialAreaBox;
    private EditBox dialNumberBox;
    /** A key was typed into the number to call: the dial tone has stopped. */
    private boolean keyed;
    /** A radio telephone's dial screen (the settings screen knows this from its tuning). */
    private boolean radioPhone;
    private RadioDialWidget radioDial;
    private EditBox channelBox;
    private EditBox levelBox;
    private EditBox widthBox;
    /** The RTI tab: route, lock, its ID window; a ping waiting for its answer. */
    private int route = RadioRouting.DIRECT;
    private int rtiLock = RadioRouting.NO_LOCK;
    private EditBox rtiIdBox;
    private boolean pingPending;
    /** Every typed window, with the tab it is on and its frame (screen px). */
    private final List<Window> windows = new ArrayList<>();

    private record Window(EditBox box, int tab, int x0, int y0, int x1, boolean glass) {
    }

    public static TelephoneSettingsScreen settings(BlockPos pos, int areaCode, String number, String label,
                                                   String dialTarget, boolean autoAnswer, boolean pulseSupported,
                                                   boolean pulse, @Nullable RadioTuning tuning, boolean keepLoaded) {
        return new TelephoneSettingsScreen(pos, false, areaCode, number, label, dialTarget, autoAnswer, pulseSupported, pulse,
                tuning, keepLoaded);
    }

    /** The dial-out screen; {@code radio} marks a radio telephone (whose keys have no desk bell). */
    public static TelephoneSettingsScreen dial(BlockPos pos, String dialTarget, boolean radio) {
        TelephoneSettingsScreen screen = new TelephoneSettingsScreen(pos, true, 0, "", "", dialTarget, false, false, false, null, false);
        screen.radioPhone = radio;
        return screen;
    }

    private TelephoneSettingsScreen(BlockPos pos, boolean dialOnly, int areaCode, String number, String label,
                                    String dialTarget, boolean autoAnswer, boolean pulseSupported, boolean pulse,
                                    @Nullable RadioTuning tuning, boolean keepLoaded) {
        super(Lang.component(dialOnly ? "telephone.dial" : "telephone.telephone_settings"));
        this.pos = pos;
        this.dialOnly = dialOnly;
        this.initialAreaCode = String.format("%03d", areaCode);
        this.initialNumber = number;
        this.initialLabel = label;
        int dash = dialTarget.indexOf('-');
        this.initialDialArea = dash > 0 ? dialTarget.substring(0, dash) : "";
        this.initialDialNumber = dash > 0 ? dialTarget.substring(dash + 1) : "";
        this.autoAnswer = autoAnswer;
        this.pulseSupported = pulseSupported;
        this.pulse = pulse;
        this.initialTuning = tuning;
        this.keepLoaded = keepLoaded;
        this.tab = dialOnly ? TAB_DIAL : TAB_PHONE;
    }

    private boolean radio() {
        return initialTuning != null && !dialOnly;
    }

    private int left() {
        return (width - CreateStyle.BG_W) / 2;
    }

    private int top() {
        return (height - CreateStyle.frameHeight(EXTRA)) / 2;
    }

    private String[] tabNames() {
        List<String> names = new ArrayList<>();
        names.add(Lang.component("telephone.screen.tab.dial").getString());
        if (!dialOnly) {
            names.add(Lang.component("telephone.screen.this_phone").getString());
            if (radio()) {
                names.add(Lang.component("telephone.screen.radio").getString());
                names.add(Lang.component("telephone.screen.route.rti").getString());
            }
        }
        return names.toArray(String[]::new);
    }

    @Override
    protected void init() {
        windows.clear();
        name = minecraft != null && minecraft.level != null ? minecraft.level.getBlockState(pos).getBlock().getName() : title;
        dialAreaBox = window(TAB_DIAL, X0, D_WIN_Y, D_AREA_X1, true, 3, "telephone.screen.call_area_code", "telephone.screen.area",
                initialDialArea, s -> s.chars().allMatch(Character::isDigit));
        dialNumberBox = window(TAB_DIAL, D_NUMBER_X0, D_WIN_Y, D_NUMBER_X1, true, 6, "telephone.screen.call_number", "telephone.screen.number",
                initialDialNumber, s -> s.chars().allMatch(c -> Character.isDigit(c) || c == '#' || c == '*'));
        keyTones(dialAreaBox);
        keyTones(dialNumberBox);

        if (!dialOnly) {
            areaCodeBox = window(TAB_PHONE, X0, P_OWN_Y, D_AREA_X1, true, 3, "telephone.screen.area_code", "telephone.screen.area",
                    initialAreaCode, s -> s.chars().allMatch(Character::isDigit));
            numberBox = window(TAB_PHONE, D_NUMBER_X0, P_OWN_Y, D_NUMBER_X1, true, 6, "telephone.screen.number", "telephone.screen.number",
                    initialNumber, s -> s.chars().allMatch(c -> Character.isDigit(c) || c == '#' || c == '*'));
            labelBox = window(TAB_PHONE, X0, P_LABEL_Y, X1, false, 32, "telephone.label", "telephone.label", initialLabel, s -> true);
            if (radio()) {
                initRadio();
            }
        }
        showTab();
    }

    /** The frequency dial and the typed band start, kept in step; the band's width; the transmit level; the RTI tab. */
    private void initRadio() {
        int l = left(), t = top();
        radioDial = new RadioDialWidget(l + R_DIAL_X, t + R_DIAL_Y, initialTuning.channel(), S, this::dialTurned);
        addRenderableWidget(radioDial);
        Predicate<String> digits = text -> text.chars().allMatch(Character::isDigit);
        channelBox = window(TAB_RADIO, R_WIN_X0, R_BAND_Y, R_WIN_X0 + 32, false, 4, "telephone.screen.channel", null,
                Integer.toString(initialTuning.channel()), digits);
        channelBox.setResponder(text -> {
            if (!text.isEmpty()) {
                radioDial.setChannel(RadioTuning.clampChannel(Integer.parseInt(text)));
            }
        });
        widthBox = window(TAB_RADIO, R_WIN_X0, R_WIDTH_Y, R_WIN_X0 + 22, false, 2, "telephone.screen.band_width", null,
                Integer.toString(initialTuning.width()), digits);
        levelBox = window(TAB_RADIO, R_WIN_X0, R_LEVEL_Y, R_WIN_X0 + 22, false, 2, "telephone.screen.tx_level", null,
                Integer.toString(initialTuning.level()), digits);

        if (minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof RadioRouting phone) {
            route = phone.routeIndex();
            rtiLock = phone.rtiLock();
        }
        rtiIdBox = window(TAB_RTI, T_ID_X0, T_LOCK_Y + 3, T_ID_X1, false, 4, "telephone.screen.rti_id", null,
                rtiLock == RadioRouting.NO_LOCK ? "" : Integer.toString(rtiLock), digits);
    }

    /**
     * A typed window on tab {@code tab} from x {@code x0} to {@code x1} (frame px) at {@code y}: a
     * green-lit number window ({@code glass}) or a dark meter window with bright text.
     */
    private EditBox window(int tab, int x0, int y, int x1, boolean glass, int maxLength, String key, @Nullable String hint, String value,
                           Predicate<String> filter) {
        int l = left(), t = top();
        EditBox box = new EditBox(font, l + x0 + 4, t + y + 3, x1 - x0 - 8, 10, Lang.component(key));
        box.setBordered(false);
        box.setTextColor(glass ? CreateStyle.GLASS_TEXT : CreateStyle.BRIGHT);
        if (hint != null) {
            box.setHint(Lang.component(hint).withStyle(Style.EMPTY.withColor(glass ? CreateStyle.GLASS_HINT : CreateStyle.DIM)));
        }
        box.setMaxLength(maxLength);
        box.setFilter(filter);
        box.setValue(value);
        windows.add(new Window(box, tab, x0, y, x1, glass));
        addRenderableWidget(box);
        return box;
    }

    private void showTab() {
        for (Window w : windows) {
            w.box.visible = w.tab == tab;
        }
        if (radioDial != null) {
            radioDial.visible = tab == TAB_RADIO;
        }
        EditBox first = null;
        for (Window w : windows) {
            if (w.tab == tab && first == null) {
                first = w.box;
            }
        }
        setFocused(first);
    }

    /** The typed exchange ID, or {@link RadioRouting#NO_LOCK}. */
    private int typedRtiId() {
        String text = rtiIdBox.getValue();
        int id = text.isEmpty() ? RadioRouting.NO_LOCK : Integer.parseInt(text);
        return id < 1 || id > RadioRouting.MAX_LOCK ? RadioRouting.NO_LOCK : id;
    }

    private void sendRoute(boolean ping) {
        PacketDistributor.sendToServer(new RadioRoutePacket(pos, route, rtiLock, ping));
    }

    @Nullable
    private RadioRouting routing() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof RadioRouting phone
                ? phone : null;
    }

    @Nullable
    private TelephoneCore core() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof CioTelephone phone
                ? phone.telephoneCore() : null;
    }

    @Nullable
    private TelephoneNode node() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof TelephoneNode node
                ? node : null;
    }

    /** The dial moved: the typed channel follows (without echoing back into the dial). */
    private void dialTurned(int channel) {
        String text = Integer.toString(channel);
        if (!text.equals(channelBox.getValue())) {
            channelBox.setValue(text);
        }
    }

    private int typedWidth() {
        String text = widthBox.getValue();
        return RadioTuning.clampWidth(radioDial.channel(), text.isEmpty() ? 1 : Integer.parseInt(text));
    }

    private int typedLevel() {
        String text = levelBox.getValue();
        return text.isEmpty() ? 0 : RadioTuning.clampLevel(Integer.parseInt(text));
    }

    @Override
    public void tick() {
        super.tick();
        // As on a real phone, the dial tone stops at the first key.
        if (dialOnly && !keyed) {
            TelephoneClient.keepDialTone(pos);
        }
        RadioRouting phone = rtiIdBox != null ? routing() : null;
        if (pingPending && phone != null && phone.pingedId() != RadioRouting.NO_LOCK) {
            pingPending = false;
            if (rtiIdBox.getValue().isEmpty()) {
                rtiIdBox.setValue(Integer.toString(phone.pingedId()));
            }
        }
    }

    /** Each key typed into {@code box} sounds its keypad tone at the phone. */
    private void keyTones(EditBox box) {
        String[] last = {box.getValue()};
        box.setResponder(text -> {
            String before = last[0];
            last[0] = text;
            if (text.length() != before.length() + 1) {
                return;
            }
            int i = 0;
            while (i < before.length() && text.charAt(i) == before.charAt(i)) {
                i++;
            }
            keyed = true;
            TelephoneClient.keyTone(pos, text.charAt(i), initialTuning == null && !radioPhone);
        });
    }

    private void backspace() {
        EditBox box = !dialNumberBox.getValue().isEmpty() ? dialNumberBox : dialAreaBox;
        String value = box.getValue();
        if (!value.isEmpty()) {
            box.setValue(value.substring(0, value.length() - 1));
        }
        setFocused(box);
    }

    // --- input ------------------------------------------------------------------------

    private boolean in(double mx, double my, int x, int y, int w, int h) {
        return CreateStyle.in(mx, my, left() + x, top() + y, w, h);
    }

    private void click(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4f));
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int l = left(), t = top();
            int clicked = CreateStyle.tabAt(l + TAB_X, t + TAB_Y, TAB_W, TAB_H, tabNames().length, mx, my);
            if (clicked >= 0) {
                if (clicked != tab) {
                    tab = clicked;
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
            switch (tab) {
                case TAB_DIAL -> {
                    if (in(mx, my, X0, D_KEYS_Y, BACK_W, D_KEY_H)) {
                        backspace();
                        click(0.9f);
                        return true;
                    }
                    if (in(mx, my, DIAL_KEY_X, D_KEYS_Y, D_NUMBER_X1 - DIAL_KEY_X, D_KEY_H)) {
                        PacketDistributor.sendToServer(new TelephoneDialPacket(pos, dialTarget(), true));
                        click(1.2f);
                        return true;
                    }
                }
                case TAB_PHONE -> {
                    if (in(mx, my, X0, P_TOGGLE_Y, TOGGLE_W, TOGGLE_H)) {
                        autoAnswer = !autoAnswer;
                        click(autoAnswer ? 1.2f : 0.9f);
                        return true;
                    }
                    if (pulseSupported && in(mx, my, SECOND_X, P_TOGGLE_Y, TOGGLE_W, TOGGLE_H)) {
                        pulse = !pulse;
                        click(pulse ? 1.2f : 0.9f);
                        return true;
                    }
                }
                case TAB_RADIO -> {
                    if (in(mx, my, X0, R_KEEP_Y, TOGGLE_W, TOGGLE_H)) {
                        keepLoaded = !keepLoaded;
                        click(keepLoaded ? 0.8f : 0.7f);
                        return true;
                    }
                }
                default -> {
                    for (int i = 0; i < 3; i++) {
                        if (in(mx, my, X0 + i * ROUTE_W, T_ROUTE_Y, ROUTE_W, ROUTE_H)) {
                            if (route != i) {
                                route = i;
                                sendRoute(false);
                                click(1.1f);
                            }
                            return true;
                        }
                    }
                    if (in(mx, my, X0, T_LOCK_Y, T_ID_CAPTION_X - X0 - 4, RTI_KEY)) {
                        if (rtiLock != RadioRouting.NO_LOCK) {
                            rtiLock = RadioRouting.NO_LOCK;
                            click(0.9f);
                        } else if (typedRtiId() != RadioRouting.NO_LOCK) {
                            rtiLock = typedRtiId();
                            click(1.2f);
                        } else {
                            click(0.6f); // nothing to lock to
                            return true;
                        }
                        sendRoute(false);
                        return true;
                    }
                    if (in(mx, my, X0, T_PING_Y, T_PING_W, D_KEY_H)) {
                        pingPending = true;
                        sendRoute(true);
                        click(1.4f);
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    // --- drawing --------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int l = left(), t = top();
        CreateStyle.frame(g, l, t, EXTRA);
        CreateStyle.card(g, l + CARD_X0, t + CARD_Y0, CARD_X1 - CARD_X0, CARD_Y1 - CARD_Y0);
        CreateStyle.tabs(g, font, l + TAB_X, t + TAB_Y, TAB_W, TAB_H, tabNames(), tab, mouseX, mouseY);
        for (Window w : windows) {
            if (w.tab != tab) {
                continue;
            }
            if (w.glass) {
                CreateStyle.glass(g, l + w.x0, t + w.y0, l + w.x1, t + w.y0 + WINDOW_H, w.box.isFocused());
            } else {
                CreateStyle.sunken(g, l + w.x0, t + w.y0, l + w.x1, t + w.y0 + WINDOW_H);
            }
        }
        if (tab == TAB_RADIO) {
            CreateStyle.sunken(g, l + R_WELL_X0, t + R_WELL_Y0, l + R_WELL_X1, t + R_WELL_Y1);
        }
    }

    /** No world blur behind this screen: the phone being set stays in view (user rule). */
    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int l = left(), t = top();
        TelephoneCore core = core();
        TelephoneCore.VisorStatus status = core != null ? core.visorStatus() : null;
        CreateStyle.header(g, font, l, t, TelephoneScreen.header(status), name, status == null ? null
                : Lang.component("telephone.visor." + status.key()).getString());
        switch (tab) {
            case TAB_DIAL -> drawDial(g, core, status, l, t, mouseX, mouseY);
            case TAB_PHONE -> drawPhone(g, l, t, mouseX, mouseY);
            case TAB_RADIO -> drawRadio(g, l, t, mouseX, mouseY);
            default -> drawRti(g, l, t, mouseX, mouseY);
        }
        Component line = footerLine(core, status);
        CreateStyle.footer(g, font, l, t, EXTRA, TelephoneScreen.footerLamp(status), line, mouseX, mouseY);

        Component tip = tooltip(mouseX, mouseY, line);
        if (tip != null) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            g.renderTooltip(font, font.split(tip, 200), mouseX, mouseY);
            g.pose().popPose();
        }
    }

    private Component footerLine(@Nullable TelephoneCore core, @Nullable TelephoneCore.VisorStatus status) {
        Component call = TelephoneScreen.callLine(core, status);
        if (call != null) {
            return call;
        }
        return Lang.component(switch (tab) {
            case TAB_DIAL -> "telephone.screen.status.free_keypad";
            case TAB_PHONE -> "telephone.screen.status.notes_radio";
            case TAB_RADIO -> "telephone.screen.status.radio";
            default -> "telephone.screen.status.rti";
        });
    }

    private void caption(GuiGraphics g, String key, int x, int y, int room) {
        CreateStyle.fitLeft(g, font, Lang.component(key).getString(), left() + x, top() + y, room, CreateStyle.TEXT_DARK, false);
    }

    private void drawDial(GuiGraphics g, @Nullable TelephoneCore core, @Nullable TelephoneCore.VisorStatus status, int l, int t,
                          int mx, int my) {
        caption(g, "telephone.screen.number_to_call", X0, D_CAPTION_Y, D_NUMBER_X1 - X0);
        CreateStyle.fitCentered(g, font, "-", l + (D_AREA_X1 + D_NUMBER_X0) / 2.0, t + D_WIN_Y + 3, 6, CreateStyle.TEXT_DARK, false);
        CreateStyle.key(g, font, l + X0, t + D_KEYS_Y, BACK_W, D_KEY_H, "<", false, in(mx, my, X0, D_KEYS_Y, BACK_W, D_KEY_H), 0);
        boolean inUse = TelephoneClient.lineInUse(pos);
        int keyW = D_NUMBER_X1 - DIAL_KEY_X;
        CreateStyle.key(g, font, l + DIAL_KEY_X, t + D_KEYS_Y, keyW, D_KEY_H,
                Lang.component(inUse ? "telephone.screen.hang_up_key" : "telephone.screen.dial_key").getString(), inUse,
                in(mx, my, DIAL_KEY_X, D_KEYS_Y, keyW, D_KEY_H), 12);
        CreateStyle.lamp(g, l + DIAL_KEY_X + 5, t + D_KEYS_Y + 6 + (inUse ? 1 : 0), 5, CreateStyle.LAMP_GREEN, inUse);
        TelephoneScreen.phoneLcd(g, font, node(), core, status, l + D_LCD_X0, t + D_LCD_Y0, l + X1 + 4, t + D_LCD_Y1);
        RadioRouting phone = routing();
        if (phone != null) {
            CreateStyle.glass(g, l + X0, t + D_ROUTE_Y, l + X1 + 4, t + D_ROUTE_Y + WINDOW_H, false);
            CreateStyle.fitLeft(g, font, phone.routingReadout().getString(), l + X0 + 4, t + D_ROUTE_Y + 3, X1 - X0 - 4,
                    CreateStyle.GLASS_TEXT, false);
        }
    }

    private void drawPhone(GuiGraphics g, int l, int t, int mx, int my) {
        caption(g, "telephone.screen.this_phone", X0, P_OWN_CAPTION_Y, D_NUMBER_X1 - X0);
        CreateStyle.fitCentered(g, font, "-", l + (D_AREA_X1 + D_NUMBER_X0) / 2.0, t + P_OWN_Y + 3, 6, CreateStyle.TEXT_DARK, false);
        caption(g, "telephone.label", X0, P_LABEL_CAPTION_Y, X1 - X0);
        String off = Lang.component("comms_relay.visor.off").getString(), on = Lang.component("comms_relay.visor.on").getString();
        caption(g, "telephone.auto_answer", X0, P_TOGGLE_CAPTION_Y, SECOND_X - X0 - 4);
        CreateStyle.toggle(g, font, l + X0, t + P_TOGGLE_Y, TOGGLE_W, TOGGLE_H, off, on, autoAnswer,
                in(mx, my, X0, P_TOGGLE_Y, TOGGLE_W, TOGGLE_H));
        if (pulseSupported) {
            caption(g, "telephone.pulse_3s", SECOND_X, P_TOGGLE_CAPTION_Y, X1 - SECOND_X);
            CreateStyle.toggle(g, font, l + SECOND_X, t + P_TOGGLE_Y, TOGGLE_W, TOGGLE_H, off, on, pulse,
                    in(mx, my, SECOND_X, P_TOGGLE_Y, TOGGLE_W, TOGGLE_H));
        }
    }

    private void drawRadio(GuiGraphics g, int l, int t, int mx, int my) {
        int room = R_WIN_X0 - R_LABEL_X - 4;
        caption(g, "telephone.screen.band_start", R_LABEL_X, R_BAND_Y + 3, room);
        caption(g, "telephone.screen.band_width", R_LABEL_X, R_WIDTH_Y + 3, room);
        caption(g, "telephone.screen.tx_level", R_LABEL_X, R_LEVEL_Y + 3, room);
        CreateStyle.fitRight(g, font, Lang.component("telephone.screen.channel_range", RadioTuning.MIN_CHANNEL, RadioTuning.MAX_CHANNEL)
                .getString(), l + X1, t + R_BAND_Y + 3, X1 - R_WIN_X0 - 36 + 4, CreateStyle.TEXT_DARK, false);
        CreateStyle.fitRight(g, font, "1-" + RadioTuning.MAX_WIDTH, l + X1, t + R_WIDTH_Y + 3, X1 - R_WIN_X0 - 26, CreateStyle.TEXT_DARK, false);
        CreateStyle.fitRight(g, font, "0-" + RadioTuning.MAX_LEVEL, l + X1, t + R_LEVEL_Y + 3, X1 - R_WIN_X0 - 26, CreateStyle.TEXT_DARK, false);

        // The band it takes and how far it reaches, in the phone's green readout.
        int start = radioDial.channel();
        CreateStyle.glass(g, l + R_LABEL_X, t + R_READOUT_Y, l + X1, t + R_READOUT_Y + WINDOW_H, false);
        int half = (X1 - R_LABEL_X) / 2 - 6;
        CreateStyle.fitLeft(g, font, Lang.component("telephone.screen.band_range", start, start + typedWidth() - 1).getString(),
                l + R_LABEL_X + 4, t + R_READOUT_Y + 3, half, CreateStyle.GLASS_TEXT, false);
        CreateStyle.fitRight(g, font, Lang.component("telephone.screen.reach_short", typedLevel() * 40).getString(),
                l + X1 - 4, t + R_READOUT_Y + 3, half, CreateStyle.GLASS_TEXT, false);

        caption(g, "telephone.screen.keep_loaded", X0, R_KEEP_CAPTION_Y, X1 - X0);
        CreateStyle.toggle(g, font, l + X0, t + R_KEEP_Y, TOGGLE_W, TOGGLE_H, Lang.component("comms_relay.visor.off").getString(),
                Lang.component("comms_relay.visor.on").getString(), keepLoaded, in(mx, my, X0, R_KEEP_Y, TOGGLE_W, TOGGLE_H));
    }

    private void drawRti(GuiGraphics g, int l, int t, int mx, int my) {
        caption(g, "telephone.screen.route", X0, T_ROUTE_CAPTION_Y, X1 - X0);
        String[] names = {"direct", "rti", "off"};
        for (int i = 0; i < names.length; i++) {
            CreateStyle.segment(g, font, l + X0 + i * ROUTE_W, t + T_ROUTE_Y, ROUTE_W, ROUTE_H,
                    Lang.component("telephone.screen.route." + names[i]).getString(), route == i,
                    in(mx, my, X0 + i * ROUTE_W, T_ROUTE_Y, ROUTE_W, ROUTE_H));
        }
        boolean locked = rtiLock != RadioRouting.NO_LOCK;
        g.blit(TEXTURE, l + X0, t + T_LOCK_Y, locked ? RTI_KEY_LOCKED_U : RTI_KEY_U, RTI_KEY_V, RTI_KEY, RTI_KEY, TEX, TEX);
        boolean keyHot = in(mx, my, X0, T_LOCK_Y, T_ID_CAPTION_X - X0 - 4, RTI_KEY);
        CreateStyle.fitLeft(g, font, Lang.component("telephone.screen.rti_lock").getString(), l + X0 + RTI_KEY + 4, t + T_LOCK_Y + 6,
                T_ID_CAPTION_X - X0 - RTI_KEY - 10, keyHot ? 0xFF2A2A2A : CreateStyle.TEXT_DARK, false);
        caption(g, "telephone.screen.rti_id", T_ID_CAPTION_X, T_LOCK_Y + 6, T_ID_X0 - T_ID_CAPTION_X - 4);

        CreateStyle.key(g, font, l + X0, t + T_PING_Y, T_PING_W, D_KEY_H, Lang.component("telephone.screen.ping_rti").getString(),
                pingPending, in(mx, my, X0, T_PING_Y, T_PING_W, D_KEY_H), 0);
        CreateStyle.lcd(g, l + T_LCD_X0, t + T_LCD_Y0, l + X1 + 4, t + T_LCD_Y1, true, route == RadioRouting.RTI);
        RadioRouting phone = routing();
        if (phone != null) {
            CreateStyle.lcdText(g, font, phone.routingReadout().getString(), (l + T_LCD_X0 + l + X1 + 4) / 2.0, t + T_LCD_Y0 + 9,
                    X1 + 4 - T_LCD_X0 - 14, VisorText.LCD_INK, 1);
        }
    }

    @Nullable
    private Component tooltip(int mx, int my, Component footer) {
        int l = left(), t = top();
        if (CreateStyle.overSlot(mx, my, l, t, EXTRA)) {
            return footer;
        }
        int hovered = CreateStyle.tabAt(l + TAB_X, t + TAB_Y, TAB_W, TAB_H, tabNames().length, mx, my);
        if (hovered >= 0) {
            return Lang.component(TAB_TOOLTIPS[hovered]);
        }
        for (Window w : windows) {
            if (w.tab == tab && in(mx, my, w.x0, w.y0, w.x1 - w.x0, WINDOW_H)) {
                return w.box == rtiIdBox ? Lang.component("telephone.screen.rti_id_tooltip") : w.box.getMessage();
            }
        }
        switch (tab) {
            case TAB_DIAL -> {
                if (in(mx, my, X0, D_KEYS_Y, BACK_W, D_KEY_H)) {
                    return Lang.component("telephone.screen.backspace");
                }
                if (in(mx, my, DIAL_KEY_X, D_KEYS_Y, D_NUMBER_X1 - DIAL_KEY_X, D_KEY_H)) {
                    return Lang.component(TelephoneClient.lineInUse(pos) ? "telephone.screen.hang_up_tooltip" : "telephone.screen.dial_key_tooltip");
                }
                if (in(mx, my, D_LCD_X0, D_LCD_Y0, X1 + 4 - D_LCD_X0, D_LCD_Y1 - D_LCD_Y0)) {
                    return Lang.component("telephone.screen.lcd_tooltip");
                }
            }
            case TAB_PHONE -> {
                if (in(mx, my, X0, P_TOGGLE_Y, TOGGLE_W, TOGGLE_H)) {
                    return Lang.component("telephone.screen.auto_answer_tooltip");
                }
                if (pulseSupported && in(mx, my, SECOND_X, P_TOGGLE_Y, TOGGLE_W, TOGGLE_H)) {
                    return Lang.component("telephone.calls_placed_from_this_phone_make_th");
                }
            }
            case TAB_RADIO -> {
                if (radioDial != null && radioDial.isHovered()) {
                    return Lang.component("telephone.screen.dial_tooltip");
                }
                if (in(mx, my, X0, R_KEEP_Y, TOGGLE_W, TOGGLE_H)) {
                    return Lang.component("telephone.screen.keep_loaded_tooltip");
                }
                if (in(mx, my, R_LABEL_X, R_READOUT_Y, X1 - R_LABEL_X, WINDOW_H)) {
                    return Lang.component("telephone.screen.reach", typedLevel() * 40);
                }
            }
            default -> {
                String[] names = {"direct", "rti", "off"};
                for (int i = 0; i < 3; i++) {
                    if (in(mx, my, X0 + i * ROUTE_W, T_ROUTE_Y, ROUTE_W, ROUTE_H)) {
                        return Lang.component("telephone.screen.route." + names[i] + "_tooltip");
                    }
                }
                if (in(mx, my, X0, T_LOCK_Y, T_ID_CAPTION_X - X0 - 4, RTI_KEY)) {
                    return Lang.component("telephone.screen.rti_lock_tooltip");
                }
                if (in(mx, my, X0, T_PING_Y, T_PING_W, D_KEY_H)) {
                    return Lang.component("telephone.screen.ping_rti_tooltip");
                }
            }
        }
        return null;
    }

    /** The number in the calls windows, formatted {@code AAA-NNNNNN}, or empty. */
    private String dialTarget() {
        String dialNumber = dialNumberBox.getValue();
        return dialNumber.isEmpty() ? "" : TelephoneNumbers.formatNumber(parseArea(dialAreaBox.getValue()), dialNumber);
    }

    @Override
    public void removed() {
        String dialTarget = dialTarget();
        if (dialOnly) {
            PacketDistributor.sendToServer(new TelephoneDialPacket(pos, dialTarget));
            return;
        }
        PacketDistributor.sendToServer(new TelephoneSettingsPacket(pos, parseArea(areaCodeBox.getValue()),
                numberBox.getValue(), labelBox.getValue(), dialTarget, autoAnswer, pulseSupported && pulse));
        if (radioDial != null) {
            PacketDistributor.sendToServer(new RadioTuningPacket(pos, radioDial.channel(), typedLevel(), typedWidth()));
            PacketDistributor.sendToServer(new RadioKeepLoadedPacket(pos, keepLoaded));
        }
    }

    private static int parseArea(String value) {
        return value.isEmpty() ? 0 : Integer.parseInt(value);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
