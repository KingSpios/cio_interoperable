package com.cio.createinteroperable.radio.client;

import com.cio.createinteroperable.radio.receiver.RadioReceiverTunePacket;
import com.cio.createinteroperable.radio.receiver.ReceiverSettings;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.letsdo.BeachpartyRadio;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A radio receiver's tuning screen ({@code radio.receiver.ReceiverBlocks}), drawn as the front of Let's Do
 * Beachparty's radio in chunky pixels (art pixels 2x2, {@code textures/gui/radio_receiver.png}):
 * a frequency window, the speaker grille with the station's label on a strip across its top,
 * a volume knob, a tuning knob and a band rocker.
 *
 * <p>Band = the hundreds of the channel (00-60), tuning = the channel within the band
 * (00-99); the window reads {@code BAND.CH}. Knobs: drag round, or scroll; the rocker, or
 * scrolling on the window, steps the band. Changes go to the server as they happen.</p>
 *
 * <p>The label strip shows the name of the station heard on the channel (its call sign, or a
 * radio phone's label), read live from the block ({@link BeachpartyRadio.Display}); the
 * window keeps the frequency.</p>
 */
public class RadioReceiverScreen extends Screen {
    private static final ResourceLocation TEXTURE = CreateInteroperable.rl("textures/gui/radio_receiver.png");
    private static final int TEX_W = 512, TEX_H = 256;
    private static final int PANEL_W = 280, PANEL_H = 172;
    /** Art pixels are 2x2. */
    private static final int S = 2;
    private static final int MAX_BAND = 60;

    /** Knob centres and the band buttons, in art pixels (as the art script draws them). */
    private static final int VOL_X = 100, VOL_Y = 29, TUNE_X = 100, TUNE_Y = 61, KNOB_R = 9;
    private static final int BAND_X = 118, BAND_UP_Y = 53, BAND_DOWN_Y = 63, BUTTON_W = 10, BUTTON_H = 8;
    private static final int LCD_X0 = 8, LCD_Y0 = 18, LCD_X1 = 75, LCD_Y1 = 39;
    /** The station label strip, across the top of the grille. */
    private static final int STRIP_X0 = 8, STRIP_Y0 = 49, STRIP_X1 = 75, STRIP_Y1 = 56;
    /** The label scrolls one character this often (ticks) when too long, with this gap between loops. */
    private static final int SCROLL_TICKS = 4;
    private static final String SCROLL_GAP = "   ";
    /** The knobs sweep 270 degrees, from 135 left of up to 135 right. */
    private static final float SWEEP = 270f;

    private static final int LIT = 0xFFFFB347;
    private static final int LCD = 0xFF1F1812;
    private static final int FRAME = 0xFF6D3421;
    private static final int UNLIT = 0xFF3A2A1E;
    private static final int DIM = 0xFFB07A3A;
    private static final int LABEL = 0xFF5A2A18;
    private static final int POINTER = 0xFF6D3421;
    private static final int POINTER_LIGHT = 0xFFFDF55F;

    private final BlockPos pos;
    private int band;
    private int tuning;
    private int volume;
    private boolean dirty;
    /** Whether the radio has power: from the server when the screen opened, then from the block's {@code on} state. */
    private boolean powered;
    /** Ticks since the volume was last changed here (the block's state catches up after). */
    private int sinceVolumeChange = 100;
    /** Screen ticks, for scrolling the label. */
    private int ticks;
    /** The knob being dragged: 1 volume, 2 tuning, 0 none. */
    private int dragging;
    /** Ticks left of a band button's pressed look: positive up, negative down. */
    private int pressed;

    public static void open(BlockPos pos, int channel, int volume, boolean powered) {
        Minecraft.getInstance().setScreen(new RadioReceiverScreen(pos, channel, volume, powered));
    }

    private RadioReceiverScreen(BlockPos pos, int channel, int volume, boolean powered) {
        super(Lang.component("radio_receiver.title"));
        this.pos = pos;
        this.band = channel / 100;
        this.tuning = channel % 100;
        this.volume = volume;
        this.powered = powered;
    }

    private int channel() {
        return Math.min(6000, band * 100 + tuning);
    }

    private int left() {
        return (width - PANEL_W) / 2;
    }

    private int top() {
        return (height - PANEL_H) / 2;
    }

    /** Screen x/y of an art pixel. */
    private int sx(double artX) {
        return left() + (int) Math.round(artX * S);
    }

    private int sy(double artY) {
        return top() + (int) Math.round(artY * S);
    }

    // --- drawing --------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blit(TEXTURE, left(), top(), 0, 0, PANEL_W, PANEL_H, TEX_W, TEX_H);
    }

    /** No world blur: the radio stays in view (user rule for CIO screens). */
    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        drawWindow(graphics);
        drawStation(graphics);
        drawPointer(graphics, VOL_X, VOL_Y, volume / (float) ReceiverSettings.MAX_VOLUME);
        drawPointer(graphics, TUNE_X, TUNE_Y, tuning / 99f);
        if (pressed != 0) {
            int y = pressed > 0 ? BAND_UP_Y : BAND_DOWN_Y;
            int u = pressed > 0 ? 0 : 12 * S;
            graphics.blit(TEXTURE, sx(BAND_X), sy(y), u, (86 + 2) * S, BUTTON_W * S, BUTTON_H * S, TEX_W, TEX_H);
        }
        label(graphics, "radio_receiver.volume", VOL_X, VOL_Y + KNOB_R + 2);
        label(graphics, "radio_receiver.tuning", TUNE_X, TUNE_Y + KNOB_R + 2);
        label(graphics, "radio_receiver.band", BAND_X + BUTTON_W / 2.0, BAND_DOWN_Y + BUTTON_H + 3);

        Component tip = null;
        if (overKnob(mouseX, mouseY, VOL_X, VOL_Y)) {
            tip = Lang.component("radio_receiver.volume_tooltip", volume);
        } else if (overKnob(mouseX, mouseY, TUNE_X, TUNE_Y)) {
            tip = Lang.component("radio_receiver.tuning_tooltip");
        } else if (overBand(mouseX, mouseY) != 0 || overWindow(mouseX, mouseY)) {
            tip = Lang.component("radio_receiver.band_tooltip");
        } else if (overStrip(mouseX, mouseY)) {
            tip = Lang.component("radio_receiver.station_tooltip");
        }
        if (tip != null && dragging == 0) {
            graphics.renderTooltip(font, List.of(tip.getVisualOrderText()), mouseX, mouseY);
        }
    }

    /** The frequency, big, over its unlit segments; the band/channel and reception, small. */
    private void drawWindow(GuiGraphics graphics) {
        boolean on = volume > 0 && powered;
        String frequency = String.format("%02d.%02d", band, tuning);
        graphics.pose().pushPose();
        graphics.pose().translate(sx(LCD_X0 + 4), sy(LCD_Y0 + 2), 0);
        graphics.pose().scale(2f, 2f, 1f);
        graphics.drawString(font, "88.88", 0, 0, UNLIT, false);
        if (on) {
            graphics.drawString(font, frequency, 0, 0, LIT, false);
        }
        graphics.pose().popPose();

        int y = sy(LCD_Y1 - 6);
        if (on) {
            graphics.drawString(font, Lang.component("radio_receiver.channel", channel()), sx(LCD_X0 + 4), y, DIM, false);
            Component status = Lang.component(searching() ? "radio_receiver.no_signal" : "radio_receiver.on_air");
            graphics.drawString(font, status, sx(LCD_X1 - 3) - font.width(status), y, searching() ? DIM : LIT, false);
        } else {
            Component off = Lang.component(volume > 0 ? "radio_receiver.no_power" : "radio_receiver.off");
            graphics.drawString(font, off, sx(LCD_X1 - 3) - font.width(off), y, UNLIT, false);
        }
    }

    /** The station label strip: the name of the station heard, lit while the radio is on; scrolls when long. */
    private void drawStation(GuiGraphics graphics) {
        graphics.fill(sx(STRIP_X0), sy(STRIP_Y0), sx(STRIP_X1 + 1), sy(STRIP_Y1 + 1), FRAME);
        graphics.fill(sx(STRIP_X0 + 1), sy(STRIP_Y0 + 1), sx(STRIP_X1), sy(STRIP_Y1), LCD);
        if (volume <= 0 || !powered) {
            return;
        }
        String station = station();
        int x = sx(STRIP_X0 + 3), y = sy(STRIP_Y0) + (sy(STRIP_Y1 + 1) - sy(STRIP_Y0) - font.lineHeight) / 2 + 1;
        if (station.isEmpty()) {
            graphics.drawString(font, Lang.component("radio_receiver.no_station"), x, y, DIM, false);
            return;
        }
        int fits = sx(STRIP_X1 - 2) - x;
        String shown = station;
        if (font.width(station) > fits) {
            String loop = station + SCROLL_GAP;
            int start = (ticks / SCROLL_TICKS) % loop.length();
            shown = font.plainSubstrByWidth(loop.substring(start) + loop, fits);
        }
        graphics.drawString(font, shown, x, y, LIT, false);
    }

    /** The label of the station the radio hears, from the block ({@code ""} when none). */
    private String station() {
        if (minecraft == null || minecraft.level == null) {
            return "";
        }
        return minecraft.level.getBlockEntity(pos) instanceof BeachpartyRadio.Display display ? display.cio$radioStation() : "";
    }

    /** The knob's pointer at {@code fraction} of its sweep: a notch of whole art pixels, lit along one side. */
    private void drawPointer(GuiGraphics graphics, int cx, int cy, float fraction) {
        double angle = Math.toRadians(-SWEEP / 2 + SWEEP * Math.max(0f, Math.min(1f, fraction)));
        double sin = Math.sin(angle), cos = Math.cos(angle);
        for (double r = 2.0; r <= 6.0; r += 0.5) {
            int ax = (int) Math.floor(cx + sin * r), ay = (int) Math.floor(cy - cos * r);
            graphics.fill(sx(ax), sy(ay), sx(ax) + S, sy(ay) + S, POINTER);
        }
        int tipX = (int) Math.floor(cx + sin * 6.5), tipY = (int) Math.floor(cy - cos * 6.5);
        graphics.fill(sx(tipX), sy(tipY), sx(tipX) + S, sy(tipY) + S, POINTER_LIGHT);
    }

    private void label(GuiGraphics graphics, String key, double artX, double artY) {
        Component text = Lang.component(key);
        graphics.drawString(font, text, sx(artX) - font.width(text) / 2, sy(artY), LABEL, false);
    }

    /** The block's own {@code searching} state: nothing heard on the channel. */
    private boolean searching() {
        return blockFlag("searching", true);
    }

    /** A boolean property of the radio block by name; {@code otherwise} when it has none. */
    private boolean blockFlag(String name, boolean otherwise) {
        if (minecraft == null || minecraft.level == null) {
            return otherwise;
        }
        BlockState state = minecraft.level.getBlockState(pos);
        Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property instanceof BooleanProperty bool ? state.getValue(bool) : otherwise;
    }

    // --- input ------------------------------------------------------------------------

    private boolean overKnob(double mouseX, double mouseY, int cx, int cy) {
        double dx = (mouseX - sx(cx)) / S, dy = (mouseY - sy(cy)) / S;
        return dx * dx + dy * dy <= KNOB_R * KNOB_R;
    }

    /** 1 over the band's up button, -1 over its down button, 0 elsewhere. */
    private int overBand(double mouseX, double mouseY) {
        if (mouseX < sx(BAND_X) || mouseX >= sx(BAND_X + BUTTON_W)) {
            return 0;
        }
        if (mouseY >= sy(BAND_UP_Y) && mouseY < sy(BAND_UP_Y + BUTTON_H)) {
            return 1;
        }
        return mouseY >= sy(BAND_DOWN_Y) && mouseY < sy(BAND_DOWN_Y + BUTTON_H) ? -1 : 0;
    }

    private boolean overStrip(double mouseX, double mouseY) {
        return mouseX >= sx(STRIP_X0) && mouseX < sx(STRIP_X1 + 1) && mouseY >= sy(STRIP_Y0) && mouseY < sy(STRIP_Y1 + 1);
    }

    private boolean overWindow(double mouseX, double mouseY) {
        return mouseX >= sx(LCD_X0) && mouseX < sx(LCD_X1 + 1) && mouseY >= sy(LCD_Y0) && mouseY < sy(LCD_Y1 + 1);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (overKnob(mouseX, mouseY, VOL_X, VOL_Y)) {
                dragging = 1;
                turnTo(mouseX, mouseY);
                return true;
            }
            if (overKnob(mouseX, mouseY, TUNE_X, TUNE_Y)) {
                dragging = 2;
                playSound(sound("beachparty", "radio_tune"), 0.25f);
                turnTo(mouseX, mouseY);
                return true;
            }
            int step = overBand(mouseX, mouseY);
            if (step != 0) {
                stepBand(step);
                pressed = step * 4;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging != 0) {
            turnTo(mouseX, mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = 0;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int step = (int) Math.signum(scrollY);
        if (step == 0) {
            return false;
        }
        if (overKnob(mouseX, mouseY, VOL_X, VOL_Y)) {
            setVolume(volume + step);
        } else if (overKnob(mouseX, mouseY, TUNE_X, TUNE_Y)) {
            setTuning(tuning + step);
        } else if (overBand(mouseX, mouseY) != 0 || overWindow(mouseX, mouseY)) {
            stepBand(step);
        } else {
            return false;
        }
        return true;
    }

    /** Points the dragged knob at the mouse, within its sweep. */
    private void turnTo(double mouseX, double mouseY) {
        int cx = dragging == 1 ? VOL_X : TUNE_X, cy = dragging == 1 ? VOL_Y : TUNE_Y;
        double dx = mouseX - sx(cx), dy = mouseY - sy(cy);
        if (dx * dx + dy * dy < 9) {
            return; // the centre has no direction
        }
        double degrees = Math.toDegrees(Math.atan2(dx, -dy));
        double fraction = Math.max(0, Math.min(1, (degrees + SWEEP / 2) / SWEEP));
        if (dragging == 1) {
            setVolume((int) Math.round(fraction * ReceiverSettings.MAX_VOLUME));
        } else {
            setTuning((int) Math.round(fraction * 99));
        }
    }

    private void setVolume(int value) {
        int clamped = Math.max(0, Math.min(ReceiverSettings.MAX_VOLUME, value));
        if (clamped != volume) {
            if ((volume == 0) != (clamped == 0)) {
                playSound(sound("beachparty", "radio_click"), 0.6f);
            }
            volume = clamped;
            dirty = true;
            sinceVolumeChange = 0;
        }
    }

    private void setTuning(int value) {
        int clamped = Math.max(0, Math.min(band == MAX_BAND ? 0 : 99, value));
        if (clamped != tuning) {
            tuning = clamped;
            dirty = true;
        }
    }

    private void stepBand(int step) {
        int next = Math.max(0, Math.min(MAX_BAND, band + step));
        if (next != band) {
            band = next;
            if (band == MAX_BAND) {
                tuning = 0; // channel 6000 is the last
            }
            dirty = true;
            playSound(sound("beachparty", "radio_click"), 0.4f);
        }
    }

    @Nullable
    private static SoundEvent sound(String namespace, String path) {
        return BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.fromNamespaceAndPath(namespace, path));
    }

    private void playSound(@Nullable SoundEvent sound, float volume) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound != null ? sound : SoundEvents.UI_BUTTON_CLICK.value(),
                    1f, volume));
        }
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
        if (pressed != 0) {
            pressed -= Integer.signum(pressed);
        }
        // With the volume up, the block is on exactly while it has power (once the server caught up).
        if (++sinceVolumeChange > 10 && volume > 0) {
            powered = blockFlag("on", powered);
        }
        if (dirty) {
            send();
        }
    }

    private void send() {
        dirty = false;
        PacketDistributor.sendToServer(new RadioReceiverTunePacket(pos, channel(), volume));
    }

    @Override
    public void removed() {
        if (dirty) {
            send();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
