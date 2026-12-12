package com.cio.createinteroperable.urbandecor.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.client.VisorText;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import com.cio.createinteroperable.urbandecor.UrbanCookerMenu;

/**
 * The screen of Urban Decor's oven, microwave and stove: a small enamel panel in the washer
 * screen's style ({@code textures/gui/urban_cooker.png}, art pixels 2x2, by a scratch PIL
 * script). An I / O power rocker with its lamp, the food going in, a progress arrow, the result
 * coming out, and a one-line status LCD (dark blue text over a light yellow shadow). No fuel slot:
 * a powered cooker needs none. Positions are GUI pixels, in step with {@link UrbanCookerMenu}.
 */
public class UrbanCookerScreen extends AbstractContainerScreen<UrbanCookerMenu> {
    private static final ResourceLocation TEXTURE = CreateInteroperable.rl("textures/gui/urban_cooker.png");
    private static final int TEX = 512;
    private static final int W = 200, H = 182;
    private static final int ROCKER_X = 12, ROCKER_Y = 28, ROCKER_W = 44, ROCKER_H = 22, ROCKER_U = 288;
    private static final int LAMP_X = 62, LAMP_Y = 32, LAMP = 6;
    private static final int ARROW_X0 = 104, ARROW_X1 = 140, ARROW_Y = 40;
    private static final int LCD_X0 = 82, LCD_Y0 = 58, LCD_X1 = 188, LCD_Y1 = 70;

    private static final int LCD_LIT = 0xFF8BA2B8, LCD_LIT_LOW = 0xFF7F97AE;
    private static final int TITLE = 0xFF2B3437, CAPTION = 0xFF4A4F52;
    private static final int ARROW_DARK = 0xFF8E8676, ARROW_HEAT = 0xFFE0782C, ARROW_WAVE = 0xFF6FB8E8;

    public UrbanCookerScreen(UrbanCookerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = W;
        imageHeight = H;
        titleLabelX = 8;
        titleLabelY = 6;
        inventoryLabelX = UrbanCookerMenu.INVENTORY_X;
        inventoryLabelY = UrbanCookerMenu.INVENTORY_Y - 11;
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
        // No world blur: the room stays in view (user rule for CIO screens).
    }

    private boolean on() {
        return menu.data(UrbanCookerMenu.DATA_SWITCH) != 0;
    }

    private boolean powered() {
        return menu.data(UrbanCookerMenu.DATA_POWERED) != 0;
    }

    private boolean cooking() {
        return on() && powered() && menu.data(UrbanCookerMenu.DATA_LIT) > 0;
    }

    private double progress() {
        int total = menu.data(UrbanCookerMenu.DATA_TOTAL);
        return total <= 0 ? 0.0 : Math.min(1.0, menu.data(UrbanCookerMenu.DATA_PROGRESS) / (double) total);
    }

    /** Everything under the slots ({@code renderBackground} already calls this; nothing is drawn after it). */
    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        graphics.blit(TEXTURE, x, y, 0, 0, W, H, TEX, TEX);
        graphics.blit(TEXTURE, x + ROCKER_X, y + ROCKER_Y, ROCKER_U, on() ? 0 : 24, ROCKER_W, ROCKER_H, TEX, TEX);
        if (on()) {
            graphics.fill(x + LAMP_X, y + LAMP_Y, x + LAMP_X + LAMP, y + LAMP_Y + LAMP, powered() ? 0xFFFF3B30 : 0xFF7A2420);
            graphics.fill(x + LAMP_X, y + LAMP_Y, x + LAMP_X + 2, y + LAMP_Y + 2, 0xFFFFFFFF);
            graphics.fillGradient(x + LCD_X0, y + LCD_Y0, x + LCD_X1, y + LCD_Y1, LCD_LIT, LCD_LIT_LOW);
        }
        drawArrow(graphics);
    }

    /** A chunky arrow, filling left to right with the cooking progress: orange heat, or blue for the microwave. */
    private void drawArrow(GuiGraphics graphics) {
        int x0 = leftPos + ARROW_X0, x1 = leftPos + ARROW_X1, cy = topPos + ARROW_Y;
        int filled = x0 + (int) Math.round((x1 - x0) * progress()) / 2 * 2;
        int heat = menu.data(UrbanCookerMenu.DATA_KIND) == UrbanCookerMenu.KIND_MICROWAVE ? ARROW_WAVE : ARROW_HEAT;
        for (int x = x0; x < x1; x += 2) {
            // Shaft for the first two thirds, then a head narrowing to a point.
            int head = x1 - x;
            int half = x < x1 - 12 ? 2 : Math.max(0, Math.min(6, head / 2));
            int colour = cooking() && x < filled ? heat : ARROW_DARK;
            graphics.fill(x, cy - half, x + 2, cy + half, colour);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, titleLabelX, titleLabelY, TITLE, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TITLE, false);
        Component power = Lang.component("urban_washer.power");
        graphics.drawString(font, power, ROCKER_X + (ROCKER_W - font.width(power)) / 2, ROCKER_Y + ROCKER_H + 4, CAPTION, false);
        if (on()) {
            String text = statusText();
            int width = LCD_X1 - LCD_X0 - 8;
            int w = font.width(text);
            float scale = w > width ? width / (float) w : 1f;
            graphics.pose().pushPose();
            graphics.pose().translate((LCD_X0 + LCD_X1) / 2.0 - w * scale / 2.0, LCD_Y0 + 2 + (1 - scale) * 4, 0);
            graphics.pose().scale(scale, scale, 1f);
            VisorText.drawGui(graphics, font, text, 0, 0, VisorText.LCD_INK, VisorText.LCD_SHADOW);
            graphics.pose().popPose();
        }
    }

    private String statusText() {
        if (!powered()) {
            return Lang.component("urban_cooker.status.no_power").getString();
        }
        if (!cooking()) {
            return Lang.component("urban_cooker.status.idle").getString();
        }
        String verb = switch (menu.data(UrbanCookerMenu.DATA_KIND)) {
            case UrbanCookerMenu.KIND_MICROWAVE -> "urban_cooker.status.heating";
            case UrbanCookerMenu.KIND_STOVE -> "urban_cooker.status.cooking";
            default -> "urban_cooker.status.baking";
        };
        return Lang.component(verb).getString() + " " + Math.round(progress() * 100) + "%";
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderTooltip(graphics, mouseX, mouseY);
        if (hoveredSlot == null && overRocker(mouseX, mouseY)) {
            graphics.renderTooltip(font, font.split(Lang.component("urban_cooker.tip_power"), 200), mouseX, mouseY);
        }
    }

    private boolean overRocker(double mouseX, double mouseY) {
        double x = mouseX - leftPos, y = mouseY - topPos;
        return x >= ROCKER_X && x < ROCKER_X + ROCKER_W && y >= ROCKER_Y && y < ROCKER_Y + ROCKER_H;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && overRocker(mouseX, mouseY) && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, UrbanCookerMenu.BUTTON_POWER);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
