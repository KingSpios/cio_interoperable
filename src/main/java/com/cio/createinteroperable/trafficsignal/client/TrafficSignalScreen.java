package com.cio.createinteroperable.trafficsignal.client;

import com.cio.createinteroperable.trafficsignal.*;

import com.cio.createinteroperable.trafficsignal.SignalLang;
import com.simibubi.create.foundation.gui.AllIcons;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import com.cio.createinteroperable.api.client.ScreenStyleApi;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Traffic Signal's screen, laid out like Create's train schedule and drawn with Create's own
 * schedule art ({@code create:textures/gui/schedule.png}, {@code widgets.png}, {@link AllIcons}).
 *
 * <ul>
 *   <li><b>Phases</b>: the program as schedule cards down a strip, the current one marked by the
 *   schedule's pointer. Each card: its number (click: switch to it now), the three lamps (click
 *   cycles off / on / blinking, right-click backwards) and its seconds (arrows or scroll, shift
 *   for 10). Card buttons remove, duplicate and move it; the "+" card adds one (up to 10).</li>
 *   <li><b>Links</b>: the auxiliary switch, then every signal sharing this one's data line, with
 *   its role and lamps; "edit" turns the whole screen to that signal.</li>
 * </ul>
 *
 * <p>Bottom bar: the two tabs, Timer / Redstone, next phase, a status line, Done (and Back while
 * editing a linked signal). Every change goes to the server at once ({@link TrafficSignalEditPacket});
 * the screen redraws from the block entity as it syncs back.</p>
 */
public class TrafficSignalScreen extends Screen {
    private static final ResourceLocation SCHEDULE = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/schedule.png");
    private static final ResourceLocation WIDGETS = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/widgets.png");
    private static final int BG_W = 256, BG_H = 226;
    private static final int LIST_X0 = 16, LIST_Y0 = 16, LIST_X1 = 236, LIST_Y1 = 189;
    private static final int CARD_X = 25, CARD_W = 195, CARD_H = 26, FIRST_Y = 25, GAP = 10;
    private static final int BAR_Y = 196;
    private static final int TAB_PHASES_X = 21, TAB_LINKS_X = 41, TIMER_X = 65, NEXT_X = 85, BACK_X = 192, DONE_X = BG_W - 42;
    private static final int LAMP_X0 = 70, LAMP_STEP = 18, LAMP_Y = 3;
    private static final int SEC_LEFT_X = 128, SEC_RIGHT_X = 176, SEC_Y = 3;

    private static final int TEXT_DARK = 0xFF505050;
    private static final int[] LAMP_ON = {0xFFF0402E, 0xFFF7C430, 0xFF46DA62};
    private static final int[] LAMP_OFF = {0xFF452622, 0xFF453B22, 0xFF22422A};

    private final BlockPos origin;
    private BlockPos target;
    private int tab;
    private double scroll;
    private final List<Component> tooltip = new ArrayList<>();

    TrafficSignalScreen(BlockPos origin) {
        super(SignalLang.component("traffic_signal.screen.title"));
        this.origin = origin;
        this.target = origin;
    }

    private int left() {
        return (width - BG_W) / 2;
    }

    private int top() {
        return (height - BG_H) / 2;
    }

    @Nullable
    private TrafficSignalBlockEntity signal(BlockPos pos) {
        return minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(pos) instanceof TrafficSignalBlockEntity be ? be : null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (signal(origin) == null || (!target.equals(origin) && signal(target) == null)) {
            if (signal(origin) == null) {
                onClose();
            } else {
                target = origin;
            }
        }
    }

    /** No world blur (user rule for CIO screens). */
    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    // --- drawing helpers ---------------------------------------------------------------

    private static void sheet(GuiGraphics g, int x, int y, int u, int v, int w, int h) {
        g.blit(SCHEDULE, x, y, u, v, w, h, 256, 256);
    }

    private static void stretch(GuiGraphics g, int x, int y, int w, int h, int u, int v, int uw, int vh) {
        if (w > 0 && h > 0) {
            g.blit(SCHEDULE, x, y, w, h, u, v, uw, vh, 256, 256);
        }
    }

    /** A schedule card, as Create draws one: light rim, dark border, medium body, header {@code light} or medium. */
    private static void card(GuiGraphics g, int x, int y, int w, int h, boolean lightHeader) {
        stretch(g, x, y + 1, w, h - 2, 7, 233, 1, 1);
        stretch(g, x + 1, y, w - 2, h, 7, 233, 1, 1);
        stretch(g, x + 1, y + 1, w - 2, h - 2, 5, 233, 1, 1);
        stretch(g, x + 2, y + 2, w - 4, h - 4, 6, 233, 1, 1);
        if (lightHeader) {
            stretch(g, x + 2, y + 2, w - 4, Math.min(22, h - 4), 7, 233, 1, 1);
        }
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void button(GuiGraphics g, int x, int y, AllIcons icon, boolean active, boolean green, boolean enabled, int mx, int my) {
        int u = !enabled ? 90 : active ? 36 : green ? 72 : in(mx, my, x, y, 18, 18) ? 18 : 0;
        g.blit(WIDGETS, x, y, u, 0, 18, 18, 256, 256);
        icon.render(g, x + 1, y + 1);
    }

    private void lamp(GuiGraphics g, int x, int y, int lamp, TrafficSignalBlockEntity.Mode mode, boolean hover) {
        boolean blinkLit = (System.currentTimeMillis() / 500) % 2 == 0;
        boolean lit = mode == TrafficSignalBlockEntity.Mode.ON || (mode == TrafficSignalBlockEntity.Mode.BLINK && blinkLit);
        int frame = hover ? 0xFFDDDDDD : 0xFF1C1C1C;
        g.fill(x + 1, y, x + 15, y + 16, frame);
        g.fill(x, y + 1, x + 16, y + 15, frame);
        g.fill(x + 2, y + 2, x + 14, y + 14, 0xFF101010);
        g.fill(x + 3, y + 2, x + 13, y + 14, lit ? LAMP_ON[lamp] : LAMP_OFF[lamp]);
        g.fill(x + 2, y + 3, x + 14, y + 13, lit ? LAMP_ON[lamp] : LAMP_OFF[lamp]);
        if (lit) {
            g.fill(x + 4, y + 4, x + 7, y + 6, 0x90FFFFFF);
        }
        if (mode == TrafficSignalBlockEntity.Mode.BLINK) {
            // Blinking: a small notch under the lens.
            g.fill(x + 6, y + 15, x + 10, y + 16, 0xFFFFD040);
        }
    }

    private static MutableComponent lampName(int lamp) {
        return SignalLang.component("traffic_signal.lamp." + TrafficSignal.lampName(TrafficSignal.LAMP_BITS[lamp]));
    }

    private static MutableComponent modeName(TrafficSignalBlockEntity.Mode mode) {
        return SignalLang.component("traffic_signal.mode." + mode.key());
    }

    // --- render ----------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        super.render(g, mx, my, partialTick);
        tooltip.clear();
        int l = left(), t = top();
        TrafficSignalBlockEntity be = signal(target);
        sheet(g, l, t, 0, 0, BG_W, BG_H);

        Component title = target.equals(origin) ? this.title
                : SignalLang.component("traffic_signal.screen.title_linked", target.getX(), target.getY(), target.getZ());
        FormattedCharSequence titleText = title.getVisualOrderText();
        // The shared Create-style header: slate bar, near-white shadowed title on the left, as every CIO Create-style screen.
        ScreenStyleApi.header(g, font, l, t, ScreenStyleApi.HeaderColour.SLATE, title, null);

        if (be != null) {
            clampScroll(be);
            g.enableScissor(l + LIST_X0, t + LIST_Y0, l + LIST_X1, t + LIST_Y1);
            if (tab == 0) {
                renderPhases(g, be, mx, my);
            } else {
                renderLinks(g, be, mx, my);
            }
            g.disableScissor();
            g.fillGradient(l + LIST_X0, t + LIST_Y0, l + LIST_X1, t + LIST_Y0 + 10, 0x77000000, 0x00000000);
            g.fillGradient(l + LIST_X0, t + LIST_Y1 - 10, l + LIST_X1, t + LIST_Y1, 0x00000000, 0x77000000);
            renderBar(g, be, mx, my);
        }
        if (!tooltip.isEmpty()) {
            g.renderComponentTooltip(font, tooltip, mx, my);
        }
    }

    private int contentHeight(TrafficSignalBlockEntity be) {
        if (tab == 0) {
            int n = be.phases().size();
            int end = FIRST_Y + n * (CARD_H + GAP);
            return (n < TrafficSignalBlockEntity.MAX_PHASES ? end + 16 : end - GAP) + 8;
        }
        return FIRST_Y + 44 + 14 + Math.max(1, origin().links().size() + (target.equals(origin) ? 0 : 1)) * (CARD_H + 4) + 8;
    }

    private TrafficSignalBlockEntity origin() {
        TrafficSignalBlockEntity be = signal(origin);
        return be != null ? be : signal(target);
    }

    private void clampScroll(TrafficSignalBlockEntity be) {
        double max = Math.max(0, contentHeight(be) - LIST_Y1);
        scroll = Mth.clamp(scroll, 0, max);
    }

    private void renderPhases(GuiGraphics g, TrafficSignalBlockEntity be, int mx, int my) {
        int l = left(), t = top();
        int off = (int) Math.round(scroll);
        stretch(g, l + 33, t + LIST_Y0, 3, LIST_Y1 - LIST_Y0, 5, 235, 3, 1);
        List<TrafficSignalPhase> phases = be.phases();
        boolean aux = be.isAuxiliary();
        boolean running = be.isTimer() || aux;
        int y = FIRST_Y;
        for (int i = 0; i < phases.size(); i++) {
            TrafficSignalPhase phase = phases.get(i);
            int cx = l + CARD_X, cy = t + y - off;
            boolean current = running && i == be.phaseIndex();
            card(g, cx, cy, CARD_W, CARD_H, current);
            stretch(g, cx + 8, cy, 3, CARD_H + (i + 1 < phases.size() ? GAP : 0), 5, 237, 3, 1);
            sheet(g, cx + 4, cy + 5, 1, 239, 11, 16);

            // Number: click to switch to it now.
            MutableComponent label = SignalLang.component("traffic_signal.screen.phase", i + 1);
            g.drawString(font, label, cx + 22, cy + 8, 0xFFFFFFFF, true);
            if (in(mx, my, cx + 18, cy + 3, 48, 18) && inList(mx, my)) {
                tooltip.add(label.copy().withStyle(ChatFormatting.WHITE));
                tooltip.add(SignalLang.component(aux ? "traffic_signal.screen.jump_aux" : "traffic_signal.screen.jump").withStyle(ChatFormatting.GRAY));
            }

            for (int lampIndex = 0; lampIndex < 3; lampIndex++) {
                int lx = cx + LAMP_X0 + lampIndex * LAMP_STEP, ly = cy + LAMP_Y;
                boolean hover = in(mx, my, lx, ly, 16, 16) && inList(mx, my);
                lamp(g, lx, ly, lampIndex, phase.lamp(lampIndex), hover);
                if (hover) {
                    tooltip.add(SignalLang.component("traffic_signal.goggles.lamp", lampName(lampIndex), modeName(phase.lamp(lampIndex))));
                    tooltip.add(SignalLang.component("traffic_signal.screen.lamp_hint").withStyle(ChatFormatting.GRAY));
                }
            }

            // Seconds.
            int sl = cx + SEC_LEFT_X, sr = cx + SEC_RIGHT_X;
            sheet(g, sl, cy + SEC_Y + 4, 161, 247, 4, 8);
            sheet(g, sr, cy + SEC_Y + 4, 166, 247, 4, 8);
            Component seconds = aux ? Component.literal("-") : SignalLang.component("traffic_signal.screen.seconds", phase.seconds());
            g.drawString(font, seconds, (sl + sr + 4) / 2 - font.width(seconds) / 2, cy + 8, aux ? 0xFFA0A0A0 : 0xFFFFFFFF, true);
            if (in(mx, my, sl - 4, cy + SEC_Y, sr - sl + 12, 16) && inList(mx, my)) {
                if (aux) {
                    tooltip.add(SignalLang.component("traffic_signal.screen.duration_aux"));
                } else {
                    tooltip.add(SignalLang.component("traffic_signal.screen.duration", phase.seconds()));
                    tooltip.add(SignalLang.component("traffic_signal.screen.duration_hint").withStyle(ChatFormatting.GRAY));
                }
            }

            // Card buttons: remove, duplicate, move up / down.
            sheet(g, cx + CARD_W - 14, cy + 2, 51, 243, 12, 12);
            if (phases.size() < TrafficSignalBlockEntity.MAX_PHASES) {
                sheet(g, cx + CARD_W - 14, cy + CARD_H - 14, 65, 243, 12, 12);
            }
            if (i > 0) {
                sheet(g, cx + CARD_W, cy + 8, 51, 230, 12, 12);
            }
            if (i < phases.size() - 1) {
                sheet(g, cx + CARD_W, cy + 22, 65, 230, 12, 12);
            }
            hint(mx, my, cx + CARD_W - 14, cy + 2, 12, 12, "traffic_signal.screen.remove");
            if (phases.size() < TrafficSignalBlockEntity.MAX_PHASES) {
                hint(mx, my, cx + CARD_W - 14, cy + CARD_H - 14, 12, 12, "traffic_signal.screen.duplicate");
            }

            if (current) {
                int pointerY = Mth.clamp(cy + 4, t + LIST_Y0 + 2, t + LIST_Y1 - 19);
                g.disableScissor();
                if (pointerY == cy + 4) {
                    sheet(g, l, pointerY, 185, 239, 21, 16);
                } else {
                    sheet(g, l, pointerY, 171, 239, 13, 16);
                }
                g.enableScissor(l + LIST_X0, t + LIST_Y0, l + LIST_X1, t + LIST_Y1);
            }

            y += CARD_H;
            if (i + 1 < phases.size()) {
                sheet(g, cx + 4, t + y - off - 3, 23, 239, 11, 16);
                y += GAP;
            }
        }
        if (phases.size() < TrafficSignalBlockEntity.MAX_PHASES) {
            if (!phases.isEmpty()) {
                y += 9;
            }
            sheet(g, l + 29, t + y - off, 34, 239, 11, 16);
            sheet(g, l + 43, t + y - off, 79, 239, 16, 16);
            hint(mx, my, l + 43, t + y - off, 16, 16, "traffic_signal.screen.add");
        }
    }

    private void hint(int mx, int my, int x, int y, int w, int h, String key) {
        if (in(mx, my, x, y, w, h) && inList(mx, my)) {
            tooltip.add(SignalLang.component(key));
        }
    }

    private boolean inList(double mx, double my) {
        return in(mx, my, left() + LIST_X0, top() + LIST_Y0, LIST_X1 - LIST_X0, LIST_Y1 - LIST_Y0);
    }

    private void renderLinks(GuiGraphics g, TrafficSignalBlockEntity be, int mx, int my) {
        int l = left(), t = top();
        int off = (int) Math.round(scroll);
        int cx = l + CARD_X, cy = t + FIRST_Y - off;

        // The edited signal: the auxiliary switch.
        card(g, cx, cy, CARD_W + 12, 40, true);
        int bx = cx + 8, by = cy + 7;
        boolean boxHover = in(mx, my, bx - 2, by - 2, CARD_W, 14) && inList(mx, my);
        g.fill(bx, by, bx + 10, by + 10, boxHover ? 0xFFDDDDDD : 0xFF1C1C1C);
        g.fill(bx + 1, by + 1, bx + 9, by + 9, 0xFF3A3A3A);
        if (be.isAuxiliary()) {
            g.fill(bx + 2, by + 2, bx + 8, by + 8, 0xFF5FD35F);
        }
        g.drawString(font, SignalLang.component("traffic_signal.screen.links.aux"), bx + 15, by + 1, 0xFFFFFFFF, true);
        BlockPos lead = be.controllerPos();
        Component follow = lead == null ? SignalLang.component("traffic_signal.screen.links.no_controller")
                : SignalLang.component("traffic_signal.screen.links.follows", lead.getX(), lead.getY(), lead.getZ());
        g.drawString(font, follow, bx + 15, by + 16, be.isAuxiliary() ? 0xFFE0E0E0 : 0xFFA0A0A0, true);
        if (boxHover) {
            tooltip.add(SignalLang.component("traffic_signal.screen.links.aux"));
            tooltip.add(SignalLang.component("traffic_signal.screen.links.aux_hint").withStyle(ChatFormatting.GRAY));
        }

        TrafficSignalBlockEntity home = origin();
        List<BlockPos> listed = new ArrayList<>();
        if (!target.equals(origin)) {
            listed.add(origin);
        }
        for (BlockPos at : home.links()) {
            if (!at.equals(target)) {
                listed.add(at);
            }
        }
        int y = FIRST_Y + 44;
        g.drawString(font, SignalLang.component("traffic_signal.screen.links.header", home.links().size()), cx + 2, t + y - off, 0xFFE0E0E0, true);
        y += 14;
        if (listed.isEmpty()) {
            int ty = t + y - off;
            for (FormattedCharSequence line : font.split(SignalLang.component("traffic_signal.screen.links.none"), CARD_W)) {
                g.drawString(font, line, cx + 2, ty, 0xFFA0A0A0, true);
                ty += 10;
            }
            return;
        }
        for (BlockPos at : listed) {
            int ry = t + y - off;
            TrafficSignalBlockEntity other = signal(at);
            card(g, cx, ry, CARD_W + 12, CARD_H, false);
            Component name = at.equals(origin) && !target.equals(origin)
                    ? SignalLang.component("traffic_signal.screen.links.opened", at.getX(), at.getY(), at.getZ())
                    : SignalLang.component("traffic_signal.screen.links.pos", at.getX(), at.getY(), at.getZ());
            g.drawString(font, name, cx + 8, ry + 5, 0xFFFFFFFF, true);
            double distance = Math.sqrt(at.distSqr(target));
            MutableComponent role = other == null ? SignalLang.component("traffic_signal.screen.links.unloaded")
                    : SignalLang.component(other.isAuxiliary() ? "traffic_signal.screen.links.auxiliary" : "traffic_signal.screen.links.controller");
            g.drawString(font, SignalLang.component("traffic_signal.screen.links.role", role, Math.round(distance)), cx + 8, ry + 15, 0xFFB8B8B8, false);
            if (other != null) {
                int lit = other.litLamps();
                for (int i = 0; i < 3; i++) {
                    int lx = cx + 130 + i * 9;
                    g.fill(lx, ry + 9, lx + 8, ry + 17, 0xFF1C1C1C);
                    g.fill(lx + 1, ry + 10, lx + 7, ry + 16, (lit & TrafficSignal.LAMP_BITS[i]) != 0 ? LAMP_ON[i] : LAMP_OFF[i]);
                }
            }
            int ex = cx + CARD_W - 12, ey = ry + 4;
            button(g, ex, ey, AllIcons.I_MTD_RIGHT, false, false, other != null, mx, my);
            if (in(mx, my, ex, ey, 18, 18) && inList(mx, my)) {
                tooltip.add(SignalLang.component("traffic_signal.screen.links.edit"));
            }
            y += CARD_H + 4;
        }
    }

    private void renderBar(GuiGraphics g, TrafficSignalBlockEntity be, int mx, int my) {
        int l = left(), t = top();
        button(g, l + TAB_PHASES_X, t + BAR_Y, AllIcons.I_REFRESH, tab == 0, false, true, mx, my);
        button(g, l + TAB_LINKS_X, t + BAR_Y, AllIcons.I_TARGET, tab == 1, false, true, mx, my);
        boolean aux = be.isAuxiliary();
        button(g, l + TIMER_X, t + BAR_Y, be.isTimer() ? AllIcons.I_PLAY : AllIcons.I_PAUSE, false, be.isTimer() && !aux, !aux, mx, my);
        button(g, l + NEXT_X, t + BAR_Y, AllIcons.I_MTD_RIGHT, false, false, !aux && !be.phases().isEmpty(), mx, my);
        if (!target.equals(origin)) {
            button(g, l + BACK_X, t + BAR_Y, AllIcons.I_MTD_LEFT, false, false, true, mx, my);
        }
        button(g, l + DONE_X, t + BAR_Y, AllIcons.I_CONFIRM, false, false, true, mx, my);

        barHint(mx, my, TAB_PHASES_X, SignalLang.component("traffic_signal.screen.tab.phases"));
        barHint(mx, my, TAB_LINKS_X, SignalLang.component("traffic_signal.screen.tab.links"));
        if (in(mx, my, l + TIMER_X, t + BAR_Y, 18, 18)) {
            if (aux) {
                tooltip.add(SignalLang.component("traffic_signal.screen.timer_aux"));
            } else {
                tooltip.add(SignalLang.component(be.isTimer() ? "traffic_signal.screen.timer_on" : "traffic_signal.screen.timer_off"));
                tooltip.add(SignalLang.component("traffic_signal.screen.timer_hint").withStyle(ChatFormatting.GRAY));
            }
        }
        barHint(mx, my, NEXT_X, SignalLang.component("traffic_signal.screen.next"));
        if (!target.equals(origin)) {
            barHint(mx, my, BACK_X, SignalLang.component("traffic_signal.screen.back"));
        }
        barHint(mx, my, DONE_X, SignalLang.component("traffic_signal.screen.done"));

        int statusX0 = l + NEXT_X + 22, statusX1 = l + (target.equals(origin) ? DONE_X : BACK_X) - 4;
        Component status = status(be);
        List<FormattedCharSequence> lines = font.split(status, statusX1 - statusX0);
        int sy = t + BAR_Y + (lines.size() > 1 ? 0 : 5);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            g.drawString(font, lines.get(i), statusX0, sy + i * 9, be.isPowered() ? TEXT_DARK : 0xFF9A2A20, false);
        }
    }

    private void barHint(int mx, int my, int x, Component text) {
        if (in(mx, my, left() + x, top() + BAR_Y, 18, 18)) {
            tooltip.add(text);
        }
    }

    private Component status(TrafficSignalBlockEntity be) {
        MutableComponent text = switch (be.source()) {
            case COMPUTER -> SignalLang.component("traffic_signal.goggles.computer");
            case AUXILIARY -> be.controllerPos() == null ? SignalLang.component("traffic_signal.goggles.auxiliary_alone", be.phaseIndex() + 1, be.phases().size())
                    : SignalLang.component("traffic_signal.goggles.auxiliary", be.phaseIndex() + 1, be.phases().size());
            case TIMER -> SignalLang.component("traffic_signal.goggles.timer", be.phaseIndex() + 1, be.phases().size(), be.secondsLeft());
            case REDSTONE -> SignalLang.component("traffic_signal.goggles.redstone", be.redstone(),
                    SignalLang.component("traffic_signal.lamp." + TrafficSignal.lampName(TrafficSignal.aspectFor(be.redstone()))));
        };
        if (!be.isPowered()) {
            text = SignalLang.component("traffic_signal.screen.no_power", text);
        }
        return text;
    }

    // --- input -----------------------------------------------------------------------

    private void send(int op, int index, int value) {
        PacketDistributor.sendToServer(new TrafficSignalEditPacket(origin, target, op, index, value));
    }

    private void click() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int buttonId) {
        TrafficSignalBlockEntity be = signal(target);
        if (be == null) {
            return super.mouseClicked(mx, my, buttonId);
        }
        int l = left(), t = top();
        // Bottom bar.
        if (in(mx, my, l + TAB_PHASES_X, t + BAR_Y, 18, 18)) {
            tab = 0;
            scroll = 0;
            click();
            return true;
        }
        if (in(mx, my, l + TAB_LINKS_X, t + BAR_Y, 18, 18)) {
            tab = 1;
            scroll = 0;
            click();
            return true;
        }
        if (in(mx, my, l + TIMER_X, t + BAR_Y, 18, 18) && !be.isAuxiliary()) {
            send(TrafficSignalEditPacket.TIMER, 0, be.isTimer() ? 0 : 1);
            click();
            return true;
        }
        if (in(mx, my, l + NEXT_X, t + BAR_Y, 18, 18) && !be.isAuxiliary() && !be.phases().isEmpty()) {
            send(TrafficSignalEditPacket.NEXT, 0, 0);
            click();
            return true;
        }
        if (!target.equals(origin) && in(mx, my, l + BACK_X, t + BAR_Y, 18, 18)) {
            target = origin;
            scroll = 0;
            click();
            return true;
        }
        if (in(mx, my, l + DONE_X, t + BAR_Y, 18, 18)) {
            click();
            onClose();
            return true;
        }
        if (!inList(mx, my)) {
            return super.mouseClicked(mx, my, buttonId);
        }
        return tab == 0 ? clickPhases(be, mx, my, buttonId) : clickLinks(be, mx, my);
    }

    private boolean clickPhases(TrafficSignalBlockEntity be, double mx, double my, int buttonId) {
        int l = left(), t = top();
        int off = (int) Math.round(scroll);
        List<TrafficSignalPhase> phases = be.phases();
        boolean shift = hasShiftDown();
        int y = FIRST_Y;
        for (int i = 0; i < phases.size(); i++) {
            int cx = l + CARD_X, cy = t + y - off;
            TrafficSignalPhase phase = phases.get(i);
            for (int lampIndex = 0; lampIndex < 3; lampIndex++) {
                if (in(mx, my, cx + LAMP_X0 + lampIndex * LAMP_STEP, cy + LAMP_Y, 16, 16)) {
                    TrafficSignalBlockEntity.Mode mode = buttonId == 1 ? phase.lamp(lampIndex).previous() : phase.lamp(lampIndex).next();
                    send(TrafficSignalEditPacket.LAMP, i, lampIndex * 3 + mode.ordinal());
                    click();
                    return true;
                }
            }
            if (!be.isAuxiliary()) {
                int step = shift ? 10 : 1;
                if (in(mx, my, cx + SEC_LEFT_X - 4, cy + SEC_Y, 12, 16)) {
                    send(TrafficSignalEditPacket.SECONDS, i, phase.seconds() - step);
                    click();
                    return true;
                }
                if (in(mx, my, cx + SEC_RIGHT_X - 4, cy + SEC_Y, 12, 16)) {
                    send(TrafficSignalEditPacket.SECONDS, i, phase.seconds() + step);
                    click();
                    return true;
                }
            }
            if (in(mx, my, cx + CARD_W - 14, cy + 2, 12, 12)) {
                send(TrafficSignalEditPacket.REMOVE, i, 0);
                click();
                return true;
            }
            if (phases.size() < TrafficSignalBlockEntity.MAX_PHASES && in(mx, my, cx + CARD_W - 14, cy + CARD_H - 14, 12, 12)) {
                send(TrafficSignalEditPacket.DUPLICATE, i, 0);
                click();
                return true;
            }
            if (i > 0 && in(mx, my, cx + CARD_W, cy + 8, 12, 12)) {
                send(TrafficSignalEditPacket.MOVE_UP, i, 0);
                click();
                return true;
            }
            if (i < phases.size() - 1 && in(mx, my, cx + CARD_W, cy + 22, 12, 12)) {
                send(TrafficSignalEditPacket.MOVE_DOWN, i, 0);
                click();
                return true;
            }
            if (!be.isAuxiliary() && in(mx, my, cx + 18, cy + 3, 48, 18)) {
                send(TrafficSignalEditPacket.JUMP, i, 0);
                click();
                return true;
            }
            y += CARD_H + (i + 1 < phases.size() ? GAP : 0);
        }
        if (phases.size() < TrafficSignalBlockEntity.MAX_PHASES) {
            if (!phases.isEmpty()) {
                y += 9;
            }
            if (in(mx, my, l + 43, t + y - off, 16, 16)) {
                send(TrafficSignalEditPacket.ADD, 0, 0);
                click();
                return true;
            }
        }
        return false;
    }

    private boolean clickLinks(TrafficSignalBlockEntity be, double mx, double my) {
        int l = left(), t = top();
        int off = (int) Math.round(scroll);
        int cx = l + CARD_X;
        if (in(mx, my, cx + 6, t + FIRST_Y - off + 5, CARD_W, 14)) {
            send(TrafficSignalEditPacket.AUXILIARY, 0, be.isAuxiliary() ? 0 : 1);
            click();
            return true;
        }
        List<BlockPos> listed = new ArrayList<>();
        if (!target.equals(origin)) {
            listed.add(origin);
        }
        for (BlockPos at : origin().links()) {
            if (!at.equals(target)) {
                listed.add(at);
            }
        }
        int y = FIRST_Y + 44 + 14;
        for (BlockPos at : listed) {
            int ry = t + y - off;
            if (in(mx, my, cx + CARD_W - 12, ry + 4, 18, 18) && signal(at) != null) {
                target = at;
                tab = 0;
                scroll = 0;
                click();
                return true;
            }
            y += CARD_H + 4;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        TrafficSignalBlockEntity be = signal(target);
        if (be != null && tab == 0 && !be.isAuxiliary() && inList(mx, my)) {
            // Over a card's seconds: change them.
            int l = left(), t = top();
            int off = (int) Math.round(scroll);
            int y = FIRST_Y;
            List<TrafficSignalPhase> phases = be.phases();
            for (int i = 0; i < phases.size(); i++) {
                int cx = l + CARD_X, cy = t + y - off;
                if (in(mx, my, cx + SEC_LEFT_X - 4, cy + SEC_Y, SEC_RIGHT_X - SEC_LEFT_X + 12, 16)) {
                    int step = (hasShiftDown() ? 10 : 1) * (scrollY > 0 ? 1 : -1);
                    send(TrafficSignalEditPacket.SECONDS, i, phases.get(i).seconds() + step);
                    return true;
                }
                y += CARD_H + GAP;
            }
        }
        if (inList(mx, my)) {
            scroll -= scrollY * 14;
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }
}
