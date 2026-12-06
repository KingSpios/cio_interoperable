package com.cio.createinteroperable.radio.bling.ccee.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.radio.receiver.ReceiverSettings;
import com.cio.createinteroperable.telephone.RadioTuning;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingBlock;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingBlockEntity;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingTunePacket;

/**
 * The Bling Radio's knobs, worked like the ComputerCraft CEE Addon's Radio Modem knob (as the
 * Radio Telephone's dial, {@code RadioKnobClient}): hold right-click on the frequency or volume
 * knob and scroll. The frequency speeds up within a quick run of notches from 1 to 10 to 100
 * channels a notch and reads "Channel N / 6000" on the action bar; the volume moves one step a
 * notch (0-10). A click on the middle knob switches the radio on or off (once per press). Each
 * change goes to the server as a {@link RadioBlingTunePacket}; until its value comes back the knobs
 * and needle show the turned one, so nothing snaps back.
 */
public final class RadioBlingKnobClient {
    private static final int HOLD_TICKS = 20;
    private static final int RUN_GAP_TICKS = 6;

    @Nullable
    private static BlockPos grabbed;
    private static RadioBlingBlock.Zone grabbedZone = RadioBlingBlock.Zone.NONE;
    private static int channel;
    private static int volume;
    private static boolean on;
    private static int notches;
    private static int run;
    private static int ticksSinceScroll = RUN_GAP_TICKS + 1;
    private static boolean unsent;
    private static boolean useWasDown;
    @Nullable
    private static BlockPos heldPos;
    private static int heldChannel;
    private static int heldVolume;
    private static boolean heldOn;
    private static int heldTicks;

    private RadioBlingKnobClient() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, RadioBlingKnobClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(InputEvent.MouseScrollingEvent.class, RadioBlingKnobClient::onScroll);
    }

    private static boolean showsTurned(BlockPos pos) {
        return heldPos != null && heldPos.equals(pos) && heldTicks > 0;
    }

    private static boolean grabbing(BlockPos pos) {
        return grabbed != null && grabbed.equals(pos);
    }

    /** The channel to show for the radio at {@code pos}: the one being turned, else the synced one. */
    static int channel(RadioBlingBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        return grabbing(pos) ? channel : showsTurned(pos) ? heldChannel : be.channel();
    }

    static int volume(RadioBlingBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        return grabbing(pos) ? volume : showsTurned(pos) ? heldVolume : be.volume();
    }

    static boolean on(RadioBlingBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        return grabbing(pos) ? on : showsTurned(pos) ? heldOn : be.isOn();
    }

    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (grabbed != null && grabbedZone != RadioBlingBlock.Zone.POWER && event.getScrollDeltaY() != 0) {
            notches += (int) Math.signum(event.getScrollDeltaY());
            event.setCanceled(true); // not the hotbar
        }
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (heldTicks > 0 && --heldTicks == 0) {
            heldPos = null;
        }
        boolean useDown = mc.options.keyUse.isDown();
        boolean pressed = useDown && !useWasDown;
        useWasDown = useDown;
        if (mc.level == null || mc.player == null) {
            release(mc);
            return;
        }
        RadioBlingBlock.Zone zone = RadioBlingBlock.Zone.NONE;
        RadioBlingBlockEntity radio = null;
        if (mc.screen == null && useDown && !mc.player.isSecondaryUseActive() && mc.hitResult instanceof BlockHitResult hit
                && mc.level.getBlockEntity(hit.getBlockPos()) instanceof RadioBlingBlockEntity be) {
            zone = RadioBlingBlock.zoneAt(be.getBlockState(), hit.getBlockPos(), hit, mc.player.getMainHandItem());
            radio = be;
        }
        if (zone == RadioBlingBlock.Zone.NONE) {
            release(mc);
            return;
        }
        BlockPos pos = radio.getBlockPos();
        if (!grabbing(pos) || grabbedZone != zone) {
            release(mc);
            grabbed = pos.immutable();
            grabbedZone = zone;
            channel = channel(radio);
            volume = volume(radio);
            on = on(radio);
            notches = 0;
            if (zone != RadioBlingBlock.Zone.POWER) {
                announce(mc);
            }
        }
        if (zone == RadioBlingBlock.Zone.POWER) {
            if (pressed) {
                on = !on;
                unsent = true;
                mc.player.displayClientMessage(Lang.component(on ? "radio_bling.on" : "radio_bling.off"), true);
            }
        } else {
            int steps = steps(zone);
            if (steps != 0) {
                if (zone == RadioBlingBlock.Zone.FREQUENCY) {
                    int next = Mth.clamp(channel + steps, RadioTuning.MIN_CHANNEL, RadioTuning.MAX_CHANNEL);
                    unsent |= next != channel;
                    channel = next;
                } else {
                    int next = Mth.clamp(volume + steps, 0, ReceiverSettings.MAX_VOLUME);
                    unsent |= next != volume;
                    volume = next;
                }
                announce(mc);
            }
        }
        flush(mc);
    }

    /** This tick's scroll notches; the frequency speeds up within a run as the modem's knob does. */
    private static int steps(RadioBlingBlock.Zone zone) {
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
        if (zone != RadioBlingBlock.Zone.FREQUENCY) {
            return n;
        }
        return n * (run >= 12 ? 100 : run >= 4 ? 10 : 1);
    }

    private static void flush(Minecraft mc) {
        if (grabbed != null && unsent && mc.getConnection() != null) {
            PacketDistributor.sendToServer(new RadioBlingTunePacket(grabbed, channel, volume, on));
        }
        unsent = false;
    }

    private static void announce(Minecraft mc) {
        if (grabbedZone == RadioBlingBlock.Zone.FREQUENCY) {
            mc.player.displayClientMessage(Lang.component("telephone.radio.knob", channel, RadioTuning.MAX_CHANNEL), true);
        } else if (grabbedZone == RadioBlingBlock.Zone.VOLUME) {
            mc.player.displayClientMessage(Lang.component("radio_bling.volume", volume, ReceiverSettings.MAX_VOLUME), true);
        }
    }

    private static void release(Minecraft mc) {
        if (grabbed != null) {
            flush(mc);
            heldPos = grabbed;
            heldChannel = channel;
            heldVolume = volume;
            heldOn = on;
            heldTicks = HOLD_TICKS;
            grabbed = null;
            grabbedZone = RadioBlingBlock.Zone.NONE;
        }
        notches = 0;
        run = 0;
    }
}
