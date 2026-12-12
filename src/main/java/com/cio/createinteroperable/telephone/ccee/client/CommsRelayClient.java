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
import com.cio.createinteroperable.telephone.ccee.CommsRelayBlock;
import com.cio.createinteroperable.telephone.ccee.CommsRelayBlockEntity;

/**
 * Client side of the Radio Telephone Exchange: opens its screen, and turns its two knobs
 * the way the ComputerCraft CEE Addon's Radio Modem turns its own ({@code CEERadioKnobInput},
 * read from the 1.0.0+314b2cb jar): hold right-click on a knob and scroll. The left knob is
 * the frequency knob (the band's start, 0&ndash;6000; a quick run of notches speeds up from 1
 * to 10 to 100 channels each, as on the modem), the right one the power knob (TX level
 * 0&ndash;32, one per notch). The action bar reads the value; each change goes to the server
 * as a {@link RadioTuningPacket}, and until the server's value comes back the knob shows the
 * turned value. Only touched on the client.
 */
public final class CommsRelayClient {
    public static final int FREQ = 1;
    public static final int LEVEL = 2;
    private static final int HOLD_TICKS = 20;
    private static final int RUN_GAP_TICKS = 6;

    @Nullable
    private static BlockPos grabbed;
    private static int knob;
    private static int value;
    private static int channel;
    private static int level;
    private static int width;
    private static int notches;
    private static int run;
    private static int ticksSinceScroll = RUN_GAP_TICKS + 1;
    private static boolean unsent;
    @Nullable
    private static BlockPos heldPos;
    private static int heldKnob;
    private static int heldValue;
    private static int heldTicks;

    private CommsRelayClient() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, CommsRelayClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(InputEvent.MouseScrollingEvent.class, CommsRelayClient::onScroll);
    }

    /** Opens the settings screen of the exchange at {@code pos}. */
    public static void openScreen(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof CommsRelayBlockEntity relay) {
            mc.setScreen(new CommsRelayScreen(relay));
        }
    }

    /** The value to show for {@code which} knob of the exchange at {@code pos}: the one being turned, else the synced one. */
    public static int shown(BlockPos pos, int which, int synced) {
        if (grabbed != null && grabbed.equals(pos) && knob == which) {
            return value;
        }
        if (heldPos != null && heldPos.equals(pos) && heldKnob == which && heldTicks > 0 && heldValue != synced) {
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
        int aimed = 0;
        if (mc.screen == null && mc.options.keyUse.isDown() && mc.hitResult instanceof BlockHitResult hit
                && mc.level.getBlockEntity(hit.getBlockPos()) instanceof CommsRelayBlockEntity relay
                && !mc.player.isSecondaryUseActive()) {
            CommsRelayBlock.Zone zone = CommsRelayBlock.zoneAt(relay.getBlockState(), hit.getBlockPos(), hit, mc.player.getMainHandItem());
            aimed = zone == CommsRelayBlock.Zone.FREQ_KNOB ? FREQ : zone == CommsRelayBlock.Zone.LEVEL_KNOB ? LEVEL : 0;
        }
        if (aimed == 0) {
            release(mc);
            return;
        }
        BlockPos pos = ((BlockHitResult) mc.hitResult).getBlockPos();
        if (grabbed == null || !grabbed.equals(pos) || knob != aimed) {
            release(mc);
            CommsRelayBlockEntity relay = (CommsRelayBlockEntity) mc.level.getBlockEntity(pos);
            grabbed = pos.immutable();
            knob = aimed;
            channel = shown(pos, FREQ, relay.channel());
            level = shown(pos, LEVEL, relay.txLevel());
            width = relay.bandWidth();
            value = knob == FREQ ? channel : level;
            notches = 0;
            announce(mc);
        }
        int steps = steps();
        if (steps != 0) {
            int next = knob == FREQ ? Mth.clamp(value + steps, RadioTuning.MIN_CHANNEL, RadioTuning.MAX_CHANNEL)
                    : Mth.clamp(value + steps, 0, RadioTuning.MAX_LEVEL);
            if (next != value) {
                value = next;
                unsent = true;
            }
            announce(mc);
        }
        flush(mc);
    }

    /** This tick's notches; the frequency knob speeds up within a run as the modem's does. */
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
        if (knob != FREQ) {
            return n;
        }
        return n * (run >= 12 ? 100 : run >= 4 ? 10 : 1);
    }

    private static void flush(Minecraft mc) {
        if (grabbed != null && unsent && mc.getConnection() != null) {
            int ch = knob == FREQ ? value : channel;
            int lvl = knob == LEVEL ? value : level;
            PacketDistributor.sendToServer(new RadioTuningPacket(grabbed, ch, lvl, width));
        }
        unsent = false;
    }

    private static void announce(Minecraft mc) {
        if (knob == FREQ) {
            int last = Math.min(RadioTuning.MAX_CHANNEL, value + RadioTuning.clampWidth(value, width) - 1);
            mc.player.displayClientMessage(Lang.component("comms_relay.knob.band", value, last, RadioTuning.MAX_CHANNEL), true);
        } else {
            mc.player.displayClientMessage(Lang.component("comms_relay.knob.level", value, RadioTuning.MAX_LEVEL), true);
        }
    }

    private static void release(Minecraft mc) {
        if (grabbed != null) {
            flush(mc);
            heldPos = grabbed;
            heldKnob = knob;
            heldValue = value;
            heldTicks = HOLD_TICKS;
            grabbed = null;
            knob = 0;
        }
        notches = 0;
        run = 0;
    }
}
