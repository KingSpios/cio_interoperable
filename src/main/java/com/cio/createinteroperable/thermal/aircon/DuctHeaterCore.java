package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.CIOProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import com.cio.createinteroperable.thermal.ThermalTooltip;

/**
 * A Duct Heater's shared state, held by both the Power Grid and the Electro Energetics block entity (which only supply
 * the voltage on its own pins and draw its own load). No Power Grid or Electro Energetics type appears here.
 *
 * <h3>What it is</h3>
 * Auxiliary resistive heat on an HVAC unit's supply duct: COP 1 ({@link HeatPump#RESISTIVE_WATTS_PER_HU} W per HU/t),
 * {@link #RATED_WATTS} at most, whatever the weather. Placed against any pipe of an HVAC unit's supply network (or a
 * venter on it), it is found by that unit's lead motor ({@link AirconNetwork}), which switches it in while heating
 * when the heat pump alone cannot keep up, while it defrosts, or when the line has no Reversing Valves at all.
 *
 * <h3>Feed</h3>
 * <ul>
 *   <li><b>Fed by the motor</b> (its pins left unwired): the motor powers it through the duct circuit and bills it
 *   on its own load, but only as many heaters as keep the motor's supply current under
 *   {@link AirconMotorUnit#FEED_LIMIT_AMPS}; the rest wait ("motor at its limit").</li>
 *   <li><b>Independent</b> (a live line on its own pins): it draws its heat from those pins; the motor only tells it
 *   how hard to work. Works between {@link #MIN_VOLTS} and {@link #MAX_VOLTS}.</li>
 * </ul>
 */
public final class DuctHeaterCore {
    /** One heater's element, W (constant-power control, so its heat does not depend on the voltage). */
    public static final int RATED_WATTS = 5000;
    /** Its heat flat out, HU/t. */
    public static final float RATED_HU = (float) (RATED_WATTS / HeatPump.RESISTIVE_WATTS_PER_HU);
    /** Its own feed works in this range. */
    public static final float MIN_VOLTS = 100f, MAX_VOLTS = 3300f;
    /** Below this the own pins count as unwired (and the motor feeds it). */
    public static final float LIVE_VOLTS = 20f;
    /** A motor's claim lasts this long without renewal. */
    public static final int CLAIM_TICKS = 60;

    /** How it is fed, as the goggles and the motor panel read it. */
    public enum Feed {
        /** No HVAC unit has found it. */
        NONE,
        /** The motor feeds and bills it. */
        MOTOR,
        /** It would be fed by the motor, but the motor is at its current limit. */
        MOTOR_LIMIT,
        /** Its own pins feed it. */
        OWN,
        /** Its own pins are live but outside {@link #MIN_VOLTS}..{@link #MAX_VOLTS}. */
        OWN_WRONG_VOLTAGE;

        public static Feed of(int ordinal) {
            Feed[] all = values();
            return all[Math.max(0, Math.min(all.length - 1, ordinal))];
        }
    }

    private final BlockEntity owner;
    @Nullable
    private BlockPos motorPos;
    private long claimUntil;
    private float duty;
    private Feed feed = Feed.NONE;
    private float ownVolts;
    /** Synced for the client's goggles. */
    private boolean claimed;

    public DuctHeaterCore(BlockEntity owner) {
        this.owner = owner;
    }

    // --- the motor's side ---

    /** A lead motor found this heater on its supply pipes. True if it is (now) that motor's. */
    public boolean claim(BlockPos motor, long now) {
        if (motorPos != null && now <= claimUntil && !motorPos.equals(motor)) {
            return false;
        }
        motorPos = motor.immutable();
        claimUntil = now + CLAIM_TICKS;
        return true;
    }

    /** Whether its own pins carry a live line (then it is independent of the motor). */
    public boolean ownLineLive() {
        return ownVolts >= LIVE_VOLTS;
    }

    /** Independent, and its own line is in range: it can heat right now. */
    public boolean ownFeedUsable() {
        return ownVolts >= MIN_VOLTS && ownVolts <= MAX_VOLTS;
    }

    /** The motor's order: how hard to work (0..1) and how it is fed. */
    public void command(BlockPos motor, float duty, Feed feed, long now) {
        if (motorPos == null || !motorPos.equals(motor)) {
            return;
        }
        this.duty = Math.max(0f, Math.min(1f, duty));
        this.feed = feed;
        this.claimUntil = Math.max(claimUntil, now + CLAIM_TICKS);
    }

    // --- its own side ---

    /** One server tick, with the voltage sensed on its own pins. */
    public void serverTick(ServerLevel level, BlockPos pos, float sensedVolts) {
        ownVolts = sensedVolts;
        long now = level.getGameTime();
        if (motorPos != null && now > claimUntil) {
            motorPos = null;
            duty = 0f;
            feed = Feed.NONE;
        }
        claimed = motorPos != null;
        boolean hot = heating();
        BlockState state = owner.getBlockState();
        if (state.hasProperty(CIOProperties.AIRCON_HOT) && state.getValue(CIOProperties.AIRCON_HOT) != hot) {
            level.setBlock(pos, state.setValue(CIOProperties.AIRCON_HOT, hot), 3);
        }
    }

    /** Glowing: switched in, and fed one way or the other. */
    public boolean heating() {
        return duty > 0.01f && (feed == Feed.MOTOR || (feed == Feed.OWN && ownFeedUsable()));
    }

    /** What it draws on its OWN pins right now, W (0 when the motor feeds it). */
    public float ownWatts() {
        return feed == Feed.OWN && ownFeedUsable() ? duty * RATED_WATTS : 0f;
    }

    /** Whether the own-pin load should be connected at all. */
    public boolean drawsOwnPower() {
        return ownWatts() > 1f;
    }

    /** The own-pin load resistance for {@link #ownWatts()} at the sensed voltage. */
    public float ownResistance() {
        float v = Math.max(MIN_VOLTS, ownVolts);
        return v * v / Math.max(1f, ownWatts());
    }

    public float getDuty() {
        return duty;
    }

    public Feed getFeed() {
        return feed;
    }

    public float getOwnVolts() {
        return ownVolts;
    }

    // --- goggles ---

    @Nullable
    private MutableComponent leadTitle() {
        Level level = owner.getLevel();
        if (motorPos == null || level == null || !level.isLoaded(motorPos)) {
            return null;
        }
        return level.getBlockEntity(motorPos) instanceof AirconMotorBottomInfo info ? info.unit().title() : null;
    }

    public void addTooltip(List<Component> tooltip, boolean sneaking) {
        ThermalTooltip.title(tooltip, "aircon.duct_heater.title");
        if (!claimed || motorPos == null) {
            ThermalTooltip.problem(tooltip, "thermal.tip.duct_heater.loose");
            if (ownLineLive()) {
                ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermal.tip.duct_heater.own_volts", Math.round(ownVolts));
            }
            return;
        }
        MutableComponent unit = leadTitle();
        if (unit != null) {
            ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermal.tip.part_of", unit.getString());
        }
        switch (feed) {
            case MOTOR -> ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermal.tip.duct_heater.fed_motor");
            case MOTOR_LIMIT -> ThermalTooltip.problem(tooltip, "thermal.tip.duct_heater.motor_limit");
            case OWN -> ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermal.tip.duct_heater.fed_own", Math.round(ownVolts));
            case OWN_WRONG_VOLTAGE -> ThermalTooltip.problem(tooltip, "thermal.tip.duct_heater.own_wrong",
                    Math.round(ownVolts), Math.round(MIN_VOLTS), Math.round(MAX_VOLTS));
            default -> {
            }
        }
        if (heating()) {
            ThermalTooltip.line(tooltip, ThermalTooltip.WARM, "thermal.tip.duct_heater.heating",
                    Math.round(duty * 100), Math.round(duty * RATED_WATTS / 100f) / 10f);
        } else {
            ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermal.tip.duct_heater.idle");
        }
        if (sneaking) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.duct_heater.explain", RATED_WATTS / 1000);
        } else {
            tooltip.add(Component.literal("    ").append(com.cio.createinteroperable.Lang.component("tooltip.hold_sneak")
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY)));
        }
    }

    // --- NBT ---

    public void write(CompoundTag tag) {
        if (motorPos != null) {
            tag.put("Motor", NbtUtils.writeBlockPos(motorPos));
        }
        tag.putLong("ClaimUntil", claimUntil);
        tag.putFloat("Duty", duty);
        tag.putByte("Feed", (byte) feed.ordinal());
        tag.putFloat("OwnVolts", ownVolts);
        tag.putBoolean("Claimed", claimed);
    }

    public void read(CompoundTag tag) {
        motorPos = NbtUtils.readBlockPos(tag, "Motor").orElse(null);
        claimUntil = tag.getLong("ClaimUntil");
        duty = tag.getFloat("Duty");
        feed = Feed.of(tag.getByte("Feed"));
        ownVolts = tag.getFloat("OwnVolts");
        claimed = tag.getBoolean("Claimed");
    }
}
