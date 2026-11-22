package com.cio.createinteroperable.pole.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.pole.StreetSign;
import com.cio.createinteroperable.pole.StreetSignPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** What a Utility Pole's street sign says: one line, sent when the screen closes (Enter or Esc). */
public class StreetSignScreen extends Screen {
    private final BlockPos pos;
    private final Direction side;
    private final String initialText;
    private EditBox textBox;

    StreetSignScreen(BlockPos pos, Direction side, String initialText) {
        super(Lang.component("utility_pole.street_sign.title"));
        this.pos = pos;
        this.side = side;
        this.initialText = initialText;
    }

    @Override
    protected void init() {
        textBox = new EditBox(font, width / 2 - 100, height / 2 - 10, 200, 20, Lang.component("utility_pole.street_sign.text"));
        textBox.setMaxLength(StreetSign.MAX_TEXT);
        textBox.setValue(initialText);
        addRenderableWidget(textBox);
        setInitialFocus(textBox);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** No world blur behind this screen (the Menu Background Blurriness option): the block being set stays in view. */
    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 30, 0xFFFFFF);
    }

    @Override
    public void removed() {
        PacketDistributor.sendToServer(new StreetSignPacket(pos, side.get2DDataValue(), textBox.getValue()));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
