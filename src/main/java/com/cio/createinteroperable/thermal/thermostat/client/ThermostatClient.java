package com.cio.createinteroperable.thermal.thermostat.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;
import com.cio.createinteroperable.thermal.thermostat.ThermostatBlock;
import com.cio.createinteroperable.thermal.thermostat.ThermostatBlockEntity;
import com.cio.createinteroperable.thermal.thermostat.ThermostatDial;
import com.cio.createinteroperable.thermal.thermostat.ThermostatSettingsPacket;

/**
 * Client side of the Thermostat: opens its panel, and turns its knob the way the Radio Telephone Exchange's and
 * the Radio Modem's knobs turn: hold right-click on the knob and scroll. One notch is half a degree C (one degree in
 * Fahrenheit); a quick run of notches speeds up to five at a time. The target pointer and the knob follow at once,
 * the action bar reads the value, and the change goes to the server ({@link ThermostatSettingsPacket}) each tick it
 * changes; until the server's value comes back the turned value is shown.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID, value = Dist.CLIENT)
public final class ThermostatClient {
    private static final int HOLD_TICKS = 20;
    private static final int RUN_GAP_TICKS = 6;

    @Nullable
    private static BlockPos grabbed;
    private static float value;
    private static int notches;
    private static int run;
    private static int ticksSinceScroll = RUN_GAP_TICKS + 1;
    private static boolean unsent;
    @Nullable
    private static BlockPos heldPos;
    private static float heldValue;
    private static int heldTicks;

    private ThermostatClient() {
    }

    /** Opens the panel of the thermostat at {@code pos}. */
    public static void openScreen(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof ThermostatBlockEntity) {
            mc.setScreen(new ThermostatScreen(pos));
        }
    }

    /** The set temperature to show for the thermostat at {@code pos}: the one being turned, else the synced one. */
    public static float shownSetpoint(BlockPos pos, float synced) {
        if (grabbed != null && grabbed.equals(pos)) {
            return value;
        }
        if (heldPos != null && heldPos.equals(pos) && heldTicks > 0 && Math.abs(heldValue - synced) > 1e-3f) {
            return heldValue;
        }
        return synced;
    }

    @SubscribeEvent
    static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (grabbed != null && event.getScrollDeltaY() != 0) {
            notches += (int) Math.signum(event.getScrollDeltaY());
            event.setCanceled(true); // not the hotbar
        }
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (heldTicks > 0 && --heldTicks == 0) {
            heldPos = null;
        }
        if (mc.level == null || mc.player == null) {
            release(mc);
            return;
        }
        BlockPos aimed = null;
        ThermostatBlockEntity thermostat = null;
        if (mc.screen == null && mc.options.keyUse.isDown() && mc.hitResult instanceof BlockHitResult hit
                && mc.level.getBlockEntity(hit.getBlockPos()) instanceof ThermostatBlockEntity be
                && !be.isThermometer()
                && !mc.player.isSecondaryUseActive()
                && ThermostatBlock.zoneAt(be.getBlockState(), hit.getBlockPos(), hit, mc.player.getMainHandItem()) == ThermostatBlock.Zone.KNOB) {
            aimed = hit.getBlockPos();
            thermostat = be;
        }
        if (aimed == null) {
            release(mc);
            return;
        }
        if (grabbed == null || !grabbed.equals(aimed)) {
            release(mc);
            // Read the starting value before grabbing: shownSetpoint treats the pos it's given as already grabbed,
            // so asking it after assigning `grabbed` would just echo back `value`'s stale leftover content.
            float start = shownSetpoint(aimed, thermostat.getSetpointC());
            grabbed = aimed.immutable();
            value = start;
            notches = 0;
            announce(mc, thermostat);
        }
        int steps = steps();
        if (steps != 0) {
            float step = thermostat.isFahrenheit() ? 5f / 9f : 0.5f;
            float next = Mth.clamp(value + steps * step, ThermostatDial.MIN_SET_C, ThermostatDial.MAX_SET_C);
            if (thermostat.isFahrenheit()) {
                // Land on whole degrees F.
                next = AirconMotorUnit.toCelsius(Math.round(AirconMotorUnit.toFahrenheit(next)));
            }
            if (next != value) {
                value = next;
                unsent = true;
            }
            announce(mc, thermostat);
        }
        flush(mc, thermostat);
    }

    /** This tick's notches, speeding up within a quick run. */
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
        return n * (run >= 10 ? 5 : 1);
    }

    private static void flush(Minecraft mc, @Nullable ThermostatBlockEntity thermostat) {
        if (grabbed != null && unsent && thermostat != null && mc.getConnection() != null) {
            PacketDistributor.sendToServer(new ThermostatSettingsPacket(grabbed, thermostat.isOn(), value, thermostat.isFahrenheit()));
        }
        unsent = false;
    }

    private static void announce(Minecraft mc, ThermostatBlockEntity thermostat) {
        mc.player.displayClientMessage(Lang.component("thermostat.knob",
                ThermostatDial.format(value, thermostat.isFahrenheit()),
                ThermostatDial.format(thermostat.actualC(), thermostat.isFahrenheit())), true);
    }

    private static void release(Minecraft mc) {
        if (grabbed != null) {
            if (unsent && mc.level != null && mc.level.getBlockEntity(grabbed) instanceof ThermostatBlockEntity t) {
                flush(mc, t);
            }
            heldPos = grabbed;
            heldValue = value;
            heldTicks = HOLD_TICKS;
            grabbed = null;
        }
        notches = 0;
        run = 0;
    }
}
