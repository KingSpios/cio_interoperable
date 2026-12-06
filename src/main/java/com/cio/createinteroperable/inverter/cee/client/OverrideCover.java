package com.cio.createinteroperable.inverter.cee.client;

import com.cio.createinteroperable.Lang;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The override's guarded switch, drawn the same on both inverter panels: a recessed well with a red
 * bat switch (up = override on, lamp lit), under a hazard-striped cover hinged along its top edge.
 *
 * <p>The cover swings up to {@link #OPEN_DEGREES} about its hinge. Seen face on, that is its height
 * times the cosine of the angle: the striped face shortens towards the hinge, then past 90 degrees
 * its plain underside appears above the hinge (the pose is scaled by that cosine, so a negative
 * one flips the underside upwards). Open, it stands {@link #flapHeight} above the well, and a
 * click there shuts it; the panels keep that strip free.</p>
 *
 * <p>All in GUI pixels; {@code x, y, w, h} is the well and the shut cover's outline.</p>
 */
final class OverrideCover {
    static final float OPEN_DEGREES = 120f;

    private static final int STEEL = 0xFF8E9298, STEEL_LIGHT = 0xFFC9CDD2, STEEL_DARK = 0xFF4A4D52;
    private static final int STRIPE_YELLOW = 0xFFF2C230, STRIPE_BLACK = 0xFF1E1E20;
    private static final int UNDERSIDE = 0xFF5C6066, UNDERSIDE_DARK = 0xFF3C3F44;
    private static final int WELL = 0xFF17171A, WELL_RIM = 0xFF2C2C30;
    private static final int SWITCH_BODY = 0xFFB52A22, SWITCH_LIGHT = 0xFFE8574A, SWITCH_DARK = 0xFF6E1813;
    private static final int LAMP_ON = 0xFFFF4A3A, LAMP_OFF = 0xFF451A17;
    private static final int LABEL_PLATE = 0xFF1E1E20, LABEL_INK = 0xFFF2C230;
    private static final int HOVER = 0xFFFFFFFF;

    private OverrideCover() {
    }

    /** How far the open cover stands above the well, GUI px. */
    static int flapHeight(int h) {
        return (int) Math.ceil(h * -Math.cos(Math.toRadians(OPEN_DEGREES)));
    }

    /** The click zone of the cover itself: the well while shut, the flap above it while open. */
    static boolean overCover(double mx, double my, int x, int y, int w, int h, boolean open) {
        return open ? mx >= x && mx < x + w && my >= y - flapHeight(h) - 2 && my < y + 3
                : mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** The switch's click zone, only meaningful with the cover open. */
    static boolean overSwitch(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y + 3 && my < y + h;
    }

    static void draw(GuiGraphics g, Font font, int x, int y, int w, int h, float openness, boolean on,
                     boolean hoverCover, boolean hoverSwitch) {
        drawWell(g, font, x, y, w, h, on, hoverSwitch && openness > 0.9f);
        double cos = Math.cos(Math.toRadians(OPEN_DEGREES * openness));
        // Shadow the cover throws on the well while it is up a little.
        if (openness > 0 && cos > 0) {
            int shade = (int) (0x90 * Math.sin(Math.PI * Math.min(1, openness * 1.5)));
            g.fill(x, y, x + w, y + h, shade << 24);
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 50);
        g.pose().scale(1f, (float) cos, 1f);
        if (cos > 0.02) {
            drawFace(g, font, w, h, hoverCover);
        } else if (cos < -0.02) {
            drawUnderside(g, w, h, hoverCover);
        }
        g.pose().popPose();
        // The hinge knuckles, always on top.
        for (int kx : new int[]{x + 3, x + w / 2 - 3, x + w - 9}) {
            g.fill(kx, y - 2, kx + 6, y + 2, STEEL_DARK);
            g.fill(kx + 1, y - 1, kx + 5, y + 1, STEEL_LIGHT);
        }
    }

    /** The well: dark recess, a bat switch thrown up (on) or down (off), its lamp, ON / OFF marks. */
    private static void drawWell(GuiGraphics g, Font font, int x, int y, int w, int h, boolean on, boolean hover) {
        g.fill(x, y, x + w, y + h, WELL_RIM);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, WELL);
        int cx = x + w / 2, cy = y + h / 2 + 1;
        // Bushing.
        g.fill(cx - 4, cy - 2, cx + 4, cy + 3, STEEL_DARK);
        g.fill(cx - 3, cy - 1, cx + 3, cy + 2, STEEL);
        // The bat: from the bushing to a ball end, up or down.
        int len = Math.max(5, h / 2 - 5);
        int tip = on ? cy - len : cy + len;
        int top = Math.min(cy, tip), bottom = Math.max(cy, tip);
        g.fill(cx - 1, top, cx + 2, bottom, SWITCH_DARK);
        g.fill(cx - 1, top, cx + 1, bottom, SWITCH_BODY);
        g.fill(cx - 3, tip - 2, cx + 4, tip + 3, SWITCH_DARK);
        g.fill(cx - 2, tip - 2, cx + 3, tip + 2, SWITCH_BODY);
        g.fill(cx - 2, tip - 2, cx, tip, SWITCH_LIGHT);
        // Lamp, top right; ON / OFF marks left.
        g.fill(x + w - 7, y + 3, x + w - 3, y + 7, on ? LAMP_ON : LAMP_OFF);
        if (on) {
            g.fill(x + w - 7, y + 3, x + w - 6, y + 4, 0xFFFFFFFF);
        }
        small(g, font, Lang.component("inverter.override.on").getString(), x + 3, y + 3, on ? LAMP_ON : 0xFF77777C);
        small(g, font, Lang.component("inverter.override.off").getString(), x + 3, y + h - 7, on ? 0xFF77777C : 0xFFBBBBBB);
        if (hover) {
            outline(g, x, y, w, h, HOVER);
        }
    }

    /** The cover's face, in its own coordinates (0..w, 0..h): steel rim, hazard stripes, a label plate. */
    private static void drawFace(GuiGraphics g, Font font, int w, int h, boolean hover) {
        g.fill(0, 0, w, h, STEEL_DARK);
        g.fill(1, 1, w - 1, h - 1, STEEL);
        // Diagonal hazard stripes inside a 2 px steel rim, clipped by hand (a scissor wouldn't follow the pose's scale).
        for (int sx = -h; sx < w; sx += 6) {
            for (int row = 2; row < h - 2; row++) {
                int a = sx + row - 2, b = a + 3;
                int x0 = Math.max(2, a), x1 = Math.min(w - 2, b);
                if (x1 > x0) {
                    g.fill(x0, row, x1, row + 1, STRIPE_YELLOW);
                }
                int c = b, d = b + 3;
                int x2 = Math.max(2, c), x3 = Math.min(w - 2, d);
                if (x3 > x2) {
                    g.fill(x2, row, x3, row + 1, STRIPE_BLACK);
                }
            }
        }
        // Label plate across the middle.
        String text = Lang.component("inverter.override.cover").getString();
        int plateH = 9, py = h / 2 - plateH / 2;
        g.fill(2, py, w - 2, py + plateH, LABEL_PLATE);
        float scale = Math.min(1f, (w - 6) / (float) Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(w / 2.0 - font.width(text) * scale / 2.0, py + 1 + (1 - scale) * 4, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, 0, 0, LABEL_INK, false);
        g.pose().popPose();
        g.fill(1, 0, w - 1, 1, STEEL_LIGHT);
        if (hover) {
            outline(g, 0, 0, w, h, HOVER);
        }
    }

    /** The cover's underside, seen once it is past upright. */
    private static void drawUnderside(GuiGraphics g, int w, int h, boolean hover) {
        g.fill(0, 0, w, h, UNDERSIDE_DARK);
        g.fill(1, 1, w - 1, h - 1, UNDERSIDE);
        g.fill(3, 3, w - 3, h - 3, UNDERSIDE_DARK);
        g.fill(4, 4, w - 4, h - 4, UNDERSIDE);
        if (hover) {
            outline(g, 0, 0, w, h, HOVER);
        }
    }

    private static void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** Half-size text for the tiny ON / OFF marks. */
    private static void small(GuiGraphics g, Font font, String text, int x, int y, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.5f, 0.5f, 1f);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    /** The tooltip for the cover or the switch under the mouse, or null. */
    static Component tooltip(double mx, double my, int x, int y, int w, int h, float openness, boolean open, boolean on) {
        if (overCover(mx, my, x, y, w, h, open && openness > 0.5f)) {
            return Lang.component(open ? "inverter.override.cover_open_tooltip" : "inverter.override.cover_tooltip");
        }
        if (open && openness > 0.9f && overSwitch(mx, my, x, y, w, h)) {
            return Lang.component(on ? "inverter.override.switch_on_tooltip" : "inverter.override.switch_off_tooltip");
        }
        return null;
    }
}
