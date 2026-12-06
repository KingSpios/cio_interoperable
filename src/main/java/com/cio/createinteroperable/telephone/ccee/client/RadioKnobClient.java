package com.cio.createinteroperable.telephone.ccee.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.RadioTuning;
import com.cio.createinteroperable.telephone.RadioTuningPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.telephone.ccee.RadioTelephoneBlock;
import com.cio.createinteroperable.telephone.ccee.RadioTelephoneBlockEntity;

/**
 * The Radio Telephone's frequency dial works like the ComputerCraft CEE Addon's Radio
 * Modem channel knob (its {@code CEERadioKnobInput}, read from the 1.0.0+314b2cb jar):
 * hold right-click on the dial and scroll to move the band's start (its width stays);
 * a quick run of notches speeds up from 1 to 10
 * to 100 channels each, and the action bar reads "Channel N / 6000". Each change is sent
 * as a {@link RadioTuningPacket}; until the server's value comes back, the pointer and
 * visor show the turned value, so nothing snaps back. The modem's drag-to-turn is left out.
 */
public final class RadioKnobClient {
    /** Ticks a released value is still shown while the server's catches up. */
    private static final int HOLD_TICKS = 20;
    /** Notches more than this many ticks apart start a new run (back to steps of 1). */
    private static final int RUN_GAP_TICKS = 6;

    @Nullable
    private static BlockPos grabbed;
    private static int value;
    private static int level;
    private static int width;
    private static int notches;
    private static int run;
    private static int ticksSinceScroll = RUN_GAP_TICKS + 1;
    private static boolean unsent;
    @Nullable
    private static BlockPos heldPos;
    private static int heldValue;
    private static int heldTicks;

    private RadioKnobClient() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, RadioKnobClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(InputEvent.MouseScrollingEvent.class, RadioKnobClient::onScroll);
    }

    /** Whether the dial of the phone at {@code pos} is being turned (or was, a moment ago). */
    public static boolean isTurning(BlockPos pos) {
        return (grabbed != null && grabbed.equals(pos)) || (heldPos != null && heldPos.equals(pos) && heldTicks > 0);
    }

    /** The channel to show for the phone at {@code pos}: the one being turned, else the synced one. */
    public static int shown(BlockPos pos, int synced) {
        if (grabbed != null && grabbed.equals(pos)) {
            return value;
        }
        if (heldPos != null && heldPos.equals(pos) && heldTicks > 0 && heldValue != synced) {
            return heldValue;
        }
        return synced;
    }

    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (grabbed != null && event.getScrollDeltaY() != 0) {
            notches += (int) Math.signum(event.getScrollDeltaY());
            event.setCanceled(true); // not the hotbar
        }
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (heldTicks > 0 && --heldTicks == 0) {
            heldPos = null;
        }
        if (mc.level == null || mc.player == null) {
            release(mc);
            return;
        }
        boolean aiming = mc.screen == null && mc.options.keyUse.isDown()
                && mc.hitResult instanceof BlockHitResult hit
                && mc.level.getBlockEntity(hit.getBlockPos()) instanceof RadioTelephoneBlockEntity phone
                && !mc.player.isSecondaryUseActive()
                && RadioTelephoneBlock.zoneAt(phone.getBlockState(), hit.getBlockPos(), hit, mc.player.getMainHandItem())
                        == RadioTelephoneBlock.Zone.FREQ_DIAL;
        if (!aiming) {
            release(mc);
            return;
        }
        BlockPos pos = ((BlockHitResult) mc.hitResult).getBlockPos();
        if (grabbed == null || !grabbed.equals(pos)) {
            release(mc);
            RadioTelephoneBlockEntity phone = (RadioTelephoneBlockEntity) mc.level.getBlockEntity(pos);
            grabbed = pos.immutable();
            value = shown(pos, phone.channel());
            level = phone.txLevel();
            width = phone.bandWidth();
            notches = 0;
            announce(mc);
        }
        int steps = steps();
        if (steps != 0) {
            int next = Mth.clamp(value + steps, RadioTuning.MIN_CHANNEL, RadioTuning.MAX_CHANNEL);
            if (next != value) {
                value = next;
                unsent = true;
            }
            announce(mc);
        }
        flush(mc);
    }

    /** This tick's scroll notches, sped up within a run as the modem's knob does. */
    private static int steps() {
        int n = notches;
        notches = 0;
        if (n == 0) {
            if (++ticksSinceScroll > RUN_GAP_TICKS) {
                run = 0;
            }
            return 0;
        }
        ticksSinceScroll = 0;
        run += Math.abs(n);
        return n * (run >= 12 ? 100 : run >= 4 ? 10 : 1);
    }

    private static void flush(Minecraft mc) {
        if (grabbed != null && unsent && mc.getConnection() != null) {
            PacketDistributor.sendToServer(new RadioTuningPacket(grabbed, value, level, width));
        }
        unsent = false;
    }

    private static void announce(Minecraft mc) {
        mc.player.displayClientMessage(Lang.component("telephone.radio.knob", value, RadioTuning.MAX_CHANNEL), true);
    }

    private static void release(Minecraft mc) {
        if (grabbed != null) {
            flush(mc);
            heldPos = grabbed;
            heldValue = value;
            heldTicks = HOLD_TICKS;
            grabbed = null;
        }
        notches = 0;
        run = 0;
    }
}
