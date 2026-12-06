package com.cio.createinteroperable.telephone.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

import java.util.function.IntConsumer;

/**
 * A rotary telephone dial on the telephone screen: put a finger in a hole, drag it clockwise to
 * the finger stop and let go, and that digit is dialled; the wheel then winds back by itself.
 * Art is 32-pixel-style pixel art drawn at {@code scale} screen pixels per art pixel: the plate
 * with its digits and the hub / finger stop ({@code textures/gui/telephone_dial.png}) are
 * sprites, the finger wheel between them (metal, ten holes) is drawn pixel by pixel from its
 * angle so it stays crisp however far it has turned.
 *
 * <p>Geometry matches {@code telephone_gui.py}: the hole of digit {@code d} (1-9, then 0 as the
 * tenth) sits at {@code 70 - 30 * (d - 1)} degrees clockwise from straight up and has to travel
 * to the stop at 115 degrees. While the wheel winds back it can't be grabbed, as on the real
 * thing.</p>
 */
public class RotaryDialWidget extends AbstractWidget {
    private static final ResourceLocation TEXTURE = CreateInteroperable.rl("textures/gui/telephone_dial.png");
    /** Art size of the dial box; its centre is the wheel's. */
    public static final int SIZE = 56;
    private static final double CENTRE = SIZE / 2.0;
    private static final double WHEEL_R = 24.5, HUB_R = 7.0, HOLE_POS = 18.5, HOLE_R = 3.9, HOLE_WALL = 4.9;
    private static final double STOP_DEGREES = 115.0;
    /** How near a hole's centre a click grabs it (art pixels). */
    private static final double GRAB_R = 5.5;
    /** Degrees short of the stop that still dial the digit when let go. */
    private static final double SLACK = 7.0;
    /** Winding back, degrees per second. */
    private static final double RETURN_SPEED = 420.0;

    private static final double[] HOLE_X = new double[10], HOLE_Y = new double[10];
    /** The digit dialled by hole {@code i} (0 = the hole nearest the stop, digit 1). */
    private static final int[] DIGIT = {1, 2, 3, 4, 5, 6, 7, 8, 9, 0};

    static {
        for (int i = 0; i < 10; i++) {
            double angle = Math.toRadians(holeDegrees(i));
            HOLE_X[i] = HOLE_POS * Math.sin(angle);
            HOLE_Y[i] = -HOLE_POS * Math.cos(angle);
        }
    }

    private final int scale;
    private final IntConsumer onDigit;
    /** The wheel's turn, degrees clockwise. */
    private double rotation;
    /** The hole being dragged (-1 none) and the unclamped turn the mouse asks for. */
    private int grabbed = -1;
    private double asked;
    private double lastMouseAngle;
    private boolean returning;
    private long lastFrame;
    /** The 30-degree step the last winding-back click sounded for. */
    private int clickedStep;

    public RotaryDialWidget(int x, int y, int scale, IntConsumer onDigit) {
        super(x, y, SIZE * scale, SIZE * scale, Lang.component("telephone.screen.rotary"));
        this.scale = scale;
        this.onDigit = onDigit;
    }

    private static double holeDegrees(int i) {
        return 70.0 - 30.0 * i;
    }

    /** Degrees hole {@code i} must turn clockwise to reach the finger stop. */
    private static double travel(int i) {
        return STOP_DEGREES - holeDegrees(i);
    }

    private double centreX() {
        return getX() + getWidth() / 2.0;
    }

    private double centreY() {
        return getY() + getHeight() / 2.0;
    }

    // --- drawing ----------------------------------------------------------------

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        advance();
        graphics.blit(TEXTURE, getX(), getY(), getWidth(), getHeight(), 0, 0, SIZE, SIZE, SIZE * 2, SIZE);
        drawWheel(graphics);
        graphics.blit(TEXTURE, getX(), getY(), getWidth(), getHeight(), SIZE, 0, SIZE, SIZE, SIZE * 2, SIZE);
        if (isHoveredOrFocused() && grabbed < 0 && !returning) {
            graphics.renderOutline(getX() - 1, getY() - 1, getWidth() + 2, getHeight() + 2, 0x60FFFFFF);
        }
    }

    /** Winds the wheel back at a steady speed once it was let go. */
    private void advance() {
        long now = Util.getMillis();
        double dt = lastFrame == 0 ? 0 : Math.min(0.1, (now - lastFrame) / 1000.0);
        lastFrame = now;
        if (!returning) {
            return;
        }
        rotation = Math.max(0, rotation - RETURN_SPEED * dt);
        int step = (int) (rotation / 30.0);
        if (step < clickedStep) {
            clickedStep = step;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.COMPARATOR_CLICK, 1.9f, 0.25f));
        }
        if (rotation <= 0) {
            returning = false;
            clickedStep = 0;
        }
    }

    private void drawWheel(GuiGraphics graphics) {
        double phi = Math.toRadians(rotation);
        double cos = Math.cos(phi), sin = Math.sin(phi);
        // The holes' centres in the screen frame, for the shaded wall of each.
        for (int j = 0; j < SIZE; j++) {
            for (int i = 0; i < SIZE; i++) {
                double dx = i + 0.5 - CENTRE, dy = j + 0.5 - CENTRE;
                double r2 = dx * dx + dy * dy;
                if (r2 > WHEEL_R * WHEEL_R || r2 < HUB_R * HUB_R) {
                    continue;
                }
                // The point of the wheel under this pixel: the screen vector turned back by the rotation.
                double wx = dx * cos + dy * sin, wy = -dx * sin + dy * cos;
                int colour = wheelColour(dx, dy, wx, wy, Math.sqrt(r2), cos, sin);
                if (colour != 0) {
                    int px = getX() + i * scale, py = getY() + j * scale;
                    graphics.fill(px, py, px + scale, py + scale, colour);
                }
            }
        }
    }

    /** The wheel's colour at a pixel, or 0 where a hole shows the plate. */
    private static int wheelColour(double dx, double dy, double wx, double wy, double r, double cos, double sin) {
        double nearest = Double.MAX_VALUE;
        double offX = 0, offY = 0;
        for (int h = 0; h < 10; h++) {
            double hx = wx - HOLE_X[h], hy = wy - HOLE_Y[h];
            double d = hx * hx + hy * hy;
            if (d < nearest) {
                nearest = d;
                offX = hx;
                offY = hy;
            }
        }
        nearest = Math.sqrt(nearest);
        if (nearest < HOLE_R) {
            return 0;
        }
        double light = (-dx - dy) / (r + 1e-6) / 1.414;
        int base;
        if (nearest < HOLE_WALL) {
            // The hole's wall, seen in the screen frame: lit on the lower right, in shadow on the upper left.
            double sxOff = offX * cos - offY * sin, syOff = offX * sin + offY * cos;
            base = (sxOff + syOff) < 0 ? 0x4C4F56 : 0xD6D8DD;
        } else if (r > 23.3) {
            base = shadeRgb(0xBDC0C7, light * 40);
        } else if (r < HUB_R + 1.3) {
            base = 0x5A5D64;
        } else {
            int grain = grain((int) Math.floor(wx + 40), (int) Math.floor(wy + 40));
            base = shadeRgb(0xA9ACB3, light * 14 + grain);
        }
        return 0xFF000000 | base;
    }

    /** Fixed, tiny speckle of the wheel's metal (turns with the wheel). */
    private static int grain(int u, int v) {
        int h = u * 73856093 ^ v * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return (h & 7) - 3;
    }

    private static int shadeRgb(int rgb, double d) {
        int r = clamp(((rgb >> 16) & 0xFF) + d), g = clamp(((rgb >> 8) & 0xFF) + d), b = clamp((rgb & 0xFF) + d);
        return (r << 16) | (g << 8) | b;
    }

    private static int clamp(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    // --- dragging ---------------------------------------------------------------

    private double mouseAngle(double mouseX, double mouseY) {
        return Math.toDegrees(Math.atan2(mouseX - centreX(), -(mouseY - centreY())));
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        grabbed = -1;
        if (returning) {
            return;
        }
        double ax = (mouseX - centreX()) / scale, ay = (mouseY - centreY()) / scale;
        for (int h = 0; h < 10; h++) {
            double dx = ax - HOLE_X[h], dy = ay - HOLE_Y[h];
            if (dx * dx + dy * dy <= GRAB_R * GRAB_R) {
                grabbed = h;
                asked = 0;
                rotation = 0;
                lastMouseAngle = mouseAngle(mouseX, mouseY);
                return;
            }
        }
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double dragX, double dragY) {
        if (grabbed < 0) {
            return;
        }
        double angle = mouseAngle(mouseX, mouseY);
        double step = angle - lastMouseAngle;
        if (step > 180) {
            step -= 360;
        } else if (step < -180) {
            step += 360;
        }
        lastMouseAngle = angle;
        asked += step;
        rotation = Math.max(0, Math.min(travel(grabbed), asked));
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        release();
    }

    /** Lets go of the hole being dragged (the screen calls this too, as the mouse can leave the dial). */
    public void release() {
        if (grabbed < 0) {
            return;
        }
        boolean dialled = rotation >= travel(grabbed) - SLACK;
        int digit = DIGIT[grabbed];
        grabbed = -1;
        returning = rotation > 0;
        clickedStep = (int) (rotation / 30.0);
        if (dialled) {
            onDigit.accept(digit);
        }
    }

    /** Silent: the winding back clicks instead of a button press. */
    @Override
    public void playDownSound(SoundManager sounds) {
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
