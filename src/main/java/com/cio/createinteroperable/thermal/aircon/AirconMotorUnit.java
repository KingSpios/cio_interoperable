package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.CIOFluids;
import com.cio.createinteroperable.CIOProperties;
import com.cio.createinteroperable.CIOParticles;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.thermal.climate.ClimateBalance;
import com.cio.createinteroperable.thermal.climate.ClimateRoom;
import com.cio.createinteroperable.thermal.climate.RoomClimates;
import com.cio.createinteroperable.thermal.coldsweat.ColdSweatWorldTemp;
import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.IAirCurrentSource;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.cio.createinteroperable.thermal.TemperatureMods;
import com.cio.createinteroperable.thermal.ThermalTooltip;
import com.cio.createinteroperable.thermal.climate.RoomDemand;
import com.cio.createinteroperable.thermal.aircon.client.AirconFanClient;

/**
 * Everything the Aircon Motor does that is not wiring, shared by the Power Grid and the Electro Energetics block
 * entity (which each hold one and only supply the electrical side: the sensed terminal voltage in, the load out).
 * No Power Grid or Electro Energetics type appears here.
 *
 * <h3>The line</h3>
 * A motor works on its own, and lines up with more motors and with Reversing Valves (block id {@code aircon_intake},
 * once the Heating Inverter; {@link AirconLine}): the lead motor runs the whole line, every motor is one compressor
 * of up to {@link HeatPump#NAMEPLATE_WATTS}, and the valves let the line run its refrigerant backwards, so the same
 * compressors HEAT (a heat pump) instead of only cooling. A follower ({@link #isLinked()}) does nothing itself and
 * draws nothing.
 *
 * <h3>Heat pump physics ({@link HeatPump})</h3>
 * No fixed limits: the COP and the output follow the outdoor air at the motor's fan face. Heating gets dearer and
 * weaker the colder it is outside, cooling the hotter; below about 6 C the outdoor coil frosts and the unit stops
 * heating for a defrost now and then. The outdoor unit needs outside air: with its fan face blocked or inside a room
 * the compressors cannot work ({@link Condition#OUTDOOR_INSIDE}).
 *
 * <h3>Duct Heaters ({@link DuctHeaterCore})</h3>
 * Resistive auxiliary heat (COP 1) on the supply pipes, found by the climate walk. Switched in while heating when the
 * heat pump alone cannot keep up, while it defrosts, or always when the line has no valves; the panel can forbid
 * them. Heaters with unwired pins are fed (and billed) by this motor, as many as keep its supply current under
 * {@link #FEED_LIMIT_AMPS}; heaters wired to a live line feed themselves.
 *
 * <h3>Air</h3>
 * The line has a SUPPLY port and a RETURN port (its two ends; the panel picks which end supplies, the motor's tab
 * shows it). Nothing is wired to a fluid by name: while cooling the supply carries cold air and the return brings the
 * rooms' warm air back (vented as white heat, a little water condenses on the bottom face); while heating the supply
 * carries hot air from the inverters and the return brings cool air back, flushed out of the fan face. When the line
 * switches between the two it first PURGES for a few seconds: it makes nothing and keeps pumping, so the old air in
 * the supply pipes is blown out through the venters before the new air follows. A port only gives air while the
 * pipe on it holds no other fluid ({@link PipeContents}), and the line refuses to run while its supply pipes also
 * reach its return port ({@link Condition#PIPES_JOINED}).
 *
 * <h3>Settings (programmed on {@link AirconMotorScreen})</h3>
 * Power; mode AUTO (a thermostat that cools, and heats when the line can), COOL (flat out) or HEAT (flat out: valves
 * or duct heaters needed); the set temperature (-40 to 25 C); the supply voltage the motors are built for (120 / 240 /
 * 480 V; 1 kV from Premium, 3 kV for Commercial); which end supplies; duct heaters allowed or not.
 *
 * <h3>Power</h3>
 * The compressors draw {@code HU x 100 W / COP} (at least {@link #MIN_WATTS} while running, at most the nameplate per
 * motor), the fans {@link #VENT_WATTS} per motor while heating, purging or ventilating, 40 W standby; plus the duct
 * heaters this motor feeds.
 *
 * <h3>Wrong voltage</h3>
 * The motor is built for the voltage picked on the screen. Over 124 % of it, it smokes and, over 133 %, fails fast;
 * under 75 % of it (with a live line) it stalls and overheats slowly. Smoke comes first, then {@link #stress} fills
 * and the motor destroys itself (cosmetic, no damage).
 */
public final class AirconMotorUnit {
    /** The thermostat's range, degrees C. */
    public static final int MIN_SETPOINT_C = -40, MAX_SETPOINT_C = 25, DEFAULT_SETPOINT_C = 20;
    /** Per motor: the least a running compressor draws, its nameplate, standby. */
    public static final int MIN_WATTS = 400, MAX_WATTS = HeatPump.NAMEPLATE_WATTS, STANDBY_WATTS = 40;
    public static final int[] VOLTS = {120, 240, 480, 1000, 3000};
    /** The fan alone, per motor: while ventilating, purging and heating. */
    public static final int VENT_WATTS = 150;
    /** A compressor running the defrost cycle, per motor. */
    private static final int DEFROST_WATTS = 1000;
    /**
     * The motor feeds only as many duct heaters as keep its supply current (its own nameplate plus the heaters) under
     * this, at its rated voltage: below the 134 A at which a standard CEE wire starts to overheat.
     */
    public static final float FEED_LIMIT_AMPS = 125f;
    /** How often the outdoor unit checks that its fan face sees outside air, ticks. */
    private static final int OUTDOOR_CHECK_TICKS = 400;

    private static final float OVER_SMOKE = 1.24f, OVER_FAST = 1.33f, UNDER_STALL = 0.75f;
    /** Stress per tick: fast overvoltage (5 s), slow overvoltage (30 s), stalled by low voltage (60 s); recovery (20 s). */
    private static final float STRESS_FAST = 1f / 100, STRESS_OVER = 1f / 600, STRESS_UNDER = 1f / 1200, STRESS_RECOVER = 1f / 400;
    /** A line below this is treated as dead rather than "too low". */
    private static final float DEAD_LINE_VOLTS = 20f;

    private static final int RETURN_AIR_PER_WATER = 4;
    private static final int GAS_TANK_MB = 250, WATER_TANK_MB = 250;
    /** The supply side holds a tick of a full Commercial line (4 x 160 HU/t) and some: what it makes is never capped here. */
    private static final int SUPPLY_TANK_MB = 1000;
    private static final int RETURN_GRACE_TICKS = 40;
    private static final float EFFICIENCY_SMOOTHING = 0.08f;
    /** How fast the output follows what control wants, per tick (about 2.5 s to settle). */
    /** The compressors follow a new call within about a second (the room controller allows for it: RoomDemand#ACTUATOR_LAG_TICKS). */
    private static final float HU_SMOOTHING = 0.05f;
    private static final int CLIMATE_SCAN_INTERVAL = 20, CLIMATE_SCAN_CHUNK_RADIUS = 2;
    /** AUTO stops once the room is within this of the setting. */
    private static final float AUTO_DEADBAND_C = 0.5f;
    /** The room counts as "colder outside" (the check lamp blinks) once it is this far below the setting. */
    private static final float COLDER_OUTSIDE_MARGIN_C = 1.0f;
    /** Purge between cooling and heating, ticks: the old air is blown out of the supply pipes first. */
    /** The blow-out before a reversal (about 2 s); the pipes are wiped when it ends ({@link AirconPurge}). */
    public static final int PURGE_TICKS = 45;
    /** The motors' fan: Create's air current at this speed while purging, and on tiers 3 and 4 at full load. */
    public static final float FAN_RPM = 32f;
    /** The slowest a working tier 3 / 4 motor's fan turns. */
    private static final float FAN_MIN_RPM = 8f;
    /** The supply port refused for this long because its pipes hold something else: purge again. */
    private static final int BLOCKED_REPURGE_TICKS = 100;
    /** And not more often than this. */
    private static final int REPURGE_COOLDOWN_TICKS = 600;
    private static final int AIR_CURRENT_REBUILD_INTERVAL = 8, ENTITY_SEARCH_INTERVAL = 5;
    /** AUTO waits at least this long after a change of direction before it turns round again, ticks. */
    /**
     * AUTO's season: the network's need to hold the setting, in degrees (+ = the rooms would sit colder than the setting
     * without help). Leaving no season needs a quarter degree; turning a season round needs a full degree, held for a
     * minute, so a room that overshoots never flips the whole system.
     */
    private static final float SEASON_ENTER_C = 0.25f, SEASON_SWITCH_C = 1.0f;
    private static final int SEASON_HOLD_TICKS = 1200;
    /** A follower with no lead for this long leads itself again. */
    private static final int ORPHAN_TICKS = 100;

    /** Steam outlets puff up to 8 particles every 4 ticks (2 a tick); the motor's smoke is capped 80 % below that. */
    private static final double STEAM_FULL_PARTICLES_PER_TICK = 2.0;
    private static final double SMOKE_MAX_PARTICLES_PER_TICK = STEAM_FULL_PARTICLES_PER_TICK * 0.2;
    private static final double SMOKE_RISE_SPEED = 0.012;

    /** What the panel asks for. */
    public enum Mode {
        AUTO, COOL, HEAT;

        public String lcdKey() {
            return switch (this) {
                case AUTO -> "aircon.mode.auto";
                case COOL -> "aircon.mode.max";
                case HEAT -> "aircon.mode.heat";
            };
        }

        public static Mode of(int ordinal) {
            Mode[] all = values();
            return all[Mth.clamp(ordinal, 0, all.length - 1)];
        }
    }

    /** Which way the line is working right now. */
    public enum Air {
        NONE, COOL, HEAT
    }

    private final BlockEntity owner;
    private final AirconPortLink link;

    /** The conditioned air waiting to leave through the supply port: cold air or hot air, whichever the line makes. */
    private final FluidTank supplyTank = new FluidTank(SUPPLY_TANK_MB) {
        @Override
        public boolean isFluidValid(FluidStack stack) {
            return PipeContents.isAir(stack.getFluid());
        }
    };
    /** Air come back through the return port, of either kind; vented every tick. */
    private final FluidTank returnTank = new FluidTank(GAS_TANK_MB) {
        @Override
        public boolean isFluidValid(FluidStack stack) {
            return PipeContents.isAir(stack.getFluid());
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            int filled = super.fill(resource, action);
            if (filled > 0 && action.execute() && owner.getLevel() != null) {
                lastReturnTick = owner.getLevel().getGameTime();
            }
            return filled;
        }
    };
    private final FluidTank waterTank = new FluidTank(WATER_TANK_MB) {
        @Override
        public boolean isFluidValid(FluidStack stack) {
            return stack.getFluid() == Fluids.WATER;
        }
    };
    private long lastReturnTick = Long.MIN_VALUE / 2;

    /** The supply port as Create sees it: gives the supply air (never into a pipe holding another fluid), takes nothing. */
    private final IFluidHandler supplyOut = new IFluidHandler() {
        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return supplyTank.getFluid();
        }

        @Override
        public int getTankCapacity(int tank) {
            return supplyTank.getCapacity();
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return purgeTicks > 0 && PipeContents.isAir(stack.getFluid());
        }

        /** Purging, the supply port is a draining point: it takes back whatever air stands in its pipes and lets it out. */
        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (purgeTicks <= 0 || resource.isEmpty() || !PipeContents.isAir(resource.getFluid())) {
                return 0;
            }
            if (action.execute()) {
                drainedCarry += resource.getAmount();
            }
            return resource.getAmount();
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            if (supplyTank.isEmpty() || !PipeContents.same(resource.getFluid(), supplyTank.getFluid().getFluid())) {
                return FluidStack.EMPTY;
            }
            return drain(resource.getAmount(), action);
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            if (supplyTank.isEmpty() || purgeTicks > 0 || !mayGiveSupply()) {
                return FluidStack.EMPTY;
            }
            return supplyTank.drain(maxDrain, action);
        }
    };
    /** The return port: takes air of either kind back, gives nothing. */
    private final IFluidHandler returnIn = new IFluidHandler() {
        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return returnTank.getFluid();
        }

        @Override
        public int getTankCapacity(int tank) {
            return returnTank.getCapacity();
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return returnTank.isFluidValid(stack);
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return returnTank.fill(resource, action);
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return FluidStack.EMPTY;
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            return FluidStack.EMPTY;
        }
    };

    // --- programmed settings (saved) ---
    private boolean on = false;
    private Mode mode = Mode.AUTO;
    /** Kept in degrees C as a float, so a whole-degree step in Fahrenheit survives the round trip. */
    private float setpointC = DEFAULT_SETPOINT_C;
    /** Show temperatures in Fahrenheit on this unit's panel and goggles (the setting itself stays in C). */
    private boolean fahrenheit = false;
    /** False until the set temperature has been chosen (by the player, or the default picked on the first tick). */
    private boolean setpointChosen = false;
    private int voltageIndex = 0;
    /** The supply leaves through the line's east end (model frame) instead of its west end. */
    private boolean supplyEast = false;
    /** Duct heaters may be switched in (the panel's DUCT HEATERS OFF / ON). */
    private boolean auxEnabled = true;
    /**
     * TURBO (the panel): in AUTO, the rooms' plans close in on the setting four times faster ({@link RoomDemand#gain}):
     * flat out while the rooms are far off, easing in just in time to land on the setting, never past it. Without it
     * the plans take about a minute's time constant for the last degrees, gentler on power.
     */
    private boolean turbo;
    /** Venters running flat out for TURBO right now (synced for the panel). */
    private int boostingVenters;
    /** The venters the supply pipes reach and the face each takes its air through, from the last climate walk (lead). */
    private List<AirconNetwork.Feed> directFeeds = List.of();

    // --- heat pump state (lead; synced) ---
    /** The outdoor air at the fan face, C (NaN before the first reading). */
    private float outdoorC = Float.NaN;
    /** The biome's wetness at the motor, 0..1: how fast the outdoor coil frosts. */
    private float humidity = 0.5f;
    /** The outdoor coil's frost, 0..1; at 1 a defrost starts. */
    private float frost;
    private int defrostTicks;
    /** The fan face is blocked or inside a room: the compressors cannot work. */
    private boolean outdoorBlocked;
    private long outdoorCheckTick = Long.MIN_VALUE / 2;
    /** What the heat pump and the duct heaters make right now, HU/t (before the voltage efficiency). */
    private float pumpHU, auxHU;
    /** The duct heaters' share of time, 0..1. */
    private float auxDuty;

    // --- duct heaters (lead: from the climate walk; counts synced) ---
    private final java.util.LinkedHashMap<BlockPos, DuctHeaterCore.Feed> heaterFeeds = new java.util.LinkedHashMap<>();
    /** Fed by this motor and within its current limit / over it / independent and usable / independent, wrong volts. */
    private int heatersFed, heatersLimited, heatersOwn, heatersOwnBad;

    // --- running state (saved so the screen and goggles agree on both sides) ---
    private Air air = Air.NONE;
    /** The air kind the supply pipes were last filled with: true = hot. Decides when a purge is needed. */
    private boolean supplyHot = false;
    private int purgeTicks;
    /** Air taken back through the supply port while purging, waiting to puff out of the fan face. */
    private int drainedCarry;
    /** Ticks the supply port has been refused by pipes holding something else. */
    private int supplyBlockedTicks;
    private long lastRepurgeTick = Long.MIN_VALUE / 2;
    // --- the fan (every motor of the unit; synced) ---
    /** This motor's share of the unit's work, 0..1 (0 = this motor idles): drives its exhaust and its sound. */
    private float drive;
    /** This motor's Create air current speed, RPM (purge: all motors; working: tiers 3 and 4). */
    private float fanSpeed;
    @Nullable
    private AirCurrent airCurrent;
    private int airCurrentCooldown, entitySearchCooldown;
    private long directionChangedTick = Long.MIN_VALUE / 2;
    /** The output the line is producing, HU/t (cooling or heating, by {@link #air}), smoothed toward what control wants. */
    private float appliedHU = 0f;
    /** Heating: the share of time the elements are switched in, 0..1. */
    private float duty = 0f;
    /** AUTO wants more than the line can give. */
    private boolean atLimit = false, struggling = false;
    private float voltage = 0f;
    private float efficiency = 0f;
    private float smoothedPerformance = 0f;
    private float smoothedLoad = 0f;
    private float stress = 0f;
    private float insideC = Float.NaN, outsideC = Float.NaN;
    private boolean venterFound = false;
    /** The room's temperature without this line's own output, degrees C, or NaN before the first reading. */
    private float naturalC = Float.NaN;
    /** AUTO's figures summed over every fed room: what holds them at the setting and what is wanted now, HU/t. */
    private float coolHoldHU = Float.NaN, coolWantHU = 0f, heatHoldHU = Float.NaN, heatWantHU = 0f;
    /** The network's hold need in degrees (see {@link #SEASON_ENTER_C}); NaN without a measured room. */
    private float seasonC = Float.NaN;
    /** AUTO's direction for now (saved), and a turn waiting out {@link #SEASON_HOLD_TICKS}. */
    private Air season = Air.NONE, seasonPending = Air.NONE;
    private long seasonPendingSince;
    /** Until this game time a turn of season needs no hold: someone just changed the setting (it is no drift). */
    private long seasonReleaseUntil = Long.MIN_VALUE / 2;
    /** What control asks for this tick: the kind of air and how much, HU/t (synced; see {@link #isCallingFor}). */
    private Air wantAir = Air.NONE;
    private float wantHUNow = 0f;
    private boolean ventilating;
    private int fedVenterCount, fedRoomCount;
    /** The supply pipes also reach a return port. */
    private boolean pipesJoined;
    /** Other units sharing this unit's supply pipes (synced). */
    private int sharedWith;
    /** In AUTO with other units on the same pipes: the pilot unit's direction to follow; null when this one pilots. */
    @Nullable
    private Air pilotAir;
    private Condition condition = Condition.OFF;

    // --- the line (lead: measured; synced) ---
    private int motors = 1, inverters = 0;
    @Nullable
    private BlockPos supplyPortPos, returnPortPos;
    @Nullable
    private Direction supplySide, returnSide;
    private long lineScanTick = Long.MIN_VALUE / 2;
    private boolean lineDirty = true;
    private long orphanSince = -1;

    private double smokeCarry = 0, flushCarry = 0;
    private long climateScanTick = Long.MIN_VALUE / 2;
    private final AirconBladeSpin bladeSpin = new AirconBladeSpin();
    /** The line is its own Create pump on plain Create pipes: supply pushed out, return pulled in. */
    private final VirtualPump supplyPump = new VirtualPump(false);
    /** Purging: the supply port pulls the old air back instead of pushing. */
    private final VirtualPump supplyDrain = new VirtualPump(true);
    private final VirtualPump returnPump = new VirtualPump(true);
    @Nullable
    private BlockPos pumpedSupplyPos, pumpedReturnPos;
    @Nullable
    private Direction pumpedSupplySide, pumpedReturnSide;

    public AirconMotorUnit(BlockEntity owner, int defaultVoltageIndex) {
        this.owner = owner;
        this.link = new AirconPortLink(owner);
        this.voltageIndex = Mth.clamp(defaultVoltageIndex, 0, VOLTS.length - 1);
    }

    // --- settings ---

    public boolean isOn() {
        return on;
    }

    /** This motor's place in its line (its ports, its lead). */
    public AirconPortLink link() {
        return link;
    }

    /** A follower in a line: powered and run by the lead. */
    public boolean isLinked() {
        BlockState state = owner.getBlockState();
        return state.hasProperty(CIOProperties.AIRCON_LINKED) && state.getValue(CIOProperties.AIRCON_LINKED);
    }

    /** Whether this motor is part of an assembled line (with inverters or more motors). */
    public boolean assembled() {
        BlockState state = owner.getBlockState();
        return state.hasProperty(CIOProperties.AIRCON_ASSEMBLED) && state.getValue(CIOProperties.AIRCON_ASSEMBLED);
    }

    /** Switched on, and the lead of its line (a follower never runs by itself). */
    public boolean active() {
        return on && !isLinked();
    }

    /** Whether the electrical side should draw anything at all. */
    public boolean drawsPower() {
        return active() && !voltageLocked();
    }

    /** Duct heaters allowed (the panel). */
    public boolean isAuxEnabled() {
        return auxEnabled;
    }

    /** The block entity that holds this unit. */
    public BlockEntity owner() {
        return owner;
    }

    /** TURBO is on (the panel): flat out until the rooms reach the setting. */
    public boolean isTurbo() {
        return turbo;
    }

    /**
     * Server side: TURBO from the zone's Thermostat ({@link ThermostatBlockEntity#applyTurbo}); the same switch as the
     * panel's, so both screens show it. Saved and sent to the panel at once.
     */
    public void setTurbo(boolean turbo) {
        if (this.turbo == turbo) {
            return;
        }
        this.turbo = turbo;
        climateScanTick = Long.MIN_VALUE / 2; // tell the venters at once
        owner.setChanged();
        if (owner instanceof com.simibubi.create.foundation.blockEntity.SmartBlockEntity smart) {
            smart.sendData();
        }
    }

    /** How many of its venters TURBO has wide open right now (0 = every room is at the setting, or TURBO is off). */
    public int boostingVenters() {
        return boostingVenters;
    }

    /** The highest supply voltage this tier is built for: 480 V, 1 kV from Premium, 3 kV for Commercial. */
    public static int maxVoltageIndex(int tier) {
        return tier >= 4 ? 4 : tier == 3 ? 3 : 2;
    }

    /** The voltage picked on the panel needs a higher tier than the line is now: it will not run. */
    public boolean voltageLocked() {
        return voltageIndex > maxVoltageIndex(tier());
    }

    public Mode getMode() {
        return mode;
    }

    public boolean isAuto() {
        return mode == Mode.AUTO;
    }

    /** The thermostat's set temperature, degrees C. */
    public float getSetpointC() {
        return setpointC;
    }

    public boolean isFahrenheit() {
        return fahrenheit;
    }

    public boolean isSupplyEast() {
        return supplyEast;
    }

    public static float toFahrenheit(float c) {
        return c * 9f / 5f + 32f;
    }

    public static float toCelsius(float f) {
        return (f - 32f) * 5f / 9f;
    }

    /** A temperature for display in this unit's chosen scale, whole or one decimal, with its symbol. */
    public static String formatTemp(float c, boolean fahrenheit, boolean decimal) {
        float v = fahrenheit ? toFahrenheit(c) : c;
        return (decimal ? String.format("%.1f", v) : String.valueOf(Math.round(v))) + (fahrenheit ? "°F" : "°C");
    }

    /** A temperature DIFFERENCE for display (a 1 C step is 1.8 F). */
    public static String formatDelta(float c, boolean fahrenheit) {
        return String.format("%.1f", fahrenheit ? c * 1.8f : c) + (fahrenheit ? "°F" : "°C");
    }

    public int getVoltageIndex() {
        return voltageIndex;
    }

    public float ratedVolts() {
        return VOLTS[voltageIndex];
    }

    /** Until when a Thermostat drives this unit (server); and the flag as synced to the screen and goggles. */
    private long thermostatUntil;
    private boolean thermostatControlled;
    /** While a Thermostat drives the unit, the panel's own settings wait here and come back when it lets go (saved). */
    private boolean overridden;
    private boolean panelOn, panelSetpointChosen;
    private Mode panelMode = Mode.AUTO;
    private float panelSetpointC = DEFAULT_SETPOINT_C;

    /**
     * A Thermostat in a room this line serves takes it over: switched on or off with the thermostat, always AUTO, and
     * the thermostat's set temperature. Renewed every second while the thermostat runs; the panel shows THERMOSTAT.
     */
    public void thermostatControl(boolean on, float setpointC, long until) {
        if (!overridden || this.on != on || Math.abs(this.setpointC - setpointC) > 0.01f) {
            settingChanged();
        }
        if (!overridden) {
            panelOn = this.on;
            panelMode = this.mode;
            panelSetpointC = this.setpointC;
            panelSetpointChosen = this.setpointChosen;
            overridden = true;
        }
        this.on = on;
        this.mode = Mode.AUTO;
        this.setpointC = setpointC;
        this.setpointChosen = true;
        this.thermostatUntil = until;
        if (!on) {
            appliedHU = 0f;
        }
    }

    /** Whether a Thermostat drives this unit right now (both sides). */
    public boolean isThermostatControlled() {
        Level level = owner.getLevel();
        if (level != null && !level.isClientSide) {
            return level.getGameTime() < thermostatUntil;
        }
        return thermostatControlled;
    }

    /** The old five-setting form (computers): {@code auto} false keeps HEAT if the panel was on HEAT, else COOL. */
    public void apply(boolean on, boolean auto, float setpointC, int voltageIndex, boolean fahrenheit) {
        Mode next = auto ? Mode.AUTO : (mode == Mode.HEAT ? Mode.HEAT : Mode.COOL);
        apply(on, next, setpointC, voltageIndex, fahrenheit, supplyEast);
    }

    /** The six-setting form (computers): the duct heater switch stays as it is. */
    public void apply(boolean on, Mode mode, float setpointC, int voltageIndex, boolean fahrenheit, boolean supplyEast) {
        apply(on, mode, setpointC, voltageIndex, fahrenheit, supplyEast, auxEnabled, turbo);
    }

    /** Server side: applies what the screen sent, clamped. */
    public void apply(boolean on, Mode mode, float setpointC, int voltageIndex, boolean fahrenheit, boolean supplyEast, boolean auxEnabled) {
        apply(on, mode, setpointC, voltageIndex, fahrenheit, supplyEast, auxEnabled, turbo);
    }

    /** Server side: applies what the screen sent, TURBO included, clamped. */
    public void apply(boolean on, Mode mode, float setpointC, int voltageIndex, boolean fahrenheit, boolean supplyEast,
                      boolean auxEnabled, boolean turbo) {
        if (this.turbo != turbo) {
            this.turbo = turbo;
            climateScanTick = Long.MIN_VALUE / 2; // tell the venters at once
        }
        this.auxEnabled = auxEnabled;
        this.fahrenheit = fahrenheit;
        this.voltageIndex = Mth.clamp(voltageIndex, 0, VOLTS.length - 1);
        if (this.supplyEast != supplyEast) {
            this.supplyEast = supplyEast;
            lineDirty = true;
            // The ports swap ends: what stands in the old supply pipes is the wrong air now.
            purgeTicks = Math.max(purgeTicks, air == Air.NONE ? 0 : PURGE_TICKS);
        }
        float set = Float.isFinite(setpointC) ? Mth.clamp(setpointC, MIN_SETPOINT_C, MAX_SETPOINT_C) : DEFAULT_SETPOINT_C;
        if (overridden) {
            panelOn = on;
            panelMode = mode;
            panelSetpointC = set;
            panelSetpointChosen = true;
            return;
        }
        if (this.on != on || this.mode != mode || Math.abs(this.setpointC - set) > 0.01f) {
            settingChanged();
        }
        this.on = on;
        this.mode = mode;
        this.setpointC = set;
        this.setpointChosen = true;
        if (!on) {
            appliedHU = 0f;
        }
    }

    /**
     * Someone changed what the unit should do: read its rooms on the next tick instead of up to a second later, and let
     * AUTO turn round at once if the new setting asks for the other kind of air (the hold only guards against drift).
     */
    private void settingChanged() {
        climateScanTick = Long.MIN_VALUE / 2;
        Level level = owner.getLevel();
        if (level != null) {
            seasonReleaseUntil = level.getGameTime() + 40;
        }
    }

    private void releaseThermostat() {
        settingChanged();
        overridden = false;
        on = panelOn;
        mode = panelMode;
        setpointC = panelSetpointC;
        setpointChosen = panelSetpointChosen;
        if (!on) {
            appliedHU = 0f;
        }
    }

    // --- the line ---

    public int motorCount() {
        return motors;
    }

    /** Reversing Valves in the line (the method keeps its old name for computers and the thermostat). */
    public int inverterCount() {
        return inverters;
    }

    public int valveCount() {
        return inverters;
    }

    /**
     * 0 = a plain air conditioner (no valve: cooling only), then by {@code min(motors, valves)} (the layers of a
     * stack): 1 Basic, 2 Domestic, 3 Premium, 4 Commercial HVAC unit.
     */
    public int tier() {
        return inverters <= 0 ? 0 : Mth.clamp(Math.min(motors, inverters), 1, AirconLine.MAX_INVERTERS);
    }

    public static final String[] TIER_KEYS = {"aircon.tier.ac", "aircon.tier.basic", "aircon.tier.domestic",
            "aircon.tier.premium", "aircon.tier.commercial"};

    /** The casing finish for {@code tier}: white up to Domestic, industrial grey for Premium, dark grey for Commercial. */
    public static int finishFor(int tier) {
        return tier >= 4 ? 2 : tier == 3 ? 1 : 0;
    }

    /** "Domestic HVAC Unit (2/2)", "Air Conditioner", "Air Conditioner (x3)". */
    public MutableComponent title() {
        MutableComponent name = Lang.component(TIER_KEYS[tier()]);
        if (inverters > 0) {
            return name.append(" (" + motors + "/" + inverters + ")");
        }
        return motors > 1 ? name.append(" (x" + motors + ")") : name;
    }

    // --- derived numbers ---

    /** The outdoor air the physics uses, C (the rating point until the first reading). */
    public float outdoorC() {
        return Float.isNaN(outdoorC) ? (float) HeatPump.HEAT_RATING_C : outdoorC;
    }

    /** The compressors can work: outside air at the fan face, and a voltage this tier is built for. */
    private boolean compressorsFree() {
        return !outdoorBlocked && !voltageLocked();
    }

    public double copHeating() {
        return HeatPump.copHeating(tier(), outdoorC());
    }

    public double copCooling() {
        return HeatPump.copCooling(tier(), outdoorC());
    }

    /** The most cooling the line gives right now, HU/t. */
    public float maxHU() {
        return compressorsFree() ? (float) (motors * HeatPump.coolCapacityPerMotor(tier(), outdoorC())) : 0f;
    }

    /** One motor's output at its rating point (the plate). */
    public static float maxHUPerMotor() {
        return HeatPump.RATED_HU_PER_MOTOR;
    }

    /** The heat pump's heating right now, HU/t (0 without valves, while defrosting, or with the fans boxed in). */
    public float pumpHeatHU() {
        return defrostTicks > 0 ? 0f : pumpHeatPlanHU();
    }

    /** The heat pump's heating ignoring a defrost in progress (for planning). */
    private float pumpHeatPlanHU() {
        if (inverters <= 0 || !compressorsFree()) {
            return 0f;
        }
        return (float) (motors * HeatPump.heatCapacityPerMotor(tier(), outdoorC()));
    }

    /** Duct heaters that can heat now (fed within the limit, or independent and in range). */
    public int usableHeaters() {
        return auxEnabled ? heatersFed + heatersOwn : 0;
    }

    public int heatersFedByMotor() {
        return heatersFed;
    }

    public int heatersOverLimit() {
        return heatersLimited;
    }

    public int heatersIndependent() {
        return heatersOwn;
    }

    public int heatersIndependentWrongVoltage() {
        return heatersOwnBad;
    }

    /** Every duct heater on the supply pipes, however fed. */
    public int heaterCount() {
        return heatersFed + heatersLimited + heatersOwn + heatersOwnBad;
    }

    /** The duct heaters' heat flat out, HU/t. */
    public float auxHeatHU() {
        return usableHeaters() * DuctHeaterCore.RATED_HU;
    }

    /** The line can heat at all: valves, or duct heaters it may use. */
    public boolean canHeat() {
        return inverters > 0 || usableHeaters() > 0;
    }

    /** The heat flat out right now (heat pump + duct heaters), HU/t. */
    public float maxHeatHU() {
        return pumpHeatPlanHU() + auxHeatHU();
    }

    /** How many duct heaters this motor may feed without its supply current passing {@link #FEED_LIMIT_AMPS}. */
    public int feedableHeaters() {
        double spare = FEED_LIMIT_AMPS * ratedVolts() - motors * (double) (MAX_WATTS + VENT_WATTS);
        return spare <= 0 ? 0 : (int) Math.floor(spare / DuctHeaterCore.RATED_WATTS);
    }

    private float motorWatts() {
        if (!drawsPower()) {
            return 0f;
        }
        if (air == Air.COOL && appliedHU >= 0.5f && compressorsFree()) {
            float w = (float) (appliedHU * HeatPump.wattsPerHU(copCooling()));
            return Mth.clamp(w, MIN_WATTS, motors * MAX_WATTS);
        }
        if (air == Air.HEAT) {
            float fans = VENT_WATTS * motors;
            if (defrostTicks > 0 && inverters > 0) {
                return fans + DEFROST_WATTS * motors;
            }
            if (pumpHU >= 0.5f) {
                float w = (float) (pumpHU * HeatPump.wattsPerHU(copHeating()));
                return fans + Mth.clamp(w, MIN_WATTS, motors * MAX_WATTS);
            }
            return fans;
        }
        if (ventilating || purgeTicks > 0) {
            return VENT_WATTS * motors;
        }
        return STANDBY_WATTS;
    }

    /** The duct heaters this motor feeds, drawing right now, W. */
    public float fedHeaterWatts() {
        if (!drawsPower() || air != Air.HEAT || auxDuty <= 0f || voltage < DEAD_LINE_VOLTS || purgeTicks > 0) {
            return 0f;
        }
        return heatersFed * auxDuty * DuctHeaterCore.RATED_WATTS;
    }

    /** The electrical power the line asks for right now, W. */
    public float watts() {
        return motorWatts() + fedHeaterWatts();
    }

    /** The most the line can draw: every compressor at its nameplate with its fan, plus every duct heater it feeds. */
    public float maxWatts() {
        return motors * (MAX_WATTS + VENT_WATTS) + heatersFed * DuctHeaterCore.RATED_WATTS;
    }

    /** The load resistance at the rated voltage. */
    public float resistance() {
        float rated = ratedVolts();
        return rated * rated / Math.max(1f, watts());
    }

    /** 0..1: how much of the most it can draw it is using; drives the hum, the fan and the smoke. */
    public float loadFraction() {
        return Mth.clamp(watts() / Math.max(1f, maxWatts()), 0f, 1f);
    }

    /** How far below its natural temperature the room actually sits, degrees C (0 when unknown or off). */
    public float dropC() {
        if (!active() || Float.isNaN(naturalC) || Float.isNaN(insideC)) {
            return 0f;
        }
        return Math.max(0f, naturalC - insideC);
    }

    /** How far above its natural temperature the room sits, degrees C. */
    public float riseC() {
        if (!active() || Float.isNaN(naturalC) || Float.isNaN(insideC)) {
            return 0f;
        }
        return Math.max(0f, insideC - naturalC);
    }

    /** Cooling going out right now, HU/t (cold air made per tick). */
    public float coolingHU() {
        return active() && air == Air.COOL && purgeTicks <= 0 && compressorsFree() ? appliedHU * efficiency : 0f;
    }

    /** Heat going out right now, HU/t (hot air made per tick): the heat pump's and the duct heaters'. */
    public float heatingHU() {
        if (!drawsPower() || air != Air.HEAT || purgeTicks > 0) {
            return 0f;
        }
        int usable = usableHeaters();
        float fedShare = usable > 0 ? heatersFed / (float) usable : 0f;
        float aux = auxHU * (1f - fedShare) + (voltage >= DEAD_LINE_VOLTS ? auxHU * fedShare : 0f);
        return pumpHU * efficiency + aux;
    }

    /** Cooling rather than idling. */
    public boolean isCooling() {
        return active() && air == Air.COOL && appliedHU >= 0.5f && purgeTicks <= 0 && compressorsFree();
    }

    /** Heating rather than idling. */
    public boolean isHeating() {
        return active() && air == Air.HEAT && (pumpHU > 0.5f || auxHU > 0.5f) && purgeTicks <= 0;
    }

    /** The duct heaters are switched in right now. */
    public boolean isAuxHeating() {
        return isHeating() && auxHU > 0.5f;
    }

    public boolean isDefrosting() {
        return active() && defrostTicks > 0;
    }

    public boolean isOutdoorBlocked() {
        return outdoorBlocked;
    }

    public boolean isPurging() {
        return active() && purgeTicks > 0;
    }

    /** The supply air is (or is about to be) hot: the tab is red. */
    public boolean isSupplyHot() {
        return supplyHot;
    }

    /** Heating demand the line can meet, 0..1 of what is needed (1 = meeting it); for the panel. */
    public float heatShare() {
        if (Float.isNaN(heatHoldHU) || heatHoldHU <= 0.01f) {
            return 1f;
        }
        return Mth.clamp((pumpHeatHU() * efficiency + auxHeatHU()) / heatHoldHU, 0f, 1f);
    }

    public float getVoltage() {
        return voltage;
    }

    public float getEfficiency() {
        return efficiency;
    }

    public float getSmoothedPerformance() {
        return smoothedPerformance;
    }

    public float getSmoothedLoad() {
        return smoothedLoad;
    }

    public float getAppliedHU() {
        return appliedHU;
    }

    public float getStress() {
        return stress;
    }

    public float getInsideC() {
        return insideC;
    }

    public float getOutsideC() {
        return outsideC;
    }

    public float getNaturalC() {
        return naturalC;
    }

    public Air getAir() {
        return air;
    }

    public Condition getCondition() {
        return condition;
    }

    public int getFedVenterCount() {
        return fedVenterCount;
    }

    /**
     * Whether the line is working toward {@code kind} of air right now: what its control asks for this tick, ramping
     * up or purging into it included, but not a wind-down of the other kind (that only finishes a run). What the
     * thermostat, the panel and the goggles all go by, so they say what the unit is doing, not what it last did.
     */
    public boolean isCallingFor(Air kind) {
        return active() && kind != Air.NONE && wantAir == kind && wantHUNow > 0.5f;
    }

    /** The output the line could give flat out in {@code kind} of air, HU/t (0 when it can't make that kind). */
    public float capacityHU(Air kind) {
        if (!active()) {
            return 0f;
        }
        return kind == Air.COOL ? maxHU() : kind == Air.HEAT && canHeat() ? pumpHeatHU() + auxHeatHU() : 0f;
    }

    /** The output it is making in {@code kind} of air right now, HU/t (ramping included), on the scale of {@link #capacityHU}. */
    public float outputHU(Air kind) {
        return active() && air == kind && purgeTicks <= 0 ? appliedHU : 0f;
    }

    /** The heat it can actually deliver at the line's voltage, HU/t (heat pump at its efficiency plus duct heaters). */
    public float heatReachHU() {
        return active() && canHeat() ? pumpHeatHU() * Math.max(efficiency, 0f) + auxHeatHU() : 0f;
    }

    /**
     * The panel's reading of the unit. The ones that {@link #needsCheck()} light the CHECK lamp.
     */
    public enum Condition {
        OFF, LINKED, NO_POWER, WRONG_VOLTAGE, PIPES_JOINED, PURGING, IDLE, IDLE_COLDER_OUTSIDE, COOLING, AT_LIMIT,
        MAX_COOL, VENTILATING, HEATING, HEAT_STRUGGLING, MAX_HEAT, NO_HEATER,
        // Added 0.1.333 (kept last: saved by ordinal).
        OUTDOOR_INSIDE, VOLTAGE_LOCKED, DEFROSTING;

        /** The LCD / goggle text for this condition. */
        public String lcdKey() {
            return "aircon.state." + name().toLowerCase(java.util.Locale.ROOT);
        }

        public boolean needsCheck() {
            return this == IDLE_COLDER_OUTSIDE || this == AT_LIMIT || this == HEAT_STRUGGLING || this == NO_HEATER
                    || this == PIPES_JOINED || this == OUTDOOR_INSIDE || this == VOLTAGE_LOCKED;
        }

        public boolean warm() {
            return this == HEATING || this == HEAT_STRUGGLING || this == MAX_HEAT || this == DEFROSTING;
        }

        public static Condition of(int ordinal) {
            Condition[] all = values();
            return all[Mth.clamp(ordinal, 0, all.length - 1)];
        }
    }

    public boolean isWrongVoltage() {
        return active() ? wrongVoltage() : voltage > ratedVolts() * OVER_SMOKE;
    }

    private boolean wrongVoltage() {
        float ratio = voltage / ratedVolts();
        return ratio > OVER_SMOKE || (voltage > DEAD_LINE_VOLTS && ratio < UNDER_STALL);
    }

    public AirconBladeSpin getBladeSpin() {
        return bladeSpin;
    }

    /** Whether return air has come back recently. */
    public boolean isReceivingReturnAir() {
        return owner.getLevel() != null && owner.getLevel().getGameTime() - lastReturnTick <= RETURN_GRACE_TICKS;
    }

    // --- faces ---

    private Direction facing() {
        BlockState state = owner.getBlockState();
        return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
    }

    /** The world direction of a face authored at FACING=NORTH. */
    public static Direction rotate(Direction base, Direction facing) {
        Direction d = base;
        int steps = switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        for (int i = 0; i < steps; i++) {
            d = d.getClockWise();
        }
        return d;
    }

    /** The fan face: where the smoke puffs out. */
    public Direction frontSide() {
        return rotate(Direction.SOUTH, facing());
    }

    /** This motor's own supply face, if it is the line's supply end (synced). */
    @Nullable
    public Direction supplySide() {
        return link.supplySide();
    }

    /** This motor's own return face, if it is the line's return end (synced). */
    @Nullable
    public Direction returnSide() {
        return link.returnSide();
    }

    /**
     * The motor block's fluid capability: its two duct faces (model west and east) ask the line which of them is a
     * port; the bottom face of the lead gives the condensed water.
     */
    @Nullable
    public IFluidHandler fluidHandler(@Nullable Direction side) {
        if (side == null) {
            return null;
        }
        if (AirconLine.stacked(owner.getBlockState())) {
            return null; // an upper stack layer has no pipe ports
        }
        if (side == Direction.DOWN) {
            return isLinked() ? null : waterTank;
        }
        Direction west = rotate(Direction.WEST, facing());
        if (side == west || side == west.getOpposite()) {
            return link.port(side);
        }
        return null;
    }

    /** The lead's supply port handler (asked by a member's {@link AirconPortLink}). */
    IFluidHandler supplyPort(BlockPos pos, Direction side) {
        return supplyOut;
    }

    /** The lead's return port handler. */
    IFluidHandler returnPort() {
        return returnIn;
    }

    /** The supply port gives only into a pipe that holds no other fluid. */
    private boolean mayGiveSupply() {
        Level level = owner.getLevel();
        if (level == null || supplyPortPos == null || supplySide == null || supplyTank.isEmpty()) {
            return false;
        }
        return !PipeContents.carriesOther(level, supplyPortPos, supplySide, supplyTank.getFluid().getFluid());
    }

    private Fluid supplyFluid() {
        return supplyHot ? CIOFluids.HOT_AIR_STILL.get() : CIOFluids.COLD_AIR_STILL.get();
    }

    // --- ticking ---

    /**
     * One server tick. {@code sensedVolts} is the absolute voltage across the terminals. Returns true when the motor
     * just destroyed itself (nothing may touch it afterwards).
     */
    public boolean serverTick(ServerLevel level, BlockPos pos, float sensedVolts) {
        voltage = isLinked() ? 0f : sensedVolts;
        if (overridden && level.getGameTime() >= thermostatUntil) {
            releaseThermostat();
        }
        if (isLinked()) {
            tickFollower(level, pos);
            return false;
        }
        orphanSince = -1;
        tickLine(level, pos);
        if (lineDirty || level.getGameTime() - outdoorCheckTick >= OUTDOOR_CHECK_TICKS) {
            checkOutdoor(level, pos);
        }
        efficiency = drawsPower() ? Mth.clamp(voltage / ratedVolts(), 0f, 1f) : 0f;
        if (voltage < DEAD_LINE_VOLTS) {
            efficiency = 0f;
        }
        tickControl(level, pos);
        tickFrost();
        commandHeaters(level);
        smoothedPerformance += (efficiency - smoothedPerformance) * EFFICIENCY_SMOOTHING;
        smoothedLoad += ((active() ? loadFraction() : 0f) * Math.max(efficiency, air == Air.HEAT ? 1f : 0f) - smoothedLoad) * EFFICIENCY_SMOOTHING;
        condition = computeCondition();

        if (tickStress(level, pos)) {
            return true;
        }
        tickPumps(level);
        tickAir(level, pos);
        deliverDirect();
        watchSupplyBlocked(level);
        updateFan(this, 0);
        tickExhaust(level, pos, this);
        return false;
    }

    /** A follower: idle; it leads itself again when its lead has been gone a while. */
    private void tickFollower(ServerLevel level, BlockPos pos) {
        air = Air.NONE;
        appliedHU = 0f;
        duty = 0f;
        pumpHU = 0f;
        auxHU = 0f;
        auxDuty = 0f;
        efficiency = 0f;
        AirconMotorUnit lead = link.lead();
        smoothedPerformance += ((lead != null ? lead.smoothedPerformance : 0f) - smoothedPerformance) * EFFICIENCY_SMOOTHING;
        smoothedLoad += ((lead != null ? lead.smoothedLoad : 0f) - smoothedLoad) * EFFICIENCY_SMOOTHING;
        condition = Condition.LINKED;
        if (lead != null) {
            orphanSince = -1;
            supplyHot = lead.supplyHot;
            BlockPos leadPos = link.leadPos();
            int index = leadPos == null ? 1 : Math.max(1, leadPos.distManhattan(pos));
            updateFan(lead, index);
            tickExhaust(level, pos, lead);
            return;
        }
        drive = 0f;
        fanSpeed = 0f;
        long now = level.getGameTime();
        if (orphanSince < 0) {
            orphanSince = now;
        } else if (now - orphanSince > ORPHAN_TICKS) {
            BlockState state = owner.getBlockState();
            BlockState loose = AirconLine.loose(state);
            level.setBlockAndUpdate(pos, loose);
            AirconLine.afterPinsChanged(level, pos, state, loose);
            orphanSince = -1;
        }
    }

    /**
     * The lead reads its line each second (or at once after a change): counts, port ends, and writes every member's
     * {@link AirconPortLink} and tab colours.
     */
    private void tickLine(ServerLevel level, BlockPos pos) {
        long now = level.getGameTime();
        if (!lineDirty && now - lineScanTick < 20) {
            return;
        }
        lineDirty = false;
        lineScanTick = now;
        AirconLine.Layout layout = AirconLine.scan(level, pos);
        int m = Math.min(layout.motorCount(), AirconLine.MAX_MOTORS);
        int i = Math.min(layout.inverterCount(), AirconLine.MAX_INVERTERS);
        if (m != motors || i != inverters) {
            motors = m;
            inverters = i;
            if (inverters == 0 && air == Air.HEAT) {
                appliedHU = 0f;
                duty = 0f;
            }
        }
        supplyPortPos = supplyEast ? layout.eastEnd() : layout.westEnd();
        supplySide = supplyEast ? layout.east() : layout.west();
        returnPortPos = supplyEast ? layout.westEnd() : layout.eastEnd();
        returnSide = supplyEast ? layout.west() : layout.east();
        long until = now + AirconPortLink.HOLD_TICKS;
        boolean hotTab = supplyHot;
        int finish = finishFor(tier());
        for (BlockPos member : layout.motors()) {
            writeMember(level, member, layout, until);
            updateTab(level, member, CIOProperties.AIRCON_SUPPLY_EAST, supplyEast);
            updateTab(level, member, CIOProperties.AIRCON_HOT, hotTab);
            updateFinish(level, member, finish);
        }
        for (BlockPos member : layout.inverters()) {
            writeMember(level, member, layout, until);
            updateTab(level, member, CIOProperties.AIRCON_HOT, supplyEast == hotTab);
            updateFinish(level, member, finish);
        }
    }

    private void writeMember(ServerLevel level, BlockPos member, AirconLine.Layout layout, long until) {
        BlockEntity be = level.getBlockEntity(member);
        AirconPortLink memberLink = be instanceof AirconMotorBottomInfo info ? info.unit().link()
                : be instanceof AirconIntakeBlockEntity inverter ? inverter.link() : null;
        if (memberLink == null) {
            return;
        }
        boolean changed = memberLink.set(this, owner.getBlockPos(), AirconLine.supplySideAt(layout, member, supplyEast),
                AirconLine.returnSideAt(layout, member, supplyEast), until);
        if (changed && be instanceof SmartBlockEntity smart) {
            smart.sendData();
        }
    }

    /** The whole unit wears its tier's casing: white, Premium industrial grey, Commercial dark grey. */
    private static void updateFinish(ServerLevel level, BlockPos pos, int finish) {
        BlockState state = level.getBlockState(pos);
        if (state.hasProperty(CIOProperties.AIRCON_FINISH) && state.getValue(CIOProperties.AIRCON_FINISH) != finish) {
            level.setBlock(pos, state.setValue(CIOProperties.AIRCON_FINISH, finish), 3);
            if (com.cio.createinteroperable.compat.Mods.POWER_GRID.present()) {
                com.cio.createinteroperable.thermal.aircon.cpg.PgAirconMotorSupport.refreshIfPgBottom(level, pos, state.getBlock());
            }
        }
    }

    private static void updateTab(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.properties.BooleanProperty property, boolean value) {
        BlockState state = level.getBlockState(pos);
        if (state.hasProperty(property) && state.getValue(property) != value) {
            level.setBlock(pos, state.setValue(property, value), 3);
            if (com.cio.createinteroperable.compat.Mods.POWER_GRID.present()) {
                com.cio.createinteroperable.thermal.aircon.cpg.PgAirconMotorSupport.refreshIfPgBottom(level, pos, state.getBlock());
            }
        }
    }

    /** The line changed (assembled, a block placed or removed next to it): re-read it on the next tick. */
    public void markLineDirty() {
        lineDirty = true;
    }

    /**
     * Without Create: Pipes n Physics the line drives the Create pipes on its two ports itself, like a Mechanical Pump
     * at {@code CIOConfig.AIRCON_PUMP_RPM}: pushing on the supply port, pulling on the return port. Kept on while the
     * line is switched on and powered (also while purging, which is what blows the old air out).
     */
    private void tickPumps(ServerLevel level) {
        if (!VirtualPump.enabled()) {
            return;
        }
        float rpm = active() && efficiency > 0.05f && condition != Condition.PIPES_JOINED
                ? CIOConfig.AIRCON_PUMP_RPM.get().floatValue() : 0f;
        // The ports moved (new end, swapped sides): take the old pressure off first.
        if (pumpedSupplyPos != null && (!pumpedSupplyPos.equals(supplyPortPos) || pumpedSupplySide != supplySide)) {
            supplyPump.maintain(level, pumpedSupplyPos, pumpedSupplySide, 0f);
            supplyDrain.maintain(level, pumpedSupplyPos, pumpedSupplySide, 0f);
        }
        if (pumpedReturnPos != null && (!pumpedReturnPos.equals(returnPortPos) || pumpedReturnSide != returnSide)) {
            returnPump.maintain(level, pumpedReturnPos, pumpedReturnSide, 0f);
        }
        if (supplyPortPos == null || returnPortPos == null) {
            return;
        }
        // Purging, the supply port turns round and drains its pipes (the old pressure comes off first).
        boolean draining = purgeTicks > 0;
        if (draining) {
            supplyPump.maintain(level, supplyPortPos, supplySide, 0f);
            supplyDrain.maintain(level, supplyPortPos, supplySide, rpm);
        } else {
            supplyDrain.maintain(level, supplyPortPos, supplySide, 0f);
            supplyPump.maintain(level, supplyPortPos, supplySide, rpm);
        }
        returnPump.maintain(level, returnPortPos, returnSide, rpm);
        pumpedSupplyPos = supplyPortPos;
        pumpedSupplySide = supplySide;
        pumpedReturnPos = returnPortPos;
        pumpedReturnSide = returnSide;
    }

    /** Makes the supply air, flushes the return air (and, purging, the old supply air) out of the fan face. */
    private void tickAir(ServerLevel level, BlockPos pos) {
        if (purgeTicks > 0) {
            purgeTicks--;
            FluidStack stale = supplyTank.getFluid();
            if (!stale.isEmpty() && !PipeContents.same(stale.getFluid(), supplyFluid())) {
                FluidStack out = supplyTank.drain(supplyTank.getFluidAmount(), IFluidHandler.FluidAction.EXECUTE);
                flush(level, pos, out, true);
            }
            if (drainedCarry > 0) {
                flush(level, pos, new FluidStack(supplyHot ? CIOFluids.COLD_AIR_STILL.get() : CIOFluids.HOT_AIR_STILL.get(), drainedCarry), true);
                drainedCarry = 0;
            }
            if (purgeTicks == 0) {
                finishPurge(level);
            }
            supplyBlockedTicks = 0;
        } else if (efficiency > 0f || air == Air.HEAT) {
            int made = Math.round(air == Air.COOL ? coolingHU() : air == Air.HEAT ? heatingHU() : 0f);
            if (made > 0) {
                FluidStack stale = supplyTank.getFluid();
                if (!stale.isEmpty() && !PipeContents.same(stale.getFluid(), supplyFluid())) {
                    supplyTank.drain(supplyTank.getFluidAmount(), IFluidHandler.FluidAction.EXECUTE);
                }
                supplyTank.fill(new FluidStack(supplyFluid(), made), IFluidHandler.FluidAction.EXECUTE);
            }
        }
        // Return air never stays: warm air from cooled rooms gives a little water, cool air from heated rooms is
        // simply flushed out of the fan face.
        FluidStack back = returnTank.drain(returnTank.getFluidAmount(), IFluidHandler.FluidAction.EXECUTE);
        if (!back.isEmpty()) {
            boolean hot = PipeContents.same(back.getFluid(), CIOFluids.HOT_AIR_STILL.get());
            if (hot && air == Air.COOL) {
                int water = back.getAmount() / RETURN_AIR_PER_WATER;
                if (water > 0) {
                    waterTank.fill(new FluidStack(Fluids.WATER, water), IFluidHandler.FluidAction.EXECUTE);
                }
            } else {
                flush(level, pos, back, false);
            }
        }
    }

    /**
     * Direct ducts ({@code CIOConfig.AIRCON_DIRECT_DUCTS}, on by default): the supply air goes straight to the venters
     * the supply pipes reach ({@link AirconNetwork#walk}), each through its own supply face, as much as each takes:
     * a fair share first, then what is left to whoever still has room. Create's pipes carry at most half the pump RPM
     * per port (128 mB/t) and only within its pump range, and Pipes n Physics' solver has its own caps, so without this
     * a big unit's air piled up at the port and the rooms never got what the panel promised. Whatever the pipes carry
     * themselves still arrives too; the total is what the unit makes. Not while purging, joined, or blocked by another
     * fluid in the supply pipes ({@link #mayGiveSupply}).
     */
    private void deliverDirect() {
        if (directFeeds.isEmpty() || purgeTicks > 0 || supplyTank.isEmpty() || !mayGiveSupply()
                || !CIOConfig.AIRCON_DIRECT_DUCTS.get()) {
            return;
        }
        List<IFluidHandler> inlets = new ArrayList<>(directFeeds.size());
        for (AirconNetwork.Feed feed : directFeeds) {
            AirconVenterBlockEntity venter = feed.venter();
            if (venter.isRemoved()) {
                continue;
            }
            IFluidHandler inlet = venter.getFluidHandler(feed.supplyFace());
            if (inlet != null) {
                inlets.add(inlet);
            }
        }
        if (inlets.isEmpty()) {
            return;
        }
        for (int pass = 0; pass < 2 && !supplyTank.isEmpty(); pass++) {
            int share = pass == 0 ? Math.max(1, supplyTank.getFluidAmount() / inlets.size()) : supplyTank.getFluidAmount();
            for (IFluidHandler inlet : inlets) {
                if (supplyTank.isEmpty()) {
                    break;
                }
                FluidStack offer = supplyTank.getFluid().copyWithAmount(Math.min(share, supplyTank.getFluidAmount()));
                int filled = inlet.fill(offer, IFluidHandler.FluidAction.EXECUTE);
                if (filled > 0) {
                    supplyTank.drain(filled, IFluidHandler.FluidAction.EXECUTE);
                }
            }
        }
    }

    /**
     * The blow-out is over: wipe every pipe of the supply and return networks (Create's flows and Pipes n Physics'
     * contents alike) and empty the venters on them, so the new air meets nothing of the old kind anywhere. The
     * line's own tanks go too.
     */
    private void finishPurge(ServerLevel level) {
        FluidStack stale = supplyTank.getFluid();
        if (!stale.isEmpty() && !PipeContents.same(stale.getFluid(), supplyFluid())) {
            supplyTank.setFluid(FluidStack.EMPTY);
        }
        returnTank.setFluid(FluidStack.EMPTY);
        AirconPurge.flush(level, supplyPortPos, supplySide, supplyHot);
        AirconPurge.flush(level, returnPortPos, returnSide, supplyHot);
    }

    /**
     * The supply port has been refused for a while because its pipes hold something else (old air the last purge
     * did not reach, or air another unit left): the unit sees it is stuck and purges again, at most every 30 s.
     */
    private void watchSupplyBlocked(ServerLevel level) {
        if (!active() || purgeTicks > 0 || supplyTank.isEmpty() || supplyTank.getFluidAmount() < supplyTank.getCapacity() / 2
                || mayGiveSupply() || supplyPortPos == null || supplySide == null) {
            supplyBlockedTicks = 0;
            return;
        }
        if (++supplyBlockedTicks >= BLOCKED_REPURGE_TICKS && level.getGameTime() - lastRepurgeTick >= REPURGE_COOLDOWN_TICKS) {
            supplyBlockedTicks = 0;
            lastRepurgeTick = level.getGameTime();
            purgeTicks = PURGE_TICKS;
        }
    }

    // --- the fan ---

    /**
     * This motor's share of the work and fan speed, from its unit's lead. Motor {@code index} (0 = the lead, then
     * outward along the line or up the stack) works while the load reaches it: a quarter-loaded line of four runs
     * one motor, a full one all four. Purging, every motor blows at {@link #FAN_RPM}; working, only tier 3 and 4
     * units turn a real Create air current, slower when they work less.
     */
    private void updateFan(AirconMotorUnit lead, int index) {
        float load = Mth.clamp(lead.smoothedLoad, 0f, 1f);
        boolean working = lead.active() && lead.air != Air.NONE && load > 0.02f && load * lead.motors > index;
        drive = working ? load : 0f;
        if (lead.isPurging()) {
            fanSpeed = FAN_RPM;
        } else if (working && lead.tier() >= 3) {
            fanSpeed = Math.max(FAN_MIN_RPM, FAN_RPM * load);
        } else {
            fanSpeed = 0f;
        }
    }

    @Nullable
    public Level ownerLevel() {
        return owner.getLevel();
    }

    public BlockPos ownerPos() {
        return owner.getBlockPos();
    }

    public boolean ownerRemoved() {
        return owner.isRemoved();
    }

        /** RPM of this motor's Create air current (synced; 0 = still). */
    public float fanSpeed() {
        return fanSpeed;
    }

    /** This motor's share of the unit's work, 0..1 (synced). */
    public float drive() {
        return drive;
    }

    @Nullable
    public AirCurrent airCurrent() {
        if (airCurrent == null && owner instanceof IAirCurrentSource source) {
            airCurrent = new AirCurrent(source);
        }
        return airCurrent;
    }

    /**
     * Both sides, every tick, from the motor block entity: Create's air current out of the fan face (pushes entities,
     * Create's air-flow particles on the client, fan processing in front). Never ticked at speed 0: Create's
     * {@code AirCurrent#tick} reads a direction only set while moving. Client: Create's fan sound while it turns or works.
     */
    public void tickFan() {
        Level level = owner.getLevel();
        AirCurrent current = airCurrent();
        if (level == null || current == null) {
            return;
        }
        if (airCurrentCooldown-- <= 0) {
            airCurrentCooldown = AIR_CURRENT_REBUILD_INTERVAL;
            current.rebuild();
        }
        if (fanSpeed != 0f) {
            current.tick();
            if (!level.isClientSide && entitySearchCooldown-- <= 0) {
                entitySearchCooldown = ENTITY_SEARCH_INTERVAL;
                current.findEntities();
            }
        }
        if (level.isClientSide && (fanSpeed > 0f || drive > 0f)) {
            float rpm = fanSpeed > 0f ? fanSpeed : FAN_RPM * drive;
            BlockPos pos = owner.getBlockPos();
            CatnipServices.PLATFORM.executeOnClientOnly(() -> () -> AirconFanClient.play(pos, rpm));
        }
    }

    /** Air let out of the fan face: pale puffs (and a few snowflakes for cold air). */
    private void flush(ServerLevel level, BlockPos pos, FluidStack air, boolean purge) {
        if (air.isEmpty()) {
            return;
        }
        flushCarry += Math.min(3.0, air.getAmount() / 40.0 + (purge ? 1.0 : 0.0));
        if ((level.getGameTime() + pos.hashCode()) % 3 != 0) {
            return;
        }
        int count = Math.min(4, (int) flushCarry);
        flushCarry -= count;
        boolean cold = PipeContents.same(air.getFluid(), CIOFluids.COLD_AIR_STILL.get());
        Direction front = frontSide();
        for (int i = 0; i < count; i++) {
            double x = pos.getX() + 0.5 + front.getStepX() * 0.6 + (level.random.nextDouble() - 0.5) * 0.5;
            double y = pos.getY() + 0.3 + level.random.nextDouble() * 0.5;
            double z = pos.getZ() + 0.5 + front.getStepZ() * 0.6 + (level.random.nextDouble() - 0.5) * 0.5;
            level.sendParticles(ParticleTypes.CLOUD, x, y, z, 0, front.getStepX() * 0.06, cold ? -0.01 : 0.02, front.getStepZ() * 0.06, 1.0);
            if (cold && level.random.nextInt(3) == 0) {
                level.sendParticles(ParticleTypes.SNOWFLAKE, x, y, z, 0, front.getStepX() * 0.04, -0.02, front.getStepZ() * 0.04, 1.0);
            }
        }
    }

    private void tickControl(ServerLevel level, BlockPos pos) {
        if (!setpointChosen) {
            setpointC = defaultSetpointC();
            setpointChosen = true;
        }
        long now = level.getGameTime();
        if (now - climateScanTick >= CLIMATE_SCAN_INTERVAL) {
            climateScanTick = now;
            scanClimate(level, pos);
        }
        atLimit = false;
        struggling = false;
        if (!active() || voltageLocked()) {
            appliedHU = 0f;
            duty = 0f;
            pumpHU = 0f;
            auxHU = 0f;
            auxDuty = 0f;
            air = Air.NONE;
            wantAir = Air.NONE;
            wantHUNow = 0f;
            return;
        }
        // What the panel and the rooms ask for. Heating capacity is the heat pump's right now (none while it
        // defrosts) plus the duct heaters'; what holds the rooms is compared against it at the line's voltage.
        Air want = Air.NONE;
        float wantHU = 0f;
        float maxCool = maxHU(), heatCap = pumpHeatHU() + auxHeatHU();
        float heatReach = pumpHeatHU() * Math.max(efficiency, 0f) + auxHeatHU();
        boolean heats = canHeat();
        switch (mode) {
            case COOL -> {
                want = Air.COOL;
                wantHU = maxCool;
            }
            case HEAT -> {
                if (heats) {
                    want = Air.HEAT;
                    wantHU = heatCap;
                }
            }
            case AUTO -> {
                if (Float.isNaN(naturalC)) {
                    break;
                }
                if (Float.isNaN(coolHoldHU)) {
                    // No venter room to measure: flat out toward the setting from the outside temperature.
                    if (naturalC - setpointC > AUTO_DEADBAND_C) {
                        want = Air.COOL;
                        wantHU = maxCool;
                    } else if (setpointC - naturalC > AUTO_DEADBAND_C && heats) {
                        want = Air.HEAT;
                        wantHU = heatCap;
                    }
                } else {
                    // The season by the rooms' hold need (outside air and indoor heat in it); within it the venters
                    // call for the exact air their rooms need, and the unit makes their sum.
                    Air s = updateSeason(now);
                    if (s == Air.COOL) {
                        want = Air.COOL;
                        wantHU = Math.min(coolWantHU, maxCool);
                        atLimit = coolHoldHU > maxCool + 0.5f;
                    } else if (s == Air.HEAT && heats) {
                        want = Air.HEAT;
                        wantHU = Math.min(heatWantHU, heatCap);
                        struggling = heatHoldHU > heatReach + 0.5f && defrostTicks <= 0;
                    }
                    // TURBO against the season: the rooms ask for the other kind of air (a room set warmer than it is on
                    // a hot day): switch over and bring them there, then back to the season once nothing asks for it.
                    Air counter = turboCounter(s, heats);
                    if (counter == Air.HEAT) {
                        want = Air.HEAT;
                        wantHU = Math.min(heatWantHU, heatCap);
                        atLimit = false;
                    } else if (counter == Air.COOL) {
                        want = Air.COOL;
                        wantHU = Math.min(coolWantHU, maxCool);
                        struggling = false;
                    }
                }
                // Sharing pipes with other units: follow the pilot's direction, whatever this one's rooms would pick.
                if (pilotAir != null) {
                    want = pilotAir == Air.HEAT && !heats ? Air.NONE : pilotAir;
                    wantHU = want == Air.COOL ? Math.min(coolWantHU, maxCool) : want == Air.HEAT ? Math.min(heatWantHU, heatCap) : 0f;
                    atLimit = want == Air.COOL && coolHoldHU > maxCool + 0.5f;
                    struggling = want == Air.HEAT && heatHoldHU > heatReach + 0.5f && defrostTicks <= 0;
                }
            }
        }
        if (mode == Mode.HEAT && heats) {
            struggling = !Float.isNaN(heatHoldHU) && heatHoldHU > heatReach + 0.5f && defrostTicks <= 0;
        }
        wantAir = want;
        wantHUNow = want == Air.NONE ? 0f : wantHU;

        if (want != Air.NONE && want != air) {
            if (air != Air.NONE && appliedHU > 0.5f) {
                // Wind the old direction down first.
                appliedHU += (0f - appliedHU) * HU_SMOOTHING * 4;
                updateDuty();
                return;
            }
            air = want;
            directionChangedTick = now;
            boolean hot = want == Air.HEAT;
            if (hot != supplyHot) {
                supplyHot = hot;
                purgeTicks = PURGE_TICKS;
                lineDirty = true; // the tabs change colour
            }
            appliedHU = 0f;
        }
        float target = want == air ? wantHU : 0f;
        appliedHU += (target - appliedHU) * HU_SMOOTHING;
        if (target == 0f && appliedHU < 0.5f) {
            appliedHU = 0f;
            if (want == Air.NONE) {
                air = Air.NONE;
            }
        }
        if (target > 0f && appliedHU < 0.5f) {
            appliedHU = 0.5f; // kick off the ramp
        }
        updateDuty();
    }

    /** TURBO turns against the season only for a call at least this big (half a venter), HU/t. */
    private static final float TURBO_COUNTER_ENTER_HU = 25f;
    /** Whether TURBO has the unit working against its season right now (it stays until nothing asks for that air). */
    private boolean turboCountering;

    /**
     * TURBO's way past the season: while the venters call for the other kind of air than the season makes (heat on a
     * cooling day: the room is set warmer than it is), and call for more of it than of the season's air, the unit makes
     * that air. It keeps at it until those calls stop (the rooms' plans need the season's air again near the setting),
     * so it doesn't flip back and forth. NONE: follow the season.
     */
    private Air turboCounter(Air season, boolean heats) {
        if (!turbo || season == Air.NONE) {
            turboCountering = false;
            return Air.NONE;
        }
        Air other = season == Air.COOL ? Air.HEAT : Air.COOL;
        float otherWant = other == Air.HEAT ? heatWantHU : coolWantHU;
        float seasonWant = other == Air.HEAT ? coolWantHU : heatWantHU;
        if (other == Air.HEAT && !heats) {
            turboCountering = false;
            return Air.NONE;
        }
        if (turboCountering) {
            turboCountering = otherWant >= 1f;
        } else {
            turboCountering = otherWant >= TURBO_COUNTER_ENTER_HU && otherWant > seasonWant;
        }
        return turboCountering ? other : Air.NONE;
    }

    /**
     * AUTO's season with hysteresis: entered at a quarter degree of need, turned round only at a full degree the other
     * way that lasts {@link #SEASON_HOLD_TICKS}. Between, the venters meter (outside air, or nothing) instead.
     */
    private Air updateSeason(long now) {
        float need = seasonC;
        Air candidate = season;
        if (season == Air.NONE) {
            candidate = need > SEASON_ENTER_C ? Air.HEAT : need < -SEASON_ENTER_C ? Air.COOL : Air.NONE;
        } else if (season == Air.COOL && need > SEASON_SWITCH_C) {
            candidate = Air.HEAT;
        } else if (season == Air.HEAT && need < -SEASON_SWITCH_C) {
            candidate = Air.COOL;
        }
        if (candidate == season) {
            seasonPending = Air.NONE;
            return season;
        }
        if (season == Air.NONE || now < seasonReleaseUntil) {
            // A first season, or a turn right after someone changed the setting: no hold.
            season = candidate;
            seasonPending = Air.NONE;
            return season;
        }
        if (seasonPending != candidate) {
            seasonPending = candidate;
            seasonPendingSince = now;
        } else if (now - seasonPendingSince >= SEASON_HOLD_TICKS) {
            season = candidate;
            seasonPending = Air.NONE;
        }
        return season;
    }

    /** AUTO's current season (NONE before the first need). */
    public Air getSeason() {
        return season;
    }

    /**
     * Heating: the heat pump takes what it can of the heat asked, the duct heaters the rest (all of it while the heat
     * pump defrosts, or when the line has no valves).
     */
    private void updateDuty() {
        if (air != Air.HEAT || purgeTicks > 0) {
            pumpHU = 0f;
            auxHU = 0f;
            auxDuty = 0f;
            duty = 0f;
            return;
        }
        float pumpCap = pumpHeatHU(), auxCap = auxHeatHU();
        pumpHU = Math.min(appliedHU, pumpCap);
        auxHU = Mth.clamp(appliedHU - pumpHU, 0f, auxCap);
        auxDuty = auxCap > 0f ? auxHU / auxCap : 0f;
        float cap = pumpCap + auxCap;
        duty = cap > 0f ? Mth.clamp(appliedHU / cap, 0f, 1f) : 0f;
    }

    /**
     * The outdoor coil frosts while the heat pump heats in cold, wet air; when it is full the unit defrosts for
     * {@link HeatPump#DEFROST_TICKS} (no heat from the heat pump meanwhile; the duct heaters cover).
     */
    private void tickFrost() {
        if (defrostTicks > 0) {
            defrostTicks--;
            return;
        }
        float cap = pumpHeatHU();
        if (air != Air.HEAT || pumpHU < 0.5f || cap <= 0f) {
            return;
        }
        frost += (float) HeatPump.frostPerTick(outdoorC(), humidity, pumpHU / cap);
        if (frost >= 1f) {
            frost = 0f;
            defrostTicks = HeatPump.DEFROST_TICKS;
        }
    }

    /**
     * The outdoor unit needs outside air: the lead's fan face must not be blocked, nor inside a room (a climate room
     * holds the cell, or a flood from it finds no big opening and no sky). Checked every
     * {@link #OUTDOOR_CHECK_TICKS} and after the line changes.
     */
    private void checkOutdoor(ServerLevel level, BlockPos pos) {
        outdoorCheckTick = level.getGameTime();
        BlockPos front = pos.relative(frontSide());
        if (!level.isLoaded(front)) {
            return;
        }
        BlockState state = level.getBlockState(front);
        if (state.isCollisionShapeFullBlock(level, front)) {
            outdoorBlocked = true;
        } else if (com.cio.createinteroperable.thermal.climate.RoomClimates.roomAt(level, front) != null) {
            outdoorBlocked = true;
        } else if (com.cio.createinteroperable.thermal.climate.RoomScan.seesSky(level, front)
                || com.cio.createinteroperable.thermal.climate.RoomScan.seesSky(level, front.above())) {
            outdoorBlocked = false;
        } else {
            var scan = com.cio.createinteroperable.thermal.climate.RoomScan.scan(level, List.of(front),
                    new com.cio.createinteroperable.thermal.climate.RoomScan.KnownHuge(), null);
            outdoorBlocked = !scan.majorLeak();
        }
        try {
            humidity = level.getBiome(pos).value().getModifiedClimateSettings().downfall();
        } catch (RuntimeException ignored) {
            humidity = 0.5f;
        }
    }

    /** Tells every duct heaters on the supply pipes how hard to work and how it is fed. */
    private void commandHeaters(ServerLevel level) {
        if (heaterFeeds.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        boolean working = drawsPower() && air == Air.HEAT && purgeTicks <= 0;
        for (Map.Entry<BlockPos, DuctHeaterCore.Feed> entry : heaterFeeds.entrySet()) {
            if (!level.isLoaded(entry.getKey()) || !(level.getBlockEntity(entry.getKey()) instanceof DuctHeaterInfo heater)) {
                continue;
            }
            DuctHeaterCore.Feed feed = entry.getValue();
            boolean usable = auxEnabled && (feed == DuctHeaterCore.Feed.OWN
                    || (feed == DuctHeaterCore.Feed.MOTOR && voltage >= DEAD_LINE_VOLTS));
            heater.core().command(owner.getBlockPos(), working && usable ? auxDuty : 0f, feed, now);
        }
    }

    /** The climate walk found these duct heaters: claim them and sort them by how they are fed. */
    private void sortHeaters(ServerLevel level, List<BlockPos> found) {
        heaterFeeds.clear();
        long now = level.getGameTime();
        int fed = 0, limited = 0, own = 0, ownBad = 0;
        int feedable = feedableHeaters();
        for (BlockPos at : found) {
            if (!(level.getBlockEntity(at) instanceof DuctHeaterInfo heater) || !heater.core().claim(owner.getBlockPos(), now)) {
                continue;
            }
            DuctHeaterCore core = heater.core();
            DuctHeaterCore.Feed feed;
            if (core.ownLineLive()) {
                feed = core.ownFeedUsable() ? DuctHeaterCore.Feed.OWN : DuctHeaterCore.Feed.OWN_WRONG_VOLTAGE;
            } else {
                feed = fed < feedable ? DuctHeaterCore.Feed.MOTOR : DuctHeaterCore.Feed.MOTOR_LIMIT;
            }
            switch (feed) {
                case MOTOR -> fed++;
                case MOTOR_LIMIT -> limited++;
                case OWN -> own++;
                default -> ownBad++;
            }
            heaterFeeds.put(at, feed);
        }
        heatersFed = fed;
        heatersLimited = limited;
        heatersOwn = own;
        heatersOwnBad = ownBad;
    }

    /** What the panel shows; computed every server tick after the control step and synced. */
    private Condition computeCondition() {
        if (!on) {
            return Condition.OFF;
        }
        if (wrongVoltage()) {
            return Condition.WRONG_VOLTAGE;
        }
        if (voltage < DEAD_LINE_VOLTS) {
            return Condition.NO_POWER;
        }
        if (pipesJoined) {
            return Condition.PIPES_JOINED;
        }
        if (voltageLocked()) {
            return Condition.VOLTAGE_LOCKED;
        }
        if (mode == Mode.HEAT && !canHeat()) {
            return Condition.NO_HEATER;
        }
        if (purgeTicks > 0) {
            return Condition.PURGING;
        }
        if (outdoorBlocked && !(air == Air.HEAT && auxHU > 0.5f)) {
            return Condition.OUTDOOR_INSIDE;
        }
        if (air == Air.HEAT && defrostTicks > 0 && inverters > 0) {
            return Condition.DEFROSTING;
        }
        if (mode == Mode.COOL) {
            return Condition.MAX_COOL;
        }
        if (mode == Mode.HEAT) {
            return struggling ? Condition.HEAT_STRUGGLING : Condition.MAX_HEAT;
        }
        if (atLimit) {
            return Condition.AT_LIMIT;
        }
        // Only while control still asks for it: a unit winding a run down is no longer heating or cooling the rooms.
        if ((isHeating() || (air == Air.HEAT && appliedHU > 0f)) && isCallingFor(Air.HEAT)) {
            return struggling ? Condition.HEAT_STRUGGLING : Condition.HEATING;
        }
        if (isCooling() && isCallingFor(Air.COOL)) {
            return Condition.COOLING;
        }
        if (ventilating) {
            return Condition.VENTILATING;
        }
        if (!Float.isNaN(naturalC) && naturalC < setpointC - COLDER_OUTSIDE_MARGIN_C && !canHeat()) {
            return Condition.IDLE_COLDER_OUTSIDE;
        }
        return Condition.IDLE;
    }

    /** 20 C, unless Cold Sweat's configured habitable range leaves it out; then the middle of that range (clamped). */
    private static int defaultSetpointC() {
        if (TemperatureMods.usingColdSweat()) {
            try {
                double[] range = ColdSweatWorldTemp.habitableRangeC();
                if (DEFAULT_SETPOINT_C < range[0] || DEFAULT_SETPOINT_C > range[1]) {
                    return Mth.clamp((int) Math.round((range[0] + range[1]) / 2), MIN_SETPOINT_C, MAX_SETPOINT_C);
                }
            } catch (RuntimeException | LinkageError ignored) {
                // Cold Sweat's config not loaded yet or a changed API: keep the plain default.
            }
        }
        return DEFAULT_SETPOINT_C;
    }

    /**
     * Reads every room the line feeds: the venters at the ends of its supply pipes ({@link AirconNetwork}), each told
     * which face its supply comes through. With none found that way (no pipes yet), the nearest venter around, for the
     * readings only. AUTO sums over the distinct rooms, signed both ways: what holds each room at the setting and what
     * pushes it there, as cooling ({@link #coolWantHU}) and as heating ({@link #heatWantHU}). The line's own venters'
     * heat is left out of a room's other heat, so the line does not chase its own output.
     */
    private void scanClimate(ServerLevel level, BlockPos pos) {
        AirconNetwork.Walk walk = supplyPortPos == null || supplySide == null ? AirconNetwork.NONE
                : AirconNetwork.walk(level, supplyPortPos, supplySide, returnPortPos, returnSide);
        pipesJoined = walk.joined();
        directFeeds = walk.joined() ? List.of() : walk.feeds();
        sortHeaters(level, walk.heaters());
        List<AirconVenterBlockEntity> fed = walk.venters();
        long now = level.getGameTime();
        for (AirconNetwork.Feed feed : walk.feeds()) {
            feed.venter().rememberMotor(owner.getBlockPos(), now);
            feed.venter().assignSupplyFace(feed.supplyFace(), now);
            feed.venter().assignAir(supplyHot, now);
        }
        if (fed.isEmpty()) {
            AirconVenterBlockEntity nearest = nearestVenter(level, pos);
            if (nearest != null) {
                fed = List.of(nearest);
            }
        }
        venterFound = !fed.isEmpty();
        fedVenterCount = walk.feeds().size();
        boolean thermostat = isThermostatControlled();
        Map<ClimateRoom, Double> ownHeat = new IdentityHashMap<>();
        for (AirconVenterBlockEntity venter : fed) {
            ClimateRoom room = venter.climateRoom();
            if (room != null) {
                ownHeat.merge(room, venter.heatingHU(), Double::sum);
            }
        }
        float coolHold = 0f, coolWant = 0f, heatHold = 0f, heatWant = 0f;
        double seasonHold = 0, seasonLoad = 0;
        boolean anyVentilating = false;
        int rooms = 0;
        Set<ClimateRoom> counted = Collections.newSetFromMap(new IdentityHashMap<>());
        ClimateRoom nearestRoom = null;
        // This line's open venters per room: a room also fed by another unit's venters splits its need over all of them.
        Map<ClimateRoom, Integer> ownVenters = new IdentityHashMap<>();
        for (AirconVenterBlockEntity venter : fed) {
            ClimateRoom room = venter.climateRoom();
            if (room != null && venter.canMeter()) {
                ownVenters.merge(room, 1, Integer::sum);
            }
        }
        int boosting = 0;
        for (AirconVenterBlockEntity venter : fed) {
            if (active() && mode == Mode.AUTO) {
                venter.assignThermostat(setpointC, now);
            }
            // TURBO: the venter goes wide open while its room is still off the setting (and stops once it is there).
            venter.boost(active() && mode == Mode.AUTO && turbo ? setpointC : Float.NaN, now);
            if (venter.isBoosting()) {
                boosting++;
            }
            anyVentilating |= venter.isVentilating();
            // What each venter asks for (its room's plan, its share): the unit makes the sum.
            double call = venter.callHU();
            if (call > 0) {
                heatWant += (float) call;
            } else {
                coolWant -= (float) call;
            }
            ClimateRoom room = venter.climateRoom();
            if (room == null || Double.isNaN(room.naturalC()) || !counted.add(room)) {
                continue;
            }
            if (nearestRoom == null) {
                nearestRoom = room;
            }
            rooms++;
            RoomDemand.Plan plan = RoomDemand.plan(room, setpointC, room.temperatureC(), thermostat);
            seasonHold += plan.holdHU();
            seasonLoad += plan.loadPerC();
            // Only this line's venters' part of the room: two units on their own pipes into one room each hold half
            // of it, so neither reports "flat out" for the whole room's need.
            double part = plan.venters() > 0 ? Math.min(1.0, ownVenters.getOrDefault(room, 0) / (double) plan.venters()) : 1.0;
            coolHold += (float) (Math.max(0.0, -plan.holdHU()) * part);
            heatHold += (float) (Math.max(0.0, plan.holdHU()) * part);
        }
        seasonC = seasonLoad > 0 ? (float) (seasonHold / seasonLoad) : Float.NaN;
        fedRoomCount = rooms;
        boostingVenters = boosting;
        // Other units on the same supply pipes feed the same venters: each takes its share of the work, by capacity,
        // and in AUTO they all follow one pilot's choice of heating or cooling (the lowest-placed lead), so they never
        // push hot and cold air into the same pipes.
        float totalCool = maxHU(), totalHeat = maxHeatHU();
        BlockPos pilot = owner.getBlockPos();
        AirconMotorUnit pilotUnit = this;
        int others = 0;
        for (BlockPos lead : walk.coLeads()) {
            if (lead.equals(owner.getBlockPos()) || !level.isLoaded(lead)
                    || !(level.getBlockEntity(lead) instanceof AirconMotorBottomInfo info) || !info.unit().active()) {
                continue;
            }
            AirconMotorUnit other = info.unit();
            others++;
            totalCool += other.maxHU();
            totalHeat += other.maxHeatHU();
            if (other.mode == Mode.AUTO && lead.asLong() < pilot.asLong()) {
                pilot = lead;
                pilotUnit = other;
            }
        }
        sharedWith = others;
        float coolShare = totalCool > 0f ? maxHU() / totalCool : 1f;
        float heatShare = totalHeat > 0f ? maxHeatHU() / totalHeat : 0f;
        coolHold *= coolShare;
        coolWant *= coolShare;
        heatHold *= heatShare;
        heatWant *= heatShare;
        pilotAir = pilotUnit == this ? null : pilotUnit.air;
        if (nearestRoom != null) {
            naturalC = (float) nearestRoom.naturalC();
            insideC = (float) nearestRoom.temperatureC();
            coolHoldHU = coolHold;
            coolWantHU = coolWant;
            heatHoldHU = heatHold;
            heatWantHU = heatWant;
        } else {
            naturalC = (float) RoomClimates.naturalTemperatureC(level, fed.isEmpty() ? pos : fed.get(0).getBlockPos());
            insideC = Float.NaN;
            coolHoldHU = Float.NaN;
            heatHoldHU = Float.NaN;
            coolWantHU = 0f;
            heatWantHU = 0f;
        }
        // The outdoor unit breathes the air at its own fan face, whatever the rooms it feeds read.
        BlockPos front = pos.relative(frontSide());
        outdoorC = (float) RoomClimates.naturalTemperatureC(level, level.isLoaded(front) ? front : pos);
        outsideC = outdoorC;
        ventilating = anyVentilating && active() && mode == Mode.AUTO;
    }

    @Nullable
    private static AirconVenterBlockEntity nearestVenter(ServerLevel level, BlockPos pos) {
        AirconVenterBlockEntity nearest = null;
        double best = Double.MAX_VALUE;
        ChunkPos centre = new ChunkPos(pos);
        for (int x = -CLIMATE_SCAN_CHUNK_RADIUS; x <= CLIMATE_SCAN_CHUNK_RADIUS; x++) {
            for (int z = -CLIMATE_SCAN_CHUNK_RADIUS; z <= CLIMATE_SCAN_CHUNK_RADIUS; z++) {
                if (!level.hasChunk(centre.x + x, centre.z + z)) {
                    continue;
                }
                ChunkAccess chunk = level.getChunk(centre.x + x, centre.z + z);
                for (BlockPos bePos : chunk.getBlockEntitiesPos()) {
                    if (chunk.getBlockEntity(bePos) instanceof AirconVenterBlockEntity venter) {
                        double d = bePos.distSqr(pos);
                        if (d < best) {
                            best = d;
                            nearest = venter;
                        }
                    }
                }
            }
        }
        return nearest;
    }

    /** Wrong supply voltage: smoke first, then failure. Returns true if the motor blew up. */
    private boolean tickStress(ServerLevel level, BlockPos pos) {
        float ratio = voltage / ratedVolts();
        float rise = 0f;
        if (ratio >= OVER_FAST) {
            rise = STRESS_FAST;
        } else if (ratio > OVER_SMOKE) {
            rise = STRESS_OVER;
        } else if (active() && voltage > DEAD_LINE_VOLTS && ratio < UNDER_STALL) {
            rise = STRESS_UNDER;
        }
        if (rise > 0f) {
            stress = Math.min(1f, stress + rise);
        } else {
            stress = Math.max(0f, stress - STRESS_RECOVER);
        }
        if (stress >= 1f) {
            explode(level, pos);
            return true;
        }
        if (stress > 0f && rise > 0f) {
            tickDamageSmoke(level, pos);
        }
        return false;
    }

    private void tickDamageSmoke(ServerLevel level, BlockPos pos) {
        int interval = Math.max(2, Math.round(24 * (1f - stress)) + 2);
        if ((level.getGameTime() + pos.hashCode()) % interval != 0) {
            return;
        }
        int count = 1 + Math.round(stress * 3);
        for (int i = 0; i < count; i++) {
            double x = pos.getX() + 0.5 + (level.random.nextDouble() - 0.5) * 0.8;
            double y = pos.getY() + 1.0;
            double z = pos.getZ() + 0.5 + (level.random.nextDouble() - 0.5) * 0.8;
            level.sendParticles(ParticleTypes.SMOKE, x, y, z, 0, 0.0, 0.02 + stress * 0.03, 0.0, 1.0);
        }
    }

    private void explode(ServerLevel level, BlockPos pos) {
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0, 0, 0, 0);
        level.playSound(null, pos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0f, 0.9f + level.random.nextFloat() * 0.2f);
        level.removeBlock(pos, false);
    }

    /**
     * The working exhaust out of this motor's fan face, as strong as the unit works, on every motor that works (see
     * {@link #updateFan}): cooling, slow white smoke rising (the heat taken out of the rooms); heating, cold pale air
     * sinking away (the heat taken out of the outside air).
     */
    private void tickExhaust(ServerLevel level, BlockPos pos, AirconMotorUnit lead) {
        if (drive <= 0f || lead.isPurging() || (lead.air == Air.COOL && lead.efficiency <= 0f)) {
            return;
        }
        boolean heating = lead.air == Air.HEAT;
        smokeCarry += SMOKE_MAX_PARTICLES_PER_TICK * drive;
        if ((level.getGameTime() + pos.hashCode()) % 4 != 0) {
            return;
        }
        int count = (int) smokeCarry;
        smokeCarry -= count;
        Direction front = frontSide();
        double push = 0.004 + fanSpeed / FAN_RPM * 0.05;
        for (int i = 0; i < count; i++) {
            double along = 0.5 + (level.random.nextDouble() - 0.5) * 0.5;
            double up = 0.5 + (level.random.nextDouble() - 0.5) * 0.5;
            double x = pos.getX() + 0.5 + front.getStepX() * 0.6 + (front.getAxis() == Direction.Axis.X ? 0 : (along - 0.5));
            double y = pos.getY() + up;
            double z = pos.getZ() + 0.5 + front.getStepZ() * 0.6 + (front.getAxis() == Direction.Axis.Z ? 0 : (along - 0.5));
            if (heating) {
                level.sendParticles(ParticleTypes.CLOUD, x, y, z, 0, front.getStepX() * push, -0.01, front.getStepZ() * push, 1.0);
            } else {
                level.sendParticles(CIOParticles.RADIATOR_SMOKE.get(), x, y, z, 0,
                        front.getStepX() * push, SMOKE_RISE_SPEED, front.getStepZ() * push, 1.0);
            }
        }
    }

    // --- sound ---

    public float humVolume() {
        return smoothedLoad <= 0.01f ? 0f : (0.2f + 0.8f * smoothedLoad) * 0.25f;
    }

    public float humPitch() {
        return smoothedLoad < 0.34f ? 0.75f : smoothedLoad < 0.67f ? 1.0f : 1.2f;
    }

    // --- goggles ---

    /** The name of the unit this block belongs to, read from its lead (client or server); null if the lead is not known. */
    @Nullable
    public MutableComponent leadTitle() {
        BlockPos lead = link.leadPos();
        Level level = owner.getLevel();
        if (lead == null || level == null || !level.isLoaded(lead)) {
            return null;
        }
        return level.getBlockEntity(lead) instanceof AirconMotorBottomInfo info ? info.unit().title() : null;
    }

    public void addTooltip(List<Component> tooltip, String titleKey, boolean assembledKnown) {
        if (isLinked()) {
            // A follower motor is an Auxiliary Cooling Unit of the line or stack its lead runs.
            ThermalTooltip.title(tooltip, "aircon.tier.auxiliary_cooling");
            MutableComponent unit = leadTitle();
            if (unit != null) {
                ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermal.tip.part_of", unit.getString());
            }
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.motor.linked");
            return;
        }
        tooltip.add(Component.literal("    ").append(title().withStyle(net.minecraft.ChatFormatting.WHITE))
                .append(Component.literal(" " + Math.round(ratedVolts()) + " V").withStyle(net.minecraft.ChatFormatting.GRAY)));
        boolean badLine = stress > 0f || isWrongVoltage();
        if (badLine) {
            ThermalTooltip.problem(tooltip, voltage < ratedVolts() ? "thermal.tip.motor.undervolt" : "thermal.tip.motor.overvolt");
        } else if (condition == Condition.PIPES_JOINED || condition == Condition.NO_HEATER
                || condition == Condition.OUTDOOR_INSIDE || condition == Condition.VOLTAGE_LOCKED) {
            ThermalTooltip.problem(tooltip, "thermal.tip.motor." + condition.name().toLowerCase(java.util.Locale.ROOT));
        } else if (condition != Condition.WRONG_VOLTAGE) {
            ThermalTooltip.line(tooltip, condition.needsCheck() ? ThermalTooltip.WARM
                            : condition == Condition.OFF || condition == Condition.NO_POWER ? ThermalTooltip.CALM
                            : condition.warm() ? ThermalTooltip.WARM : ThermalTooltip.COLD,
                    "thermal.tip.motor." + condition.name().toLowerCase(java.util.Locale.ROOT));
        }
        if (condition == Condition.HEAT_STRUGGLING) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.motor.struggle_share", Math.round(heatShare() * 100));
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.motor.struggle_aux");
        }
        if (isHeating() || isCooling()) {
            double cop = isHeating() ? copHeating() : copCooling();
            ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermal.tip.motor.cop", String.format("%.1f", cop),
                    formatTemp(outdoorC(), fahrenheit, false));
        }
        if (isAuxHeating()) {
            ThermalTooltip.line(tooltip, ThermalTooltip.WARM, "thermal.tip.motor.aux_on", Math.round(auxDuty * 100));
        }
        if (heaterCount() > 0) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.motor.heaters", heatersFed + heatersLimited,
                    heatersOwn + heatersOwnBad);
        }
        if (motors > 1 || inverters > 0) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.motor.line", motors, inverters,
                    Math.round(maxWatts() / 100f) / 10f);
        }
        if (sharedWith > 0) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.motor.shared", sharedWith);
        }
        if (isThermostatControlled()) {
            ThermalTooltip.followingThermostat(tooltip);
        }
    }

    // --- NBT ---

    public void write(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("SupplyTank", supplyTank.writeToNBT(registries, new CompoundTag()));
        tag.put("ReturnTank", returnTank.writeToNBT(registries, new CompoundTag()));
        tag.put("WaterTank", waterTank.writeToNBT(registries, new CompoundTag()));
        tag.putBoolean("On", on);
        tag.putByte("Mode", (byte) mode.ordinal());
        tag.putBoolean("Auto", mode == Mode.AUTO);
        tag.putFloat("SetpointC", setpointC);
        tag.putBoolean("Fahrenheit", fahrenheit);
        tag.putBoolean("SetpointChosen", setpointChosen);
        tag.putBoolean("SupplyEast", supplyEast);
        tag.putBoolean("AuxHeat", auxEnabled);
        tag.putBoolean("Turbo", turbo);
        tag.putInt("Boosting", boostingVenters);
        tag.putFloat("OutdoorC", outdoorC);
        tag.putFloat("Humidity", humidity);
        tag.putFloat("Frost", frost);
        tag.putInt("Defrost", defrostTicks);
        tag.putBoolean("OutdoorBlocked", outdoorBlocked);
        tag.putFloat("PumpHU", pumpHU);
        tag.putFloat("AuxHU", auxHU);
        tag.putFloat("AuxDuty", auxDuty);
        tag.putInt("HeatersFed", heatersFed);
        tag.putInt("HeatersLimited", heatersLimited);
        tag.putInt("HeatersOwn", heatersOwn);
        tag.putInt("HeatersOwnBad", heatersOwnBad);
        tag.putBoolean("Overridden", overridden);
        if (overridden) {
            tag.putBoolean("PanelOn", panelOn);
            tag.putByte("PanelMode", (byte) panelMode.ordinal());
            tag.putFloat("PanelSetpointC", panelSetpointC);
            tag.putBoolean("PanelSetpointChosen", panelSetpointChosen);
        }
        tag.putFloat("NaturalC", naturalC);
        tag.putByte("Condition", (byte) condition.ordinal());
        tag.putByte("Air", (byte) air.ordinal());
        tag.putBoolean("SupplyHot", supplyHot);
        tag.putInt("Purge", purgeTicks);
        tag.putByte("Season", (byte) season.ordinal());
        tag.putByte("WantAir", (byte) wantAir.ordinal());
        tag.putFloat("WantHU", wantHUNow);
        tag.putFloat("Drive", drive);
        tag.putFloat("Fan", fanSpeed);
        tag.putInt("VoltageIndex", voltageIndex);
        tag.putFloat("AppliedHU", appliedHU);
        tag.putFloat("Duty", duty);
        tag.putBoolean("AtLimit", atLimit);
        tag.putBoolean("Struggling", struggling);
        tag.putFloat("HeatHold", heatHoldHU);
        tag.putBoolean("Thermostat", isThermostatControlled());
        tag.putBoolean("Ventilating", ventilating);
        tag.putBoolean("VenterFound", venterFound);
        tag.putInt("FedVenters", fedVenterCount);
        tag.putInt("FedRooms", fedRoomCount);
        tag.putInt("SharedWith", sharedWith);
        tag.putInt("Motors", motors);
        tag.putInt("Inverters", inverters);
        tag.putFloat("Voltage", voltage);
        tag.putFloat("Efficiency", efficiency);
        tag.putFloat("SmoothedPerformance", smoothedPerformance);
        tag.putFloat("SmoothedLoad", smoothedLoad);
        tag.putFloat("Stress", stress);
        tag.putFloat("InsideC", insideC);
        tag.putFloat("OutsideC", outsideC);
        link.write(tag);
    }

    public void read(CompoundTag tag, HolderLookup.Provider registries) {
        supplyTank.readFromNBT(registries, tag.getCompound("SupplyTank"));
        returnTank.readFromNBT(registries, tag.getCompound("ReturnTank"));
        waterTank.readFromNBT(registries, tag.getCompound("WaterTank"));
        if (tag.contains("On")) {
            on = tag.getBoolean("On");
            mode = tag.contains("Mode") ? Mode.of(tag.getByte("Mode")) : tag.getBoolean("Auto") ? Mode.AUTO : Mode.COOL;
            setpointChosen = tag.getBoolean("SetpointChosen");
            setpointC = setpointChosen ? Mth.clamp(tag.getFloat("SetpointC"), MIN_SETPOINT_C, MAX_SETPOINT_C) : DEFAULT_SETPOINT_C;
            fahrenheit = tag.getBoolean("Fahrenheit");
            supplyEast = tag.getBoolean("SupplyEast");
            auxEnabled = !tag.contains("AuxHeat") || tag.getBoolean("AuxHeat");
            turbo = tag.getBoolean("Turbo");
            boostingVenters = tag.getInt("Boosting");
            voltageIndex = Mth.clamp(tag.getInt("VoltageIndex"), 0, VOLTS.length - 1);
            overridden = tag.getBoolean("Overridden");
            if (overridden) {
                panelOn = tag.getBoolean("PanelOn");
                panelMode = tag.contains("PanelMode") ? Mode.of(tag.getByte("PanelMode")) : tag.getBoolean("PanelAuto") ? Mode.AUTO : Mode.COOL;
                panelSetpointC = tag.getFloat("PanelSetpointC");
                panelSetpointChosen = tag.getBoolean("PanelSetpointChosen");
            }
        }
        appliedHU = tag.getFloat("AppliedHU");
        duty = tag.getFloat("Duty");
        outdoorC = tag.contains("OutdoorC") ? tag.getFloat("OutdoorC") : Float.NaN;
        humidity = tag.contains("Humidity") ? tag.getFloat("Humidity") : 0.5f;
        frost = tag.getFloat("Frost");
        defrostTicks = Math.min(tag.getInt("Defrost"), HeatPump.DEFROST_TICKS);
        outdoorBlocked = tag.getBoolean("OutdoorBlocked");
        pumpHU = tag.getFloat("PumpHU");
        auxHU = tag.getFloat("AuxHU");
        auxDuty = tag.getFloat("AuxDuty");
        heatersFed = tag.getInt("HeatersFed");
        heatersLimited = tag.getInt("HeatersLimited");
        heatersOwn = tag.getInt("HeatersOwn");
        heatersOwnBad = tag.getInt("HeatersOwnBad");
        air = Air.values()[Mth.clamp(tag.getByte("Air"), 0, Air.values().length - 1)];
        supplyHot = tag.getBoolean("SupplyHot");
        purgeTicks = Math.min(tag.getInt("Purge"), PURGE_TICKS);
        season = Air.values()[Mth.clamp(tag.getByte("Season"), 0, Air.values().length - 1)];
        wantAir = Air.values()[Mth.clamp(tag.getByte("WantAir"), 0, Air.values().length - 1)];
        wantHUNow = tag.getFloat("WantHU");
        drive = tag.getFloat("Drive");
        fanSpeed = tag.getFloat("Fan");
        atLimit = tag.getBoolean("AtLimit");
        struggling = tag.getBoolean("Struggling");
        heatHoldHU = tag.contains("HeatHold") ? tag.getFloat("HeatHold") : Float.NaN;
        thermostatControlled = tag.getBoolean("Thermostat");
        ventilating = tag.getBoolean("Ventilating");
        venterFound = tag.getBoolean("VenterFound");
        fedVenterCount = tag.getInt("FedVenters");
        fedRoomCount = tag.getInt("FedRooms");
        sharedWith = tag.getInt("SharedWith");
        motors = tag.contains("Motors") ? Math.max(1, tag.getInt("Motors")) : 1;
        inverters = tag.getInt("Inverters");
        voltage = tag.getFloat("Voltage");
        efficiency = tag.getFloat("Efficiency");
        smoothedPerformance = tag.getFloat("SmoothedPerformance");
        smoothedLoad = tag.getFloat("SmoothedLoad");
        stress = tag.getFloat("Stress");
        insideC = tag.contains("InsideC") ? tag.getFloat("InsideC") : Float.NaN;
        outsideC = tag.contains("OutsideC") ? tag.getFloat("OutsideC") : Float.NaN;
        naturalC = tag.contains("NaturalC") ? tag.getFloat("NaturalC") : Float.NaN;
        condition = Condition.of(tag.getByte("Condition"));
        link.read(tag);
        lineDirty = true;
    }
}
