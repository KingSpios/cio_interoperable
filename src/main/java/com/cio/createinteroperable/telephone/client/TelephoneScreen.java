package com.cio.createinteroperable.telephone.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.ChatFormatting;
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

import java.util.function.Predicate;
import com.cio.createinteroperable.telephone.CioTelephone;
import com.cio.createinteroperable.telephone.TelephoneCore;
import com.cio.createinteroperable.telephone.TelephoneDialPacket;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.TelephoneNumbers;
import com.cio.createinteroperable.telephone.TelephoneSettingsPacket;

/**
 * The screen of every ordinary (non-radio) telephone: CIO's Interoperable, CPG and CEE
 * telephones and Iden's Decor's. In CIO's Create style ({@link CreateStyle}, the
 * {@code cio-create-style-ui} skill): Create's schedule frame, a header coloured by the line's
 * state, folder tabs on a schedule card, the schedule's footer saying what is going on.
 * <ul>
 *   <li><b>Dial</b> tab: the rotary dial (drag a hole round to the finger stop and let go;
 *       {@link RotaryDialWidget}) on a dark well, the number to call in the phone's green-lit
 *       windows (type or dial into them, {@code <} erases), the Dial key (lamp lit and reading
 *       Hang up while the line is in use) and the phone's own lit LCD: network, number, label,
 *       line state and far end, as its visors show them.</li>
 *   <li><b>This phone</b> tab (settings only): the paper notes stuck on the phone, its own
 *       Area Code + Number and Label in ink on pencil lines, and Auto-Answer and (CIO's own
 *       telephones only) Pulse (3s) as boxes to tick (art from {@code textures/gui/telephone_gray.png},
 *       made by {@code z_working_assets/gui/telephone_gui.py}, at 2 screen px per art px).</li>
 * </ul>
 * Settings mode (CIO: right-click the back plate; Iden: sneak + right-click) opens on This phone
 * and saves a {@link TelephoneSettingsPacket}; dial mode (CIO: right-click the front) has the
 * Dial tab only, sends a {@link TelephoneDialPacket} and keeps the dial tone playing until the
 * first key. Radio telephones have {@link TelephoneSettingsScreen}. Field conventions: area
 * code up to 3 digits; number up to 6 of digits, {@code #} and {@code *}. Saved when the screen
 * closes (Done or Esc). Each key typed (or dialled) sounds its keypad tone and Create's desk bell.
 */
public class TelephoneScreen extends Screen {
    private static final ResourceLocation TEXTURE = CreateInteroperable.rl("textures/gui/telephone_gray.png");
    private static final int SHEET = 256;
    /** The notes are pixel art at 2 screen px per art px. */
    private static final int S = 2;
    /** Taller than the schedule by this much: the three notes stacked. */
    static final int EXTRA = 24;

    static final int TAB_X = 20, TAB_Y = 18, TAB_W = 70, TAB_H = 13;
    static final int CARD_X0 = 18, CARD_Y0 = TAB_Y + TAB_H, CARD_X1 = 233, CARD_Y1 = 186 + EXTRA;

    // Dial tab: the dial's well on the left, the calls column on the right.
    private static final int WELL_X0 = 22, WELL_Y0 = 58, WELL_X1 = 140, WELL_Y1 = 182, DIAL_X = 25, DIAL_Y = 64;
    static final int COL_X0 = 146, COL_X1 = 229, CALLS_CAPTION_Y = 62, CALLS_Y = 73, WINDOW_H = 14;
    static final int AREA_X1 = 172, NUMBER_X0 = 178;
    static final int KEYS_Y = 91, KEY_H = 18, BACK_W = 16, DIAL_KEY_X = COL_X0 + BACK_W + 4;
    static final int PHONE_LCD_Y0 = 115, PHONE_LCD_Y1 = 179;

    // This phone tab: the notes (sheet sprites), centred on the card.
    private static final int NOTE_X = 42, NOTE_A_TOP = 36, NOTE_B_TOP = 127, NOTE_C_TOP = 168;
    private static final int PAPER_W = 82, NOTE_A_H = 40, NOTE_H = 15, TAPE = 3;
    private static final int NOTE_A_V = 125, NOTE_B_V = 170, NOTE_C_V = 190;
    private static final int CHECK_U = 100, CHECK_V = 125, CHECK_W = 11, CHECK_H = 10;

    private static final int INK = 0xFF2B3C78;
    private static final int INK_HOVER = 0xFF0E1A55;
    private static final int PENCIL = 0xFF7A776F;
    private static final int PENCIL_HINT = 0xFF707794;

    private static final int TAB_DIAL = 0, TAB_PHONE = 1;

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
    private int tab;
    /** The header's title: the phone's own name. */
    private Component name;

    private EditBox areaCodeBox;
    private EditBox numberBox;
    private EditBox labelBox;
    private EditBox dialAreaBox;
    private EditBox dialNumberBox;
    private RotaryDialWidget dial;
    /** The calls box the dial's digits go to: the one last typed in. */
    private EditBox active;
    /** A key was typed or dialled into the number to call: the dial tone has stopped. */
    private boolean keyed;

    public static TelephoneScreen settings(BlockPos pos, int areaCode, String number, String label, String dialTarget,
                                           boolean autoAnswer, boolean pulseSupported, boolean pulse) {
        return new TelephoneScreen(pos, false, areaCode, number, label, dialTarget, autoAnswer, pulseSupported, pulse);
    }

    public static TelephoneScreen dial(BlockPos pos, String dialTarget) {
        return new TelephoneScreen(pos, true, 0, "", "", dialTarget, false, false, false);
    }

    private TelephoneScreen(BlockPos pos, boolean dialOnly, int areaCode, String number, String label, String dialTarget,
                            boolean autoAnswer, boolean pulseSupported, boolean pulse) {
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
        this.tab = dialOnly ? TAB_DIAL : TAB_PHONE;
    }

    // --- layout ----------------------------------------------------------------------

    private int left() {
        return (width - CreateStyle.BG_W) / 2;
    }

    private int top() {
        return (height - CreateStyle.frameHeight(EXTRA)) / 2;
    }

    /** Screen x of art x {@code artX} on the notes. */
    private int nx(double artX) {
        return left() + NOTE_X + (int) Math.round(artX * S);
    }

    /** Screen y of art y {@code artY} below the top of a note's sprite at {@code noteTop}. */
    private int ny(int noteTop, double artY) {
        return top() + noteTop + (int) Math.round(artY * S);
    }

    @Override
    protected void init() {
        name = minecraft != null && minecraft.level != null ? minecraft.level.getBlockState(pos).getBlock().getName() : title;
        int l = left(), t = top();
        dialAreaBox = glassBox(l + COL_X0, l + AREA_X1, t + CALLS_Y, 3, "telephone.screen.call_area_code", "telephone.screen.area",
                initialDialArea, s -> s.chars().allMatch(Character::isDigit));
        dialNumberBox = glassBox(l + NUMBER_X0, l + COL_X1, t + CALLS_Y, 6, "telephone.screen.call_number", "telephone.screen.number",
                initialDialNumber, s -> s.chars().allMatch(c -> Character.isDigit(c) || c == '#' || c == '*'));
        keyTones(dialAreaBox);
        keyTones(dialNumberBox);
        active = dialAreaBox;
        dial = new RotaryDialWidget(l + DIAL_X, t + DIAL_Y, S, this::dialled);
        addRenderableWidget(dial);

        if (!dialOnly) {
            int row1 = TAPE + 12, row2 = TAPE + 25;
            areaCodeBox = noteBox(6, row1, 24, 3, "telephone.screen.area_code", "telephone.screen.area", initialAreaCode,
                    s -> s.chars().allMatch(Character::isDigit));
            numberBox = noteBox(30, row1, 76, 6, "telephone.screen.number", "telephone.screen.number", initialNumber,
                    s -> s.chars().allMatch(c -> Character.isDigit(c) || c == '#' || c == '*'));
            labelBox = noteBox(6, row2, 76, 32, "telephone.label", "telephone.label", initialLabel, s -> true);
        }
        showTab();
    }

    /** A box typed into a green-lit number window from screen x {@code x0} to {@code x1}. */
    private EditBox glassBox(int x0, int x1, int y, int maxLength, String key, String hint, String value, Predicate<String> filter) {
        EditBox box = new EditBox(font, x0 + 4, y + 3, x1 - x0 - 8, 10, Lang.component(key));
        box.setBordered(false);
        box.setTextColor(CreateStyle.GLASS_TEXT);
        box.setHint(Lang.component(hint).withStyle(Style.EMPTY.withColor(CreateStyle.GLASS_HINT)));
        box.setMaxLength(maxLength);
        box.setFilter(filter);
        box.setValue(value);
        addRenderableWidget(box);
        return box;
    }

    /** A box written on note A: ink on a pencil line from art x {@code x0} to {@code x1}, the row starting at {@code row}. */
    private EditBox noteBox(int x0, int row, int x1, int maxLength, String key, String hint, String value, Predicate<String> filter) {
        EditBox box = new EditBox(font, nx(x0) + 1, ny(NOTE_A_TOP, row) + 5, (x1 - x0) * S - 2, 10, Lang.component(key));
        box.setBordered(false);
        box.setTextColor(INK);
        box.setHint(Lang.component(hint).withStyle(Style.EMPTY.withColor(PENCIL_HINT)));
        box.setMaxLength(maxLength);
        box.setFilter(filter);
        box.setValue(value);
        addRenderableWidget(box);
        return box;
    }

    /** Only the tab in front's widgets are shown and take input. */
    private void showTab() {
        boolean dialTab = tab == TAB_DIAL;
        dialAreaBox.visible = dialNumberBox.visible = dial.visible = dialTab;
        if (!dialOnly) {
            areaCodeBox.visible = numberBox.visible = labelBox.visible = !dialTab;
        }
        setFocused(dialTab ? active : areaCodeBox);
    }

    private String[] tabNames() {
        return dialOnly ? new String[]{Lang.component("telephone.screen.tab.dial").getString()}
                : new String[]{Lang.component("telephone.screen.tab.dial").getString(),
                Lang.component("telephone.screen.this_phone").getString()};
    }

    // --- the dial and the keys ------------------------------------------------------------

    /** A digit dialled on the rotary dial: it goes into the calls box last typed in, on to the number after 3 area digits. */
    private void dialled(int digit) {
        EditBox box = active;
        box.setValue(box.getValue() + digit);
        if (box == dialAreaBox && box.getValue().length() >= 3) {
            active = dialNumberBox;
        }
        setFocused(active);
    }

    private void backspace() {
        EditBox box = !dialNumberBox.getValue().isEmpty() ? dialNumberBox : dialAreaBox;
        String value = box.getValue();
        if (!value.isEmpty()) {
            box.setValue(value.substring(0, value.length() - 1));
        }
        active = box;
        setFocused(box);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // Clicking the dial takes the focus off the calls box: remember which one the digits are for.
        if (dialAreaBox.isFocused()) {
            active = dialAreaBox;
        } else if (dialNumberBox.isFocused()) {
            active = dialNumberBox;
        }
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
            if (tab == TAB_DIAL) {
                if (in(mx, my, COL_X0, KEYS_Y, BACK_W, KEY_H)) {
                    backspace();
                    click(0.9f);
                    return true;
                }
                if (in(mx, my, DIAL_KEY_X, KEYS_Y, COL_X1 - DIAL_KEY_X, KEY_H)) {
                    PacketDistributor.sendToServer(new TelephoneDialPacket(pos, dialTarget(), true));
                    click(1.2f);
                    return true;
                }
            } else {
                if (in(mx, my, NOTE_X, NOTE_B_TOP + TAPE * S, PAPER_W * S, NOTE_H * S)) {
                    autoAnswer = !autoAnswer;
                    pencil();
                    return true;
                }
                if (pulseSupported && in(mx, my, NOTE_X, NOTE_C_TOP + TAPE * S, PAPER_W * S, NOTE_H * S)) {
                    pulse = !pulse;
                    pencil();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    /** The dial is let go wherever the mouse is: a release outside it would never reach it. */
    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dial.release();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public void tick() {
        super.tick();
        // As on a real phone, the dial tone stops at the first key.
        if (dialOnly && !keyed) {
            TelephoneClient.keepDialTone(pos);
        }
    }

    /** Each key typed (or dialled) into {@code box} sounds its keypad tone and the desk bell at the phone. */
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
            TelephoneClient.keyTone(pos, text.charAt(i), true);
        });
    }

    private boolean in(double mx, double my, int x, int y, int w, int h) {
        return CreateStyle.in(mx, my, left() + x, top() + y, w, h);
    }

    private void click(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4f));
        }
    }

    /** A box ticked or crossed out on a note: the scratch of a pencil. */
    private void pencil() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.6f, 0.5f));
        }
    }

    // --- drawing --------------------------------------------------------------------

    /** The frame, card, tabs and the tab's wells and papers under the widgets (Screen.render calls this first). */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int l = left(), t = top();
        CreateStyle.frame(g, l, t, EXTRA);
        CreateStyle.card(g, l + CARD_X0, t + CARD_Y0, CARD_X1 - CARD_X0, CARD_Y1 - CARD_Y0);
        CreateStyle.tabs(g, font, l + TAB_X, t + TAB_Y, TAB_W, TAB_H, tabNames(), tab, mouseX, mouseY);
        if (tab == TAB_DIAL) {
            CreateStyle.sunken(g, l + WELL_X0, t + WELL_Y0, l + WELL_X1, t + WELL_Y1);
            CreateStyle.glass(g, l + COL_X0, t + CALLS_Y, l + AREA_X1, t + CALLS_Y + WINDOW_H, dialAreaBox.isFocused());
            CreateStyle.glass(g, l + NUMBER_X0, t + CALLS_Y, l + COL_X1, t + CALLS_Y + WINDOW_H, dialNumberBox.isFocused());
        } else {
            art(g, 0, NOTE_A_V, PAPER_W + 1, TAPE + NOTE_A_H + 1, NOTE_A_TOP);
            art(g, 0, NOTE_B_V, PAPER_W + 1, TAPE + NOTE_H + 1, NOTE_B_TOP);
            if (pulseSupported) {
                art(g, 0, NOTE_C_V, PAPER_W + 1, TAPE + NOTE_H + 1, NOTE_C_TOP);
            }
        }
    }

    /** A note's sprite, {@code w x h} art px from (u, v) on the sheet, its top at {@code noteTop}. */
    private void art(GuiGraphics g, int u, int v, int w, int h, int noteTop) {
        g.blit(TEXTURE, nx(0), ny(noteTop, 0), w * S, h * S, u, v, w, h, SHEET, SHEET);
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
        CreateStyle.header(g, font, l, t, header(status), name, status == null ? null
                : Lang.component("telephone.visor." + status.key()).getString());
        if (tab == TAB_DIAL) {
            drawDialTab(g, core, status, l, t, mouseX, mouseY);
        } else {
            drawNotes(g, mouseX, mouseY);
        }
        Component line = footerLine(core, status);
        CreateStyle.footer(g, font, l, t, EXTRA, footerLamp(status), line, mouseX, mouseY);

        Component tip = tooltip(mouseX, mouseY, line, core);
        if (tip != null) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            g.renderTooltip(font, font.split(tip, 200), mouseX, mouseY);
            g.pose().popPose();
        }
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

    static CreateStyle.Header header(@Nullable TelephoneCore.VisorStatus status) {
        if (status == null) {
            return CreateStyle.Header.SLATE;
        }
        return switch (status) {
            case FREE -> CreateStyle.Header.SLATE;
            case IN_CALL -> CreateStyle.Header.GREEN;
            default -> CreateStyle.Header.AMBER;
        };
    }

    static int footerLamp(@Nullable TelephoneCore.VisorStatus status) {
        if (status == null || status == TelephoneCore.VisorStatus.FREE) {
            return CreateStyle.LAMP_GREEN;
        }
        if (status == TelephoneCore.VisorStatus.IN_CALL) {
            return CreateStyle.LAMP_BLUE;
        }
        return (System.currentTimeMillis() / 400) % 2 == 0 ? CreateStyle.LAMP_AMBER : 0xFF6A4A18;
    }

    /** What is going on, for the footer: the call first; otherwise how to use the tab in front. */
    private Component footerLine(@Nullable TelephoneCore core, @Nullable TelephoneCore.VisorStatus status) {
        Component call = callLine(core, status);
        if (call != null) {
            return call;
        }
        return Lang.component(tab == TAB_DIAL ? "telephone.screen.status.free" : "telephone.screen.status.notes");
    }

    /** The call's sentence while the line is in use, else null. Shared with the radio phone's screen. */
    @Nullable
    static Component callLine(@Nullable TelephoneCore core, @Nullable TelephoneCore.VisorStatus status) {
        if (core == null || status == null || status == TelephoneCore.VisorStatus.FREE) {
            return null;
        }
        String far = farEnd(core);
        return switch (status) {
            case INCOMING -> Lang.component("telephone.screen.status.incoming", far);
            case CALLING -> Lang.component("telephone.screen.status.calling", far);
            default -> Lang.component("telephone.screen.status.in_call", far);
        };
    }

    /** The far end as the visor names it: its label, else its number, else dashes. */
    static String farEnd(TelephoneCore core) {
        String label = core.visorPartnerLabel(), number = core.visorPartnerNumber();
        return !label.isEmpty() ? label : !number.isEmpty() ? number : "---";
    }

    /** Dial tab: the numbers' dash and caption, the two keys and the phone's LCD. */
    private void drawDialTab(GuiGraphics g, @Nullable TelephoneCore core, @Nullable TelephoneCore.VisorStatus status, int l, int t,
                             int mx, int my) {
        CreateStyle.fitLeft(g, font, Lang.component("telephone.screen.number_to_call").getString(), l + COL_X0, t + CALLS_CAPTION_Y,
                COL_X1 - COL_X0, CreateStyle.TEXT_DARK, false);
        CreateStyle.fitCentered(g, font, "-", l + (AREA_X1 + NUMBER_X0) / 2.0, t + CALLS_Y + 3, 6, CreateStyle.TEXT_DARK, false);
        CreateStyle.key(g, font, l + COL_X0, t + KEYS_Y, BACK_W, KEY_H, "<", false, in(mx, my, COL_X0, KEYS_Y, BACK_W, KEY_H), 0);
        boolean inUse = TelephoneClient.lineInUse(pos);
        int keyW = COL_X1 - DIAL_KEY_X;
        CreateStyle.key(g, font, l + DIAL_KEY_X, t + KEYS_Y, keyW, KEY_H,
                Lang.component(inUse ? "telephone.screen.hang_up_key" : "telephone.screen.dial_key").getString(), inUse,
                in(mx, my, DIAL_KEY_X, KEYS_Y, keyW, KEY_H), 12);
        CreateStyle.lamp(g, l + DIAL_KEY_X + 5, t + KEYS_Y + 6 + (inUse ? 1 : 0), 5, CreateStyle.LAMP_GREEN, inUse);
        phoneLcd(g, font, node(), core, status, l + COL_X0, t + PHONE_LCD_Y0, l + COL_X1, t + PHONE_LCD_Y1);
    }

    /**
     * The phone's own lit LCD, five rows as its visors show them: network, own number, label, line
     * state, far end. Shared with the radio phone's screen.
     */
    static void phoneLcd(GuiGraphics g, net.minecraft.client.gui.Font font, @Nullable TelephoneNode node, @Nullable TelephoneCore core,
                         @Nullable TelephoneCore.VisorStatus status, int x0, int y0, int x1, int y1) {
        CreateStyle.lcd(g, x0, y0, x1, y1, node != null, status == TelephoneCore.VisorStatus.IN_CALL);
        if (node == null) {
            return;
        }
        double cx = (x0 + x1) / 2.0;
        int room = x1 - x0 - 14, y = y0 + 9;
        String network = core == null || core.networkName().isEmpty() ? Lang.component("telephone.visor.local").getString() : core.networkName();
        String number = node.ownNumber();
        CreateStyle.lcdText(g, font, network, cx, y, room, VisorText.LCD_INK_DIM, 1);
        CreateStyle.lcdText(g, font, number.isEmpty() ? "---" : number, cx, y + 10, room, VisorText.LCD_INK, 1);
        CreateStyle.lcdText(g, font, node.getLabel(), cx, y + 20, room, VisorText.LCD_INK, 1);
        if (status != null) {
            int ink = status == TelephoneCore.VisorStatus.FREE ? VisorText.LCD_INK
                    : status == TelephoneCore.VisorStatus.IN_CALL ? CreateStyle.LCD_INK_LIVE : CreateStyle.LCD_INK_WARN;
            CreateStyle.lcdText(g, font, Lang.component("telephone.visor." + status.key()).getString(), cx, y + 30, room, ink, 1);
            if (status != TelephoneCore.VisorStatus.FREE) {
                CreateStyle.lcdText(g, font, farEnd(core), cx, y + 40, room, VisorText.LCD_INK, 1);
            }
        }
    }

    /** This phone tab: the heading and dash on note A, its pencil lines; the ticks and words on B and C. */
    private void drawNotes(GuiGraphics g, int mx, int my) {
        Component heading = Lang.component("telephone.screen.this_phone").withStyle(ChatFormatting.ITALIC);
        // Written in italics: the font's own slant, so drawn as a Component, shrunk only if a translation runs long.
        float scale = Math.min(1f, (PAPER_W - 14) * S / (float) Math.max(1, font.width(heading)));
        g.pose().pushPose();
        g.pose().translate(nx(6), ny(NOTE_A_TOP, TAPE + 3) + (1 - scale) * 4, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, heading, 0, 0, INK, false);
        g.pose().popPose();
        g.drawString(font, Component.literal("-"), nx(27) - font.width("-") / 2, ny(NOTE_A_TOP, TAPE + 12) + 6, PENCIL, false);
        for (EditBox box : new EditBox[]{areaCodeBox, numberBox, labelBox}) {
            int y = box.getY() + 11;
            boolean focused = box.isFocused();
            g.fill(box.getX() - 1, y, box.getX() + box.getWidth() + 1, y + (focused ? 2 : 1), focused ? INK : PENCIL);
        }
        tickNote(g, NOTE_B_TOP, "telephone.auto_answer", autoAnswer, mx, my);
        if (pulseSupported) {
            tickNote(g, NOTE_C_TOP, "telephone.pulse_3s", pulse, mx, my);
        }
    }

    private void tickNote(GuiGraphics g, int noteTop, String key, boolean ticked, int mx, int my) {
        int paperTop = TAPE;
        if (ticked) {
            g.blit(TEXTURE, nx(4), ny(noteTop, paperTop + 2), CHECK_W * S, CHECK_H * S, CHECK_U, CHECK_V, CHECK_W, CHECK_H, SHEET, SHEET);
        }
        boolean hot = in(mx, my, NOTE_X, noteTop + TAPE * S, PAPER_W * S, NOTE_H * S);
        String text = Lang.component(key).getString();
        int y = ny(noteTop, paperTop) + (NOTE_H * S - 8) / 2 + 1;
        int room = (PAPER_W - 22) * S;
        CreateStyle.fitLeft(g, font, text, nx(18), y, room, hot ? INK_HOVER : INK, false);
        if (hot) {
            g.fill(nx(18), y + 10, nx(18) + Math.min(font.width(text), room), y + 11, PENCIL);
        }
    }

    @Nullable
    private Component tooltip(int mx, int my, Component footer, @Nullable TelephoneCore core) {
        int l = left(), t = top();
        if (CreateStyle.overSlot(mx, my, l, t, EXTRA)) {
            return footer;
        }
        int hovered = CreateStyle.tabAt(l + TAB_X, t + TAB_Y, TAB_W, TAB_H, tabNames().length, mx, my);
        if (hovered >= 0) {
            return Lang.component(hovered == TAB_DIAL ? "telephone.screen.tab.dial_tooltip" : "telephone.screen.tab.phone_tooltip");
        }
        if (tab == TAB_DIAL) {
            if (dial.isHovered()) {
                return Lang.component("telephone.screen.rotary_tooltip");
            }
            if (in(mx, my, COL_X0, KEYS_Y, BACK_W, KEY_H)) {
                return Lang.component("telephone.screen.backspace");
            }
            if (in(mx, my, DIAL_KEY_X, KEYS_Y, COL_X1 - DIAL_KEY_X, KEY_H)) {
                return Lang.component(TelephoneClient.lineInUse(pos) ? "telephone.screen.hang_up_tooltip" : "telephone.screen.dial_key_tooltip");
            }
            if (in(mx, my, COL_X0, CALLS_Y, AREA_X1 - COL_X0, WINDOW_H)) {
                return Lang.component("telephone.screen.call_area_code");
            }
            if (in(mx, my, NUMBER_X0, CALLS_Y, COL_X1 - NUMBER_X0, WINDOW_H)) {
                return Lang.component("telephone.screen.call_number");
            }
            if (in(mx, my, COL_X0, PHONE_LCD_Y0, COL_X1 - COL_X0, PHONE_LCD_Y1 - PHONE_LCD_Y0)) {
                return Lang.component("telephone.screen.lcd_tooltip");
            }
        } else {
            if (in(mx, my, NOTE_X, NOTE_B_TOP + TAPE * S, PAPER_W * S, NOTE_H * S)) {
                return Lang.component("telephone.screen.auto_answer_tooltip");
            }
            if (pulseSupported && in(mx, my, NOTE_X, NOTE_C_TOP + TAPE * S, PAPER_W * S, NOTE_H * S)) {
                return Lang.component("telephone.calls_placed_from_this_phone_make_th");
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
    }

    private static int parseArea(String value) {
        return value.isEmpty() ? 0 : Integer.parseInt(value);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
