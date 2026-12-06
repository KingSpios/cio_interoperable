package com.cio.createinteroperable.inverter.cee.client;

import com.cio.createinteroperable.Lang;
import com.george_vi.electroenergetics.content.ElectricHumSoundInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.inverter.cee.CeeStyleInverterBlock;
import com.cio.createinteroperable.inverter.cee.InverterBlock;
import com.cio.createinteroperable.inverter.cee.InverterBlockEntity;
import com.cio.createinteroperable.inverter.cee.InverterBlockKind;
import com.cio.createinteroperable.inverter.cee.InverterDevice;
import com.cio.createinteroperable.inverter.cee.InverterSettingsPacket;

/**
 * Client side of the DC to AC Inverter: opens its panel, turns its frequency knob (hold
 * right-click on the west knob and scroll, 1 Hz a notch, speeding up to 5 Hz in a quick run,
 * as the Radio Telephone Exchange's knobs do), and plays CEE's own electric hum while it
 * runs. The hum's pitch follows the frequency (a transformer hums at twice its line
 * frequency, so a faster inverter hums higher) and its volume the load. Only touched on the
 * client.
 */
public final class InverterClient {
    private static final int HOLD_TICKS = 20;
    private static final int RUN_GAP_TICKS = 6;

    @Nullable
    private static BlockPos grabbed;
    private static double value;
    private static int notches;
    private static int run;
    private static int ticksSinceScroll = RUN_GAP_TICKS + 1;
    private static boolean unsent;
    @Nullable
    private static BlockPos heldPos;
    private static double heldValue;
    private static int heldTicks;

    private InverterClient() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, InverterClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(InputEvent.MouseScrollingEvent.class, InverterClient::onScroll);
    }

    /** Opens the panel of the inverter at {@code pos}. */
    public static void openScreen(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof InverterBlockEntity inverter) {
            // The CEE Inverter has its own panel; the CIO Inverter keeps the rusty box.
            mc.setScreen(inverter.getBlockState().getBlock() instanceof CeeStyleInverterBlock
                    ? new CeeInverterScreen(inverter) : new InverterScreen(inverter));
        }
    }

    /** The frequency to show for the inverter at {@code pos}: the one being turned, else the synced one. */
    static double shownHz(BlockPos pos, double synced) {
        if (grabbed != null && grabbed.equals(pos)) {
            return value;
        }
        if (heldPos != null && heldPos.equals(pos) && heldTicks > 0 && heldValue != synced) {
            return heldValue;
        }
        return synced;
    }

    /** Every client tick of an inverter's block entity: knob easing and the hum. */
    public static void tick(InverterBlockEntity be) {
        be.animate(InverterBlockEntity.knobDegrees(shownHz(be.getBlockPos(), be.frequency())));
        if (!be.isRunning()) {
            return;
        }
        double load = Mth.clamp(be.acWatts() / be.maxPower(), 0.0, 1.2);
        float volume = (float) (0.04 + 0.22 * load);
        float pitch = (float) Mth.clamp(be.runningHz() / InverterDevice.DEFAULT_HZ, 0.5, 2.0);
        if (!(be.soundInstance instanceof ElectricHumSoundInstance sound) || sound.isStopped()) {
            ElectricHumSoundInstance sound = new ElectricHumSoundInstance(be.getBlockPos());
            sound.setPitch(pitch);
            be.soundInstance = sound;
            Minecraft.getInstance().getSoundManager().play(sound);
        } else {
            sound.setVolume(volume);
            sound.setPitch(pitch);
            sound.keepAlive();
        }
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
        boolean aimed = mc.screen == null && mc.options.keyUse.isDown() && mc.hitResult instanceof BlockHitResult hit
                && mc.level.getBlockEntity(hit.getBlockPos()) instanceof InverterBlockEntity inverter
                && !mc.player.isSecondaryUseActive()
                && InverterBlockKind.zoneOf(inverter.getBlockState(), hit.getBlockPos(), hit, mc.player.getMainHandItem())
                == InverterBlock.Zone.FREQ_KNOB;
        if (!aimed) {
            release(mc);
            return;
        }
        BlockPos pos = ((BlockHitResult) mc.hitResult).getBlockPos();
        if (((InverterBlockEntity) mc.level.getBlockEntity(pos)).isFrequencyLocked()) {
            // Following a grid: the frequency is the grid's. Say so instead of turning.
            release(mc);
            notches = 0;
            InverterBlockEntity inverter = (InverterBlockEntity) mc.level.getBlockEntity(pos);
            mc.player.displayClientMessage(Lang.component("inverter.knob.locked",
                    String.format("%.1f", inverter.runningHz())), true);
            return;
        }
        if (grabbed == null || !grabbed.equals(pos)) {
            release(mc);
            InverterBlockEntity inverter = (InverterBlockEntity) mc.level.getBlockEntity(pos);
            grabbed = pos.immutable();
            value = shownHz(pos, inverter.frequency());
            notches = 0;
            announce(mc);
        }
        int steps = steps();
        if (steps != 0) {
            double next = InverterBlockEntity.clampHz(Math.round(value) + steps);
            if (next != value) {
                value = next;
                unsent = true;
            }
            announce(mc);
        }
        flush(mc);
    }

    /** This tick's notches, faster within a quick run. */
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
        return n * (run >= 6 ? 5 : 1);
    }

    private static void flush(Minecraft mc) {
        if (grabbed != null && unsent && mc.getConnection() != null) {
            PacketDistributor.sendToServer(InverterSettingsPacket.frequency(grabbed, value));
        }
        unsent = false;
    }

    private static void announce(Minecraft mc) {
        mc.player.displayClientMessage(Lang.component("inverter.knob.frequency", String.format("%.1f", value)), true);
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
