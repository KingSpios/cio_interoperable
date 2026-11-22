package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.VisorText;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;
import java.util.Optional;

/**
 * The screen of the Urban Decor washing machine, dryer and dishwasher, in the chunky pixel-art
 * style of the Radio Telephone Interconnect and Beachparty radio screens: a generated panel
 * ({@code textures/gui/urban_washer.png}, art pixels 2x2, speckled enamel in Urban Decor's own
 * porcelain palette, by a scratch PIL script) with sprites for the controls; only what moves
 * is drawn in code.
 *
 * <ul>
 *   <li>POWER rocker (I / O) and START push button (green; latched down while a cycle runs,
 *   press again to cancel);</li>
 *   <li>the porthole: the drum's load tumbling while a cycle runs, water in the washer and
 *   dishwasher, a warm glow in the dryer;</li>
 *   <li>a lit status LCD and progress bar (dark blue text over a light yellow shadow, as every
 *   CIO LCD), and POWER (red) and RUN (green) lamps;</li>
 *   <li>the water gauge (washer and dishwasher; the dryer's is covered);</li>
 *   <li>the drum's 3 x 3 slots and the player's inventory in vanilla-sized wells.</li>
 * </ul>
 * Positions are art pixels unless named GUI; keep them in step with make_urban_washer_gui.py.
 */
public class UrbanWasherScreen extends AbstractContainerScreen<UrbanWasherMenu> {
    private static final ResourceLocation TEXTURE = CreateInteroperable.rl("textures/gui/urban_washer.png");
    private static final int TEX = 512;
    private static final int S = 2;
    private static final int W = 280, H = 228;

    /** The machine's 3 x 3 slots and the player's inventory, GUI px (the menu reads these). */
    public static final int SLOTS_X = 206, SLOTS_Y = 32;
    public static final int INVENTORY_X = 59, INVENTORY_Y = 140;

    private static final int ROCKER_X = 8, ROCKER_Y = 16, ROCKER_W = 22, ROCKER_H = 11, ROCKER_U = 288;
    private static final int BUTTON_X = 36, BUTTON_Y = 16, BUTTON_W = 16, BUTTON_H = 11, BUTTON_U = 336;
    private static final double PORT_X = 24.5, PORT_Y = 48.5, PORT_R = 11;
    private static final int LCD_X0 = 44, LCD_Y0 = 36, LCD_X1 = 84, LCD_Y1 = 46;
    private static final int BAR_X0 = 44, BAR_Y0 = 49, BAR_X1 = 84, BAR_Y1 = 54;
    private static final int POWER_LAMP_X = 46, RUN_LAMP_X = 54, LAMP_Y = 58, LAMP = 3;
    private static final int GAUGE_X0 = 87, GAUGE_Y0 = 14, GAUGE_X1 = 94, GAUGE_Y1 = 62;
    private static final int COVER_U = 376;

    private static final int LCD_LIT = 0xFF8BA2B8, LCD_LIT_LOW = 0xFF7F97AE;
    private static final int CAPTION = 0xFF4A4F52, TITLE = 0xFF2B3437;
    private static final int WATER = 0xFF3F76E4, WATER_TOP = 0xFFB5CEF8;
    /** Laundry, crockery or towels tumbling: a few colours from Urban Decor's wraps. */
    private static final int[] LOAD = {0xFFC8524A, 0xFF5A86C8, 0xFFE0C05A, 0xFF6FB36A};
    /** Degrees a second the drum turns while a cycle runs. */
    private static final double DRUM_SPEED = 160.0;

    private double drumDegrees;
    private long lastFrame;

    public UrbanWasherScreen(UrbanWasherMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = W;
        imageHeight = H;
        titleLabelX = 12;
        titleLabelY = 8;
        inventoryLabelX = INVENTORY_X;
        inventoryLabelY = INVENTORY_Y - 11;
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
        // No world blur: the room stays in view (user rule for CIO screens).
    }

    private boolean hasTank() {
        return menu.data(UrbanWasherMenu.DATA_CAPACITY) > 0;
    }

    private boolean powerOn() {
        return menu.data(UrbanWasherMenu.DATA_SWITCH) != 0;
    }

    private boolean started() {
        return menu.data(UrbanWasherMenu.DATA_RUNNING) != 0;
    }

    private int status() {
        return menu.data(UrbanWasherMenu.DATA_STATUS);
    }

    private boolean tools() {
        return menu.data(UrbanWasherMenu.DATA_MODE) == UrbanWashingMachineBlockEntity.MODE_TOOLS;
    }

    private int gx(double artX) {
        return leftPos + (int) Math.round(artX * S);
    }

    private int gy(double artY) {
        return topPos + (int) Math.round(artY * S);
    }

    // --- drawing -------------------------------------------------------------------

    /**
     * Everything under the slots and items. {@code AbstractContainerScreen.renderBackground}
     * already calls this, so nothing may be drawn after it there (0.1.227 painted the housing
     * after it, over every control).
     */
    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        advance();
        graphics.blit(TEXTURE, leftPos, topPos, 0, 0, W, H, TEX, TEX);
        if (!hasTank()) {
            graphics.blit(TEXTURE, gx(GAUGE_X0), gy(GAUGE_Y0), COVER_U, 0, 18, 100, TEX, TEX);
        } else {
            drawGauge(graphics);
        }
        graphics.blit(TEXTURE, gx(ROCKER_X), gy(ROCKER_Y), ROCKER_U, powerOn() ? 0 : 24, ROCKER_W * S, ROCKER_H * S, TEX, TEX);
        graphics.blit(TEXTURE, gx(BUTTON_X), gy(BUTTON_Y), BUTTON_U, started() ? 24 : 0, BUTTON_W * S, BUTTON_H * S, TEX, TEX);
        drawDrum(graphics);
        drawLcd(graphics);
        lamp(graphics, POWER_LAMP_X, powerOn() ? (status() == UrbanWashingMachineBlockEntity.STATUS_NO_POWER ? 0xFF7A2420 : 0xFFFF3B30) : 0);
        lamp(graphics, RUN_LAMP_X, status() == UrbanWashingMachineBlockEntity.STATUS_RUNNING ? 0xFF5CFF6A : 0);
    }

    private void advance() {
        long now = Util.getMillis();
        double dt = lastFrame == 0 ? 0.0 : Math.min(0.1, (now - lastFrame) / 1000.0);
        lastFrame = now;
        if (status() == UrbanWashingMachineBlockEntity.STATUS_RUNNING) {
            drumDegrees = (drumDegrees + DRUM_SPEED * dt) % 360.0;
        }
    }

    /** One art pixel inside the porthole glass (only if it is inside). */
    private void portPixel(GuiGraphics graphics, int ax, int ay, int colour) {
        double dx = ax + 0.5 - PORT_X, dy = ay + 0.5 - PORT_Y;
        if (dx * dx + dy * dy <= (PORT_R - 0.3) * (PORT_R - 0.3)) {
            graphics.fill(gx(ax), gy(ay), gx(ax) + S, gy(ay) + S, colour);
        }
    }

    /** The drum through the porthole: water (washer, dishwasher) or a warm glow (dryer), and the load tumbling. */
    private void drawDrum(GuiGraphics graphics) {
        boolean running = status() == UrbanWashingMachineBlockEntity.STATUS_RUNNING;
        boolean paused = started() && !running;
        if (!running && !paused) {
            return;
        }
        int x0 = (int) Math.floor(PORT_X - PORT_R), x1 = (int) Math.ceil(PORT_X + PORT_R);
        int y0 = (int) Math.floor(PORT_Y - PORT_R), y1 = (int) Math.ceil(PORT_Y + PORT_R);
        if (hasTank()) {
            // Water sloshing in the lower half.
            double t = Util.getMillis() / 1000.0;
            for (int ax = x0; ax <= x1; ax++) {
                int surface = (int) Math.round(PORT_Y + 1.5 + Math.sin(ax * 0.7 + t * (running ? 4.0 : 0.0)) * 1.2);
                for (int ay = surface; ay <= y1; ay++) {
                    portPixel(graphics, ax, ay, ay == surface ? 0xC0B5CEF8 : 0xA03F76E4);
                }
            }
        } else {
            for (int ax = x0; ax <= x1; ax++) {
                for (int ay = y0; ay <= y1; ay++) {
                    portPixel(graphics, ax, ay, running ? 0x40FF9A3A : 0x20FF9A3A);
                }
            }
        }
        // The load: four lumps round the drum, falling back as it turns.
        for (int i = 0; i < LOAD.length; i++) {
            double angle = Math.toRadians(drumDegrees + i * 90 + (i % 2) * 25);
            double r = 5.5 + (i % 2) * 2;
            int ax = (int) Math.floor(PORT_X + Math.sin(angle) * r - 1), ay = (int) Math.floor(PORT_Y - Math.cos(angle) * r - 1);
            for (int dx = 0; dx < 2; dx++) {
                for (int dy = 0; dy < 2; dy++) {
                    portPixel(graphics, ax + dx, ay + dy, dx == 0 && dy == 0 ? lighten(LOAD[i]) : LOAD[i]);
                }
            }
        }
    }

    private static int lighten(int argb) {
        int r = Math.min(255, (argb >> 16 & 0xFF) + 40), g = Math.min(255, (argb >> 8 & 0xFF) + 40), b = Math.min(255, (argb & 0xFF) + 40);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** The status LCD and progress bar: lit while switched on, dark (the panel's own well) when off. */
    private void drawLcd(GuiGraphics graphics) {
        if (!powerOn()) {
            return;
        }
        graphics.fillGradient(gx(LCD_X0 + 1), gy(LCD_Y0 + 1), gx(LCD_X1), gy(LCD_Y1), LCD_LIT, LCD_LIT_LOW);
        graphics.fillGradient(gx(BAR_X0 + 1), gy(BAR_Y0 + 1), gx(BAR_X1), gy(BAR_Y1), LCD_LIT, LCD_LIT_LOW);
        int total = Math.max(1, menu.data(UrbanWasherMenu.DATA_TOTAL));
        double progress = started() ? Math.min(1.0, menu.data(UrbanWasherMenu.DATA_PROGRESS) / (double) total) : 0.0;
        int segments = (BAR_X1 - BAR_X0 - 2);
        int lit = (int) Math.round(progress * segments);
        for (int i = 0; i < lit; i++) {
            int x = gx(BAR_X0 + 1 + i);
            graphics.fill(x + 1, gy(BAR_Y0 + 1) + 1, x + S, gy(BAR_Y1) - 1, VisorText.LCD_INK);
        }
    }

    private void lamp(GuiGraphics graphics, int ax, int colour) {
        if (colour == 0) {
            return;
        }
        graphics.fill(gx(ax), gy(LAMP_Y), gx(ax + LAMP), gy(LAMP_Y + LAMP), colour);
        graphics.fill(gx(ax), gy(LAMP_Y), gx(ax) + S, gy(LAMP_Y) + S, 0xFFFFFFFF);
    }

    /** The water gauge: empty glass without water, blue and rising with it. */
    private void drawGauge(GuiGraphics graphics) {
        int water = menu.data(UrbanWasherMenu.DATA_WATER);
        int capacity = Math.max(1, menu.data(UrbanWasherMenu.DATA_CAPACITY));
        if (water <= 0) {
            return;
        }
        int x0 = gx(GAUGE_X0 + 1), x1 = gx(GAUGE_X1), bottom = gy(GAUGE_Y1), top = gy(GAUGE_Y0 + 1);
        int rows = Math.max(S, (int) Math.round((bottom - top) * Math.min(1.0, water / (double) capacity)) / S * S);
        graphics.fill(x0, bottom - rows, x1, bottom, WATER);
        graphics.fill(x0, bottom - rows, x1, bottom - rows + S, WATER_TOP);
        graphics.fill(x0 + S, bottom - rows + S, x0 + 2 * S, bottom, 0xFF7FA8F2);
    }

    // --- text and tooltips -----------------------------------------------------------

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, titleLabelX, titleLabelY, TITLE, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TITLE, false);
        caption(graphics, Lang.component("urban_washer.power"), ROCKER_X + ROCKER_W / 2.0, 29.5);
        caption(graphics, Lang.component("urban_washer.start"), BUTTON_X + BUTTON_W / 2.0, 29.5);
        if (powerOn()) {
            String text = statusText();
            int x0 = (LCD_X0 + 1) * S + 3, width = (LCD_X1 - LCD_X0 - 1) * S - 6;
            fitLcd(graphics, text, x0 + width / 2.0, LCD_Y0 * S + 7, width);
        }
    }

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
            int total = Math.max(1, menu.data(UrbanWasherMenu.DATA_TOTAL));
            text += " " + Math.min(100, menu.data(UrbanWasherMenu.DATA_PROGRESS) * 100 / total) + "%";
        }
        return text;
    }

    private void caption(GuiGraphics graphics, Component text, double artCentreX, double artY) {
        graphics.drawString(font, text, (int) Math.round(artCentreX * S - font.width(text) / 2.0), (int) Math.round(artY * S), CAPTION, false);
    }

    /** LCD text centred on {@code centreX} (relative GUI px), shrunk to fit {@code width} when wider. */
    private void fitLcd(GuiGraphics graphics, String text, double centreX, int y, int width) {
        int w = font.width(text);
        float scale = w > width ? width / (float) w : 1f;
        graphics.pose().pushPose();
        graphics.pose().translate(centreX - w * scale / 2.0, y + (1 - scale) * 4, 0);
        graphics.pose().scale(scale, scale, 1f);
        VisorText.drawGui(graphics, font, text, 0, 0, VisorText.LCD_INK, VisorText.LCD_SHADOW);
        graphics.pose().popPose();
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderTooltip(graphics, mouseX, mouseY);
        if (hoveredSlot != null) {
            if (!hoveredSlot.hasItem() && !(hoveredSlot.container instanceof Inventory)) {
                Component tip = Lang.component(tools() ? "urban_washer.accepts_tools"
                        : hasTank() ? "urban_washer.accepts_wearables" : "urban_washer.accepts_dryer");
                graphics.renderTooltip(font, font.split(tip, 200), mouseX, mouseY);
            }
            return;
        }
        Component tip = null;
        if (over(ROCKER_X, ROCKER_Y, ROCKER_W, ROCKER_H, mouseX, mouseY)) {
            tip = Lang.component("urban_washer.tip_power");
        } else if (over(BUTTON_X, BUTTON_Y, BUTTON_W, BUTTON_H, mouseX, mouseY)) {
            tip = Lang.component("urban_washer.tip_start");
        } else if (hasTank() && over(GAUGE_X0, GAUGE_Y0, GAUGE_X1 - GAUGE_X0 + 1, GAUGE_Y1 - GAUGE_Y0 + 1, mouseX, mouseY)) {
            tip = Lang.component("urban_washer.water", menu.data(UrbanWasherMenu.DATA_WATER));
        } else if (over(POWER_LAMP_X - 1, LAMP_Y - 1, LAMP + 2, LAMP + 2, mouseX, mouseY)) {
            tip = Lang.component("urban_washer.tip_power_lamp");
        } else if (over(RUN_LAMP_X - 1, LAMP_Y - 1, LAMP + 2, LAMP + 2, mouseX, mouseY)) {
            tip = Lang.component("urban_washer.tip_run_lamp");
        }
        if (tip != null) {
            graphics.renderTooltip(font, font.split(tip, 200), mouseX, mouseY);
        }
    }

    private boolean over(int ax, int ay, int aw, int ah, double mouseX, double mouseY) {
        return mouseX >= gx(ax) && mouseX < gx(ax + aw) && mouseY >= gy(ay) && mouseY < gy(ay + ah);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && minecraft != null && minecraft.gameMode != null) {
            if (over(ROCKER_X, ROCKER_Y, ROCKER_W, ROCKER_H, mouseX, mouseY)) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, UrbanWasherMenu.BUTTON_POWER);
                return true;
            }
            if (over(BUTTON_X, BUTTON_Y, BUTTON_W, BUTTON_H, mouseX, mouseY)) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, UrbanWasherMenu.BUTTON_START);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
