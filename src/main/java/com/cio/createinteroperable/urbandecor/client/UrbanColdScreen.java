package com.cio.createinteroperable.urbandecor.client;

import com.cio.createinteroperable.Lang;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import com.cio.createinteroperable.urbandecor.UrbanColdMenu;

/**
 * The screen of Urban Decor's fridge and freezer: a plain enamel panel, drawn in code, with
 * the 27 slots, an I / O power rocker, a lamp and a one-word status. Simple on purpose: the
 * rocker is the only control; the appliance cools and works on its contents only while it is
 * ON and powered.
 */
public class UrbanColdScreen extends AbstractContainerScreen<UrbanColdMenu> {
    private static final int W = 192, H = 196;
    public static final int SLOTS_X = 15, SLOTS_Y = 52, INVENTORY_Y = 122;
    private static final int ROCKER_X = 14, ROCKER_Y = 20, ROCKER_W = 44, ROCKER_H = 22;
    private static final int INK = 0xFF2B3039;

    public UrbanColdScreen(UrbanColdMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = W;
        imageHeight = H;
        titleLabelX = 14;
        titleLabelY = 7;
        inventoryLabelX = SLOTS_X;
        inventoryLabelY = INVENTORY_Y - 11;
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
        // No world blur: the room stays in view (user rule for CIO screens).
    }

    private boolean on() {
        return menu.data(UrbanColdMenu.DATA_SWITCH) != 0;
    }

    private boolean powered() {
        return menu.data(UrbanColdMenu.DATA_POWERED) != 0;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        graphics.fill(x, y, x + W, y + H, 0xFF1E2126);
        graphics.fill(x + 2, y + 2, x + W - 2, y + H - 2, 0xFF6F7682);
        graphics.fill(x + 4, y + 4, x + W - 4, y + H - 4, 0xFFC9CED6);
        graphics.fill(x + 4, y + 4, x + W - 4, y + 6, 0xFFEEF0F3);
        graphics.fill(x + 4, y + 4, x + 6, y + H - 4, 0xFFEEF0F3);
        graphics.fill(x + 4, y + H - 6, x + W - 4, y + H - 4, 0xFF8E949E);
        graphics.fill(x + W - 6, y + 4, x + W - 4, y + H - 4, 0xFF8E949E);
        // The slots, each in a well.
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                well(graphics, SLOTS_X + col * 18, SLOTS_Y + row * 18);
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                well(graphics, SLOTS_X + col * 18, INVENTORY_Y + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            well(graphics, SLOTS_X + col * 18, INVENTORY_Y + 58);
        }
        drawRocker(graphics, x + ROCKER_X, y + ROCKER_Y);
        // The lamp: green cooling, amber on without power, dark off.
        int lamp = !on() ? 0xFF4A505A : powered() ? 0xFF5CDB6A : 0xFFE0A030;
        graphics.fill(x + ROCKER_X + ROCKER_W + 8, y + ROCKER_Y + 8, x + ROCKER_X + ROCKER_W + 14, y + ROCKER_Y + 14, 0xFF2B2F36);
        graphics.fill(x + ROCKER_X + ROCKER_W + 9, y + ROCKER_Y + 9, x + ROCKER_X + ROCKER_W + 13, y + ROCKER_Y + 13, lamp);
    }

    private void well(GuiGraphics graphics, int sx, int sy) {
        int x = leftPos + sx, y = topPos + sy;
        graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xFF6F7682);
        graphics.fill(x, y, x + 16, y + 16, 0xFF8E949E);
    }

    /** An I / O rocker: the pressed half is dark and sunk, the other raised; on is green, off red. */
    private void drawRocker(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + ROCKER_W, y + ROCKER_H, 0xFF20232A);
        int half = ROCKER_W / 2;
        boolean on = on();
        graphics.fill(x + 2, y + 2, x + half, y + ROCKER_H - 2, on ? 0xFF2F7A44 : 0xFF58D17A);
        graphics.fill(x + half, y + 2, x + ROCKER_W - 2, y + ROCKER_H - 2, on ? 0xFFE0675C : 0xFF8E2F28);
        // Raised edges on the half that is up.
        if (on) {
            graphics.fill(x + half, y + 2, x + ROCKER_W - 2, y + 4, 0xFFF0A8A2);
        } else {
            graphics.fill(x + 2, y + 2, x + half, y + 4, 0xFFB8F0C8);
        }
        graphics.drawString(font, "I", x + half / 2 - 2, y + 7, 0xFFFFFFFF, false);
        graphics.drawString(font, "O", x + half + half / 2 - 3, y + 7, 0xFFFFFFFF, false);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, titleLabelX, titleLabelY, INK, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, INK, false);
        Component state = Lang.component(!on() ? "urban_cold.status.off" : powered() ? "urban_cold.status.cooling" : "urban_cold.status.no_power");
        graphics.drawString(font, state, ROCKER_X + ROCKER_W + 22, ROCKER_Y + 7, INK, false);
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderTooltip(graphics, mouseX, mouseY);
        if (hoveredSlot == null && overRocker(mouseX, mouseY)) {
            graphics.renderTooltip(font, font.split(Lang.component("urban_cold.tip_power"), 200), mouseX, mouseY);
        }
    }

    private boolean overRocker(double mouseX, double mouseY) {
        double x = mouseX - leftPos, y = mouseY - topPos;
        return x >= ROCKER_X - 2 && x < ROCKER_X + ROCKER_W + 2 && y >= ROCKER_Y - 2 && y < ROCKER_Y + ROCKER_H + 2;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && overRocker(mouseX, mouseY) && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, UrbanColdMenu.BUTTON_POWER);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
