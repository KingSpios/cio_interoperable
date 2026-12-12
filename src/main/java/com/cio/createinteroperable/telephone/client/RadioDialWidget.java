package com.cio.createinteroperable.telephone.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.util.function.IntConsumer;
import com.cio.createinteroperable.telephone.RadioTuning;

/**
 * The Radio Telephone's frequency dial on its settings screen: a 32&nbsp;px pixel-art
 * knob ({@code textures/gui/radio_dial.png}, the in-world dial's colours) whose pointer
 * is drawn pixel by pixel, so it stays crisp at any angle. Straight up is channel 0,
 * 350&deg; clockwise is {@link RadioTuning#MAX_CHANNEL}, as on the block. Click or drag
 * to point it, scroll for one channel (Ctrl 10, Shift 100), arrow keys likewise. Drawn at
 * {@code scale} screen pixels per art pixel, to sit on a screen drawn in chunkier pixels.
 */
public class RadioDialWidget extends AbstractWidget {
    private static final ResourceLocation TEXTURE = CreateInteroperable.rl("textures/gui/radio_dial.png");
    private static final int SIZE = 32;
    private static final int POINTER = 0xFFF2E8D8;
    private static final int POINTER_SHADOW = 0xFF303A38;

    private final IntConsumer onChange;
    private final int scale;
    private int channel;

    public RadioDialWidget(int x, int y, int channel, int scale, IntConsumer onChange) {
        super(x, y, SIZE * scale, SIZE * scale, Lang.component("telephone.screen.channel"));
        this.channel = RadioTuning.clampChannel(channel);
        this.scale = scale;
        this.onChange = onChange;
    }

    public int channel() {
        return channel;
    }

    /** Points the dial at {@code channel} without telling the listener (it typed it). */
    public void setChannel(int channel) {
        this.channel = RadioTuning.clampChannel(channel);
    }

    private void turnTo(int channel) {
        int clamped = RadioTuning.clampChannel(channel);
        if (clamped != this.channel) {
            this.channel = clamped;
            onChange.accept(clamped);
        }
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.blit(TEXTURE, getX(), getY(), getWidth(), getHeight(), 0, 0, SIZE, SIZE, SIZE, SIZE);
        double angle = Math.toRadians(RadioTuning.dialDegrees(channel));
        double sin = Math.sin(angle), cos = Math.cos(angle);
        // Shadow one pixel down-right, then the pointer: whole art pixels, like the block's art.
        for (int pass = 0; pass < 2; pass++) {
            int offset = pass == 0 ? 1 : 0;
            int colour = pass == 0 ? POINTER_SHADOW : POINTER;
            for (float r = 3f; r <= 13f; r += 0.5f) {
                int px = getX() + ((int) Math.floor(SIZE / 2f + sin * r) + offset) * scale;
                int py = getY() + ((int) Math.floor(SIZE / 2f - cos * r) + offset) * scale;
                graphics.fill(px, py, px + scale, py + scale, colour);
            }
        }
        if (isHoveredOrFocused()) {
            graphics.renderOutline(getX() - 1, getY() - 1, getWidth() + 2, getHeight() + 2, 0x80FFFFFF);
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        pointAt(mouseX, mouseY);
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double dragX, double dragY) {
        pointAt(mouseX, mouseY);
    }

    private void pointAt(double mouseX, double mouseY) {
        double dx = mouseX - (getX() + getWidth() / 2.0), dy = mouseY - (getY() + getHeight() / 2.0);
        if (dx * dx + dy * dy < 4 * scale * scale) {
            return; // the centre has no direction
        }
        turnTo(RadioTuning.channelAt((float) Math.toDegrees(Math.atan2(dx, -dy))));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!isMouseOver(mouseX, mouseY) || scrollY == 0) {
            return false;
        }
        turnTo(channel + (int) Math.signum(scrollY) * step());
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isFocused()) {
            return false;
        }
        return switch (keyCode) {
            case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_UP -> {
                turnTo(channel + step());
                yield true;
            }
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_DOWN -> {
                turnTo(channel - step());
                yield true;
            }
            default -> false;
        };
    }

    private static int step() {
        return Screen.hasShiftDown() ? 100 : Screen.hasControlDown() ? 10 : 1;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Lang.component("telephone.screen.channel_value", channel));
    }
}
