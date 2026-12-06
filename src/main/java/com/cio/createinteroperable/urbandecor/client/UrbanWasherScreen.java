package com.cio.createinteroperable.urbandecor.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.client.VisorText;
import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import com.cio.createinteroperable.urbandecor.UrbanWasherMenu;
import com.cio.createinteroperable.urbandecor.UrbanWashingMachineBlockEntity;

/**
 * The screen of the Urban Decor washing machine, dryer and dishwasher, in CIO's Create style
 * (skill {@code cio-create-style-ui}): Create's schedule frame, 4 px taller, everything drawn in
 * code through {@link CreateStyle}. The machine's controls are kept as dials and buttons:
 *
 * <ul>
 *   <li><b>Control card</b> x 18-96, y 18-90: the POWER I / O {@link CreateStyle#rocker rocker}
 *   and the START push key (latched in while a cycle runs, press again to cancel, its lamp green
 *   while running), the POWER (red) and RUN (green) lamps under them, and an LCD with the
 *   program word and the cycle time (time left while running);</li>
 *   <li><b>Porthole</b> sunken x 99-157: the drum behind round glass, the load tumbling while a
 *   cycle runs, water sloshing in the washer and dishwasher, a warm glow in the dryer; a ring of
 *   24 progress ticks round it is the cycle dial;</li>
 *   <li><b>Water gauge</b> sunken x 160-172 (washer, dishwasher; the dryer's slot is a blank
 *   card);</li>
 *   <li><b>Drum slots</b> sunken x 175-233, 3 x 3; the player's inventory below in a sunken panel
 *   y 94-190;</li>
 *   <li>header SLATE (ready / running), AMBER (no power, no water, paused), GRAY (switched off),
 *   tag = status; footer lamp + a sentence saying what it is doing or what to fix; the Done tick
 *   closes the screen.</li>
 * </ul>
 * Coordinates are GUI px from the frame's top left. The menu reads {@link #SLOTS_X} etc.
 */
public class UrbanWasherScreen extends AbstractContainerScreen<UrbanWasherMenu> {
    private static final int EXTRA = 4;
    private static final int W = CreateStyle.BG_W, H = CreateStyle.frameHeight(EXTRA);

    /** The machine's 3 x 3 slots and the player's inventory (item positions, GUI px; the menu reads these). */
    public static final int SLOTS_X = 178, SLOTS_Y = 28;
    public static final int INVENTORY_X = 48, INVENTORY_Y = 109;

    private static final int CARD_X0 = 18, CARD_X1 = 96, ROW_Y0 = 18, ROW_Y1 = 90;
    private static final int ROCKER_X = 23, BUTTON_X = 60, CONTROL_Y = 31, CONTROL_W = 30, CONTROL_H = 16;
    private static final int LAMP_Y = 52, LAMP = 5;
    private static final int LCD_Y0 = 62, LCD_Y1 = 86;
    private static final int PORT_X0 = 99, PORT_X1 = 157;
    private static final double PORT_CX = 128, PORT_CY = 50, PORT_R = 19, RING_R = 24.5;
    private static final int TICKS = 24;
    private static final int GAUGE_X0 = 160, GAUGE_X1 = 172;
    private static final int DRUM_X0 = 175, DRUM_X1 = 233;
    private static final int INV_Y0 = 94, INV_Y1 = 190;

    private static final int WATER = 0xFF3F76E4, WATER_TOP = 0xFFB5CEF8;
    /** Laundry, crockery or towels tumbling: a few colours from Urban Decor's wraps. */
    private static final int[] LOAD = {0xFFC8524A, 0xFF5A86C8, 0xFFE0C05A, 0xFF6FB36A};
    /** Degrees a second the drum turns while a cycle runs. */
    private static final double DRUM_SPEED = 160.0;
    /** A just-flipped control shows its new position this long before the synced value takes over. */
    private static final long HOLD_MS = 500;

    private double drumDegrees;
    private long lastFrame;
    private long powerFlippedAt, startFlippedAt;
    private boolean powerShown, startShown;

    public UrbanWasherScreen(UrbanWasherMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = W;
        imageHeight = H;
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
        // No world blur: the room stays in view (user rule for CIO screens).
    }

    // --- state -----------------------------------------------------------------------

    private boolean hasTank() {
        return menu.data(UrbanWasherMenu.DATA_CAPACITY) > 0;
    }

    private boolean powerOn() {
        return Util.getMillis() - powerFlippedAt < HOLD_MS ? powerShown : menu.data(UrbanWasherMenu.DATA_SWITCH) != 0;
    }

    private boolean started() {
        return Util.getMillis() - startFlippedAt < HOLD_MS ? startShown : menu.data(UrbanWasherMenu.DATA_RUNNING) != 0;
    }

    private int status() {
        return menu.data(UrbanWasherMenu.DATA_STATUS);
    }

    private boolean running() {
        return status() == UrbanWashingMachineBlockEntity.STATUS_RUNNING;
    }

    private boolean paused() {
        return started() && status() == UrbanWashingMachineBlockEntity.STATUS_NO_POWER;
    }

    private boolean tools() {
        return menu.data(UrbanWasherMenu.DATA_MODE) == UrbanWashingMachineBlockEntity.MODE_TOOLS;
    }

    private double progress() {
        if (!started()) {
            return 0.0;
        }
        int total = Math.max(1, menu.data(UrbanWasherMenu.DATA_TOTAL));
        return Math.min(1.0, menu.data(UrbanWasherMenu.DATA_PROGRESS) / (double) total);
    }

    private CreateStyle.Header headerColour() {
        return switch (status()) {
            case UrbanWashingMachineBlockEntity.STATUS_OFF -> CreateStyle.Header.GRAY;
            case UrbanWashingMachineBlockEntity.STATUS_NO_POWER, UrbanWashingMachineBlockEntity.STATUS_NO_WATER -> CreateStyle.Header.AMBER;
            default -> CreateStyle.Header.SLATE;
        };
    }

    private int footerLamp() {
        return switch (status()) {
            case UrbanWashingMachineBlockEntity.STATUS_OFF -> CreateStyle.LAMP_OFF;
            case UrbanWashingMachineBlockEntity.STATUS_NO_POWER, UrbanWashingMachineBlockEntity.STATUS_NO_WATER,
                 UrbanWashingMachineBlockEntity.STATUS_EMPTY -> CreateStyle.LAMP_AMBER;
            default -> CreateStyle.LAMP_GREEN;
        };
    }

    /** The header tag: the short status, with the percentage while a cycle runs. */
    private String statusText() {
        int status = status();
        String key = switch (status) {
            case UrbanWashingMachineBlockEntity.STATUS_RUNNING ->
                    !hasTank() ? "urban_washer.status.running_dry" : tools() ? "urban_washer.status.running_dish" : "urban_washer.status.running";
            case UrbanWashingMachineBlockEntity.STATUS_NO_POWER -> started() ? "urban_washer.status.paused" : "urban_washer.status.no_power";
            case UrbanWashingMachineBlockEntity.STATUS_NO_WATER -> "urban_washer.status.no_water";
            case UrbanWashingMachineBlockEntity.STATUS_EMPTY -> tools() ? "urban_washer.status.empty_tools" : "urban_washer.status.empty";
            case UrbanWashingMachineBlockEntity.STATUS_OFF -> "urban_washer.status.off";
            default -> "urban_washer.status.ready";
        };
        String text = Lang.component(key).getString();
        if (status == UrbanWashingMachineBlockEntity.STATUS_RUNNING) {
            text += " " + Math.round(progress() * 100) + "%";
        }
        return text;
    }

    /** The footer's sentence: what the machine is doing, or what to fix. */
    private Component footerLine() {
        String key = switch (status()) {
            case UrbanWashingMachineBlockEntity.STATUS_RUNNING -> "urban_washer.line.running";
            case UrbanWashingMachineBlockEntity.STATUS_NO_POWER -> started() ? "urban_washer.line.paused" : "urban_washer.line.no_power";
            case UrbanWashingMachineBlockEntity.STATUS_NO_WATER -> "urban_washer.line.no_water";
            case UrbanWashingMachineBlockEntity.STATUS_EMPTY ->
                    tools() ? "urban_washer.line.empty_tools" : hasTank() ? "urban_washer.line.empty" : "urban_washer.line.empty_dry";
            case UrbanWashingMachineBlockEntity.STATUS_OFF -> "urban_washer.line.off";
            default -> "urban_washer.line.ready";
        };
        return Lang.component(key);
    }

    // --- drawing -------------------------------------------------------------------

    /**
     * Everything under the slots and items, text included. {@code AbstractContainerScreen.renderBackground}
     * already calls this, so nothing may be drawn after it there.
     */
    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        advance();
        int l = leftPos, t = topPos;
        CreateStyle.frame(g, l, t, EXTRA);
        CreateStyle.header(g, font, l, t, headerColour(), title, statusText());

        drawControls(g, l, t, mouseX, mouseY);
        drawPorthole(g, l, t);
        drawGauge(g, l, t);
        CreateStyle.sunken(g, l + DRUM_X0, t + ROW_Y0, l + DRUM_X1, t + ROW_Y1);
        wells(g, l + SLOTS_X - 1, t + SLOTS_Y - 1, 3, 3);

        CreateStyle.sunken(g, l + CARD_X0, t + INV_Y0, l + DRUM_X1, t + INV_Y1);
        CreateStyle.fitLeft(g, font, playerInventoryTitle.getString(), l + INVENTORY_X, t + INV_Y0 + 4, 162, CreateStyle.CAPTION, false);
        wells(g, l + INVENTORY_X - 1, t + INVENTORY_Y - 1, 9, 3);
        wells(g, l + INVENTORY_X - 1, t + INVENTORY_Y + 57, 9, 1);

        CreateStyle.footer(g, font, l, t, EXTRA, footerLamp(), footerLine(), mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // All text is drawn with the panels in renderBg.
    }

    private void advance() {
        long now = Util.getMillis();
        double dt = lastFrame == 0 ? 0.0 : Math.min(0.1, (now - lastFrame) / 1000.0);
        lastFrame = now;
        if (running()) {
            drumDegrees = (drumDegrees + DRUM_SPEED * dt) % 360.0;
        }
    }

    /** The control card: POWER rocker, START key, their lamps, and the program LCD. */
    private void drawControls(GuiGraphics g, int l, int t, int mx, int my) {
        CreateStyle.card(g, l + CARD_X0, t + ROW_Y0, CARD_X1 - CARD_X0, ROW_Y1 - ROW_Y0);
        int captionY = t + ROW_Y0 + 4;
        CreateStyle.fitCentered(g, font, Lang.component("urban_washer.power").getString(), l + ROCKER_X + CONTROL_W / 2.0, captionY,
                CONTROL_W + 6, CreateStyle.TEXT_DARK, false);
        CreateStyle.fitCentered(g, font, Lang.component("urban_washer.start").getString(), l + BUTTON_X + CONTROL_W / 2.0, captionY,
                CONTROL_W + 6, CreateStyle.TEXT_DARK, false);

        CreateStyle.rocker(g, font, l + ROCKER_X, t + CONTROL_Y, CONTROL_W, CONTROL_H, powerOn(), overRocker(mx, my));
        boolean pressed = started();
        CreateStyle.key(g, font, l + BUTTON_X, t + CONTROL_Y, CONTROL_W, CONTROL_H, "", pressed, overButton(mx, my), 0);
        int keyLampX = l + BUTTON_X + CONTROL_W / 2 - 3, keyLampY = t + CONTROL_Y + (pressed ? 6 : 5);
        CreateStyle.lamp(g, keyLampX, keyLampY, 6, CreateStyle.LAMP_GREEN, running());

        boolean noPower = status() == UrbanWashingMachineBlockEntity.STATUS_NO_POWER;
        CreateStyle.lamp(g, l + ROCKER_X + CONTROL_W / 2 - LAMP / 2, t + LAMP_Y, LAMP, CreateStyle.LAMP_RED, powerOn() && !noPower);
        CreateStyle.lamp(g, l + BUTTON_X + CONTROL_W / 2 - LAMP / 2, t + LAMP_Y, LAMP, CreateStyle.LAMP_GREEN, running());

        int x0 = l + CARD_X0 + 3, x1 = l + CARD_X1 - 3;
        boolean lit = powerOn();
        CreateStyle.lcd(g, x0, t + LCD_Y0, x1, t + LCD_Y1, lit, false);
        if (lit) {
            String program = Lang.component(hasTank() ? "urban_washer.wash" : "urban_washer.dry").getString();
            int total = menu.data(UrbanWasherMenu.DATA_TOTAL);
            int ticks = started() ? Math.max(0, total - menu.data(UrbanWasherMenu.DATA_PROGRESS)) : total;
            int ink = running() ? CreateStyle.LCD_INK_LIVE
                    : status() == UrbanWashingMachineBlockEntity.STATUS_IDLE ? VisorText.LCD_INK : CreateStyle.LCD_INK_WARN;
            CreateStyle.lcdRow(g, font, program, clock(ticks), x0 + 7, x1 - 7, t + LCD_Y0 + 8, ink);
        }
    }

    /** Ticks as m:ss, rounded up so a cycle never shows 0:00 while it still runs. */
    private static String clock(int ticks) {
        int seconds = (ticks + 19) / 20;
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    /** The porthole: chrome ring, the drum behind the glass, and the 24-tick progress dial round it. */
    private void drawPorthole(GuiGraphics g, int l, int t) {
        CreateStyle.sunken(g, l + PORT_X0, t + ROW_Y0, l + PORT_X1, t + ROW_Y1);
        double cx = l + PORT_CX, cy = t + PORT_CY;
        int lit = (int) Math.floor(progress() * TICKS + 1e-6);
        int on = paused() ? CreateStyle.LAMP_AMBER : CreateStyle.LAMP_GREEN;
        for (int i = 0; i < TICKS; i++) {
            double rad = Math.toRadians(i * 360.0 / TICKS);
            int x = (int) Math.round(cx + Math.sin(rad) * RING_R) - 1, y = (int) Math.round(cy - Math.cos(rad) * RING_R) - 1;
            g.fill(x, y, x + 2, y + 2, i < lit ? on : 0xFF46454C);
        }
        CreateStyle.disc(g, cx, cy, PORT_R + 1, CreateStyle.METER_DARK);
        CreateStyle.disc(g, cx, cy, PORT_R, CreateStyle.KNOB_MID);
        CreateStyle.disc(g, cx - 0.5, cy - 0.5, PORT_R - 1, CreateStyle.KNOB_LIGHT);
        CreateStyle.disc(g, cx, cy, PORT_R - 3, CreateStyle.KNOB_DARK);
        CreateStyle.disc(g, cx, cy, PORT_R - 4, 0xFF1C2228);
        drawDrum(g, cx, cy, PORT_R - 4);
        // Glass glint, top left.
        g.fill((int) (cx - 9), (int) (cy - 10), (int) (cx - 5), (int) (cy - 9), 0x60FFFFFF);
        g.fill((int) (cx - 11), (int) (cy - 8), (int) (cx - 9), (int) (cy - 4), 0x60FFFFFF);

        String percent = Math.round(progress() * 100) + "%";
        CreateStyle.fitCentered(g, font, percent, cx, t + ROW_Y1 - 12, PORT_X1 - PORT_X0 - 6,
                started() ? CreateStyle.BRIGHT : CreateStyle.DIM, false);
    }

    /** One 2 x 2 px cell inside the glass (only if it is inside). */
    private static void glassCell(GuiGraphics g, double cx, double cy, double r, int x, int y, int colour) {
        double dx = x + 1 - cx, dy = y + 1 - cy;
        if (dx * dx + dy * dy <= (r - 1) * (r - 1)) {
            g.fill(x, y, x + 2, y + 2, colour);
        }
    }

    /** Water (washer, dishwasher) or a warm glow (dryer) and the load tumbling, while a cycle is started. */
    private void drawDrum(GuiGraphics g, double cx, double cy, double r) {
        boolean running = running();
        if (!started()) {
            return;
        }
        int x0 = (int) Math.floor(cx - r), x1 = (int) Math.ceil(cx + r);
        int y0 = (int) Math.floor(cy - r), y1 = (int) Math.ceil(cy + r);
        if (hasTank()) {
            double time = Util.getMillis() / 1000.0;
            for (int x = x0; x <= x1; x += 2) {
                int surface = (int) Math.round(cy + 3 + Math.sin(x * 0.35 + time * (running ? 4.0 : 0.0)) * 2.0);
                surface -= Math.floorMod(surface - y0, 2);
                for (int y = surface; y <= y1; y += 2) {
                    glassCell(g, cx, cy, r, x, y, y == surface ? 0xC0B5CEF8 : 0xA03F76E4);
                }
            }
        } else {
            for (int x = x0; x <= x1; x += 2) {
                for (int y = y0; y <= y1; y += 2) {
                    glassCell(g, cx, cy, r, x, y, running ? 0x40FF9A3A : 0x20FF9A3A);
                }
            }
        }
        for (int i = 0; i < LOAD.length; i++) {
            double angle = Math.toRadians(drumDegrees + i * 90 + (i % 2) * 25);
            double rr = r * 0.5 + (i % 2) * 4;
            int x = (int) Math.floor(cx + Math.sin(angle) * rr - 2), y = (int) Math.floor(cy - Math.cos(angle) * rr - 2);
            glassCell(g, cx, cy, r, x, y, lighten(LOAD[i]));
            glassCell(g, cx, cy, r, x + 2, y, LOAD[i]);
            glassCell(g, cx, cy, r, x, y + 2, LOAD[i]);
            glassCell(g, cx, cy, r, x + 2, y + 2, LOAD[i]);
        }
    }

    private static int lighten(int argb) {
        int r = Math.min(255, (argb >> 16 & 0xFF) + 40), gr = Math.min(255, (argb >> 8 & 0xFF) + 40), b = Math.min(255, (argb & 0xFF) + 40);
        return 0xFF000000 | r << 16 | gr << 8 | b;
    }

    /** The water gauge: an empty tube without water, blue and rising with it; the dryer has a blank card instead. */
    private void drawGauge(GuiGraphics g, int l, int t) {
        if (!hasTank()) {
            CreateStyle.card(g, l + GAUGE_X0, t + ROW_Y0, GAUGE_X1 - GAUGE_X0, ROW_Y1 - ROW_Y0);
            return;
        }
        CreateStyle.sunken(g, l + GAUGE_X0, t + ROW_Y0, l + GAUGE_X1, t + ROW_Y1);
        int x0 = l + GAUGE_X0 + 3, x1 = l + GAUGE_X1 - 3, top = t + ROW_Y0 + 4, bottom = t + ROW_Y1 - 4;
        g.fill(x0 - 1, top - 1, x1 + 1, bottom + 1, CreateStyle.METER_DARK);
        g.fill(x0, top, x1, bottom, 0xFF1C2228);
        int water = menu.data(UrbanWasherMenu.DATA_WATER);
        int capacity = Math.max(1, menu.data(UrbanWasherMenu.DATA_CAPACITY));
        if (water > 0) {
            int rows = Math.max(2, (int) Math.round((bottom - top) * Math.min(1.0, water / (double) capacity)));
            g.fill(x0, bottom - rows, x1, bottom, WATER);
            g.fill(x0, bottom - rows, x1, bottom - rows + 1, WATER_TOP);
            g.fill(x0 + 1, bottom - rows + 1, x0 + 2, bottom, 0xFF7FA8F2);
        }
        for (int i = 1; i < 4; i++) {
            int y = bottom - (bottom - top) * i / 4;
            g.fill(x1 - 2, y, x1, y + 1, 0x80FFFFFF);
        }
    }

    /** Slot wells, 18 px apart, on a dark panel: {@code x, y} is the first well's top left. */
    private static void wells(GuiGraphics g, int x, int y, int cols, int rows) {
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                int wx = x + col * 18, wy = y + row * 18;
                g.fill(wx, wy, wx + 18, wy + 18, CreateStyle.METER_DARK);
                g.fill(wx + 1, wy + 1, wx + 17, wy + 17, 0xFF46454C);
                g.fill(wx + 1, wy + 17, wx + 18, wy + 18, 0xFF5A5960);
            }
        }
    }

    // --- tooltips ----------------------------------------------------------------------

    @Override
    protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        super.renderTooltip(g, mouseX, mouseY);
        if (hoveredSlot != null) {
            if (!hoveredSlot.hasItem() && !(hoveredSlot.container instanceof Inventory)) {
                tip(g, Lang.component(tools() ? "urban_washer.accepts_tools"
                        : hasTank() ? "urban_washer.accepts_wearables" : "urban_washer.accepts_dryer"), mouseX, mouseY);
            }
            return;
        }
        int l = leftPos, t = topPos;
        Component tip = null;
        if (overRocker(mouseX, mouseY)) {
            tip = Lang.component("urban_washer.tip_power");
        } else if (overButton(mouseX, mouseY)) {
            tip = Lang.component("urban_washer.tip_start");
        } else if (CreateStyle.in(mouseX, mouseY, l + ROCKER_X, t + LAMP_Y - 2, CONTROL_W, LAMP + 4)) {
            tip = Lang.component("urban_washer.tip_power_lamp");
        } else if (CreateStyle.in(mouseX, mouseY, l + BUTTON_X, t + LAMP_Y - 2, CONTROL_W, LAMP + 4)) {
            tip = Lang.component("urban_washer.tip_run_lamp");
        } else if (CreateStyle.in(mouseX, mouseY, l + PORT_X0, t + ROW_Y0, PORT_X1 - PORT_X0, ROW_Y1 - ROW_Y0)) {
            tip = Lang.component("urban_washer.tip_porthole", Math.round(progress() * 100));
        } else if (hasTank() && CreateStyle.in(mouseX, mouseY, l + GAUGE_X0, t + ROW_Y0, GAUGE_X1 - GAUGE_X0, ROW_Y1 - ROW_Y0)) {
            tip = Lang.component("urban_washer.water", menu.data(UrbanWasherMenu.DATA_WATER));
        } else if (CreateStyle.overSlot(mouseX, mouseY, l, t, EXTRA)) {
            tip = footerLine();
        }
        if (tip != null) {
            tip(g, tip, mouseX, mouseY);
        }
    }

    private void tip(GuiGraphics g, Component text, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 100);
        g.renderTooltip(font, font.split(text, 200), mouseX, mouseY);
        g.pose().popPose();
    }

    // --- input -----------------------------------------------------------------------

    private boolean overRocker(double mx, double my) {
        return CreateStyle.in(mx, my, leftPos + ROCKER_X, topPos + CONTROL_Y, CONTROL_W, CONTROL_H);
    }

    private boolean overButton(double mx, double my) {
        return CreateStyle.in(mx, my, leftPos + BUTTON_X, topPos + CONTROL_Y, CONTROL_W, CONTROL_H);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && minecraft != null && minecraft.gameMode != null) {
            if (overRocker(mouseX, mouseY)) {
                powerShown = !powerOn();
                powerFlippedAt = Util.getMillis();
                if (!powerShown) {
                    startShown = false;
                    startFlippedAt = powerFlippedAt;
                }
                press(UrbanWasherMenu.BUTTON_POWER);
                return true;
            }
            if (overButton(mouseX, mouseY)) {
                // Only a machine that is ready (or already started) moves the key at once; otherwise the server refuses.
                if (started() || status() == UrbanWashingMachineBlockEntity.STATUS_IDLE) {
                    startShown = !started();
                    startFlippedAt = Util.getMillis();
                }
                press(UrbanWasherMenu.BUTTON_START);
                return true;
            }
            if (CreateStyle.overDone(mouseX, mouseY, leftPos, topPos, EXTRA)) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
                onClose();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void press(int id) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }
}
