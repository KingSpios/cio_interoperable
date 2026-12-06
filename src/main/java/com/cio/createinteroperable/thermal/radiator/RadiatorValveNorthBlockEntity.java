package com.cio.createinteroperable.thermal.radiator;

import com.cio.createinteroperable.CIOFluids;
import com.cio.createinteroperable.CIOParticles;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.thermal.climate.ClimateBalance;
import com.cio.createinteroperable.thermal.climate.ClimateRoom;
import com.cio.createinteroperable.thermal.climate.RoomClimates;
import com.cio.createinteroperable.thermal.climate.RoomMelt;
import com.cio.createinteroperable.thermal.climate.RoomReadout;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.utility.CreateLang;
import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.catnip.animation.LerpedFloat.Chaser;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.cio.createinteroperable.thermal.HeatLevel;
import com.cio.createinteroperable.thermal.TemperatureMods;
import com.cio.createinteroperable.thermal.ThermalTooltip;
import com.cio.createinteroperable.thermal.steam.SteamHearth;
import com.cio.createinteroperable.thermal.steam.SteamHearths;
import com.cio.createinteroperable.thermal.steam.SteamValve;

/**
 * The steam-consuming, heat-producing half of a Multi Radiator — see
 * {@link RadiatorValveNorthBlock} for the shared FACING/shaft/capability
 * reasoning, and {@link RadiatorValveSouthBlockEntity} for the water-output
 * partner this hands condensate to every tick once assembled.
 * <p>
 * Deliberately reuses the exact valve/tank pattern already proven out on
 * {@link BrassHeaterBlockEntity}/{@link SteamOutletBlockEntity} — a
 * shaft-driven {@link #pointer} chasing 0..1, gating how much of the
 * buffered steam is actually burned per tick — rather than inventing a new
 * mechanic. What's genuinely new here:
 * <ul>
 *     <li>Does nothing at all until assembled (see {@link RadiatorAssembly})
 *     — a lone North block just sits inert.</li>
 *     <li>Whatever steam it actually burns each tick is forwarded 1:1 (mB
 *     steam -> mB water — a placeholder ratio, see TODO below) to the cached
 *     South partner via {@link RadiatorValveSouthBlockEntity#receiveCondensate},
 *     instead of just disappearing like Brass Heater's own consumption does.</li>
 * </ul>
 * <p>
 * HEAT_LEVEL tiering (pipe texture, smoke, cats) is the share of this run's
 * own maximum steam use: how hard it works, never the room's temperature.
 * The steam it burns (1 mB = 1 HU) goes to its room in
 * {@link RoomClimates}, which decides the temperature from the room's size
 * and leaks.
 */
public class RadiatorValveNorthBlockEntity extends KineticBlockEntity implements SteamHearth {
    /**
     * A bare 2x1 run (North+South, no middles) tops out at 24 mB/t at a fully
     * open valve. Deliberately scaled to real Create pipe throughput rather
     * than an arbitrary round number: a Mechanical Pump's actual mB/t is
     * {@code max(1, pumpRPM / 2)} (confirmed by reading
     * {@code FluidNetwork#tick}'s real {@code transferSpeed} calculation —
     * uncapped, but linear in RPM), so a typical early-game pump at 16 RPM
     * only ever delivers 8 mB/t no matter how much steam the boiler has
     * sitting available. The original 256/128 numbers assumed pipe
     * throughput that only shows up around 512+ RPM — this now lands
     * 16 RPM at a comfortable WARM (8/24 ≈ 33%), ~32 RPM at HOT, and
     * ~64 RPM (a modest early windmill/water wheel setup, not lategame
     * gearing) at BLAZING on a bare 2x1 run.
     */
    private static final int BASE_MAX_STEAM_CONSUMPTION_PER_TICK = 24;
    /** Each middle segment adds half the base amount, same 2:1 ratio as before, just at the new scale. */
    private static final int MAX_STEAM_CONSUMPTION_PER_MIDDLE = 12;
    private static final int TANK_CAPACITY_MB = 2000;
    /** How fast the displayed heat tier settles toward the real rate each tick — see #tick's use of it for why this exists at all. 0.05 ≈ mostly converged within a second. */
    private static final float HEAT_FRACTION_SMOOTHING = 0.05f;
    /** The radiator turns steam into water at a quarter the rate — 4 mB of steam makes 1 mB of water. */
    private static final float STEAM_TO_WATER_RATIO = 0.25f;

    private final FluidTank steamTank = new FluidTank(TANK_CAPACITY_MB) {
        @Override
        public boolean isFluidValid(FluidStack stack) {
            return stack.getFluid() == CIOFluids.STEAM_STILL.get();
        }
    };

    /** 0 = closed, 1 = open — see BrassHeaterBlockEntity#pointer for the exact chase mechanic. */
    private final LerpedFloat pointer = LerpedFloat.linear()
            .startWithValue(1)
            .chase(1, 0, Chaser.LINEAR);

    private float heatFraction = 0;

    @Nullable
    private BlockPos southPos;
    private List<BlockPos> middlePositions = List.of();

    /** The room's cells as of the last report (server side). Replaced wholesale, never mutated. */
    private Set<BlockPos> roomCells = Set.of();
    /** The room as the goggles show it; synced to the client. */
    private RoomReadout readout = RoomReadout.NONE;

    public RadiatorValveNorthBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** Called once by {@link RadiatorAssembly#tryAssemble} on a successful assembly. */
    public void setAssembledPartner(BlockPos southPos, List<BlockPos> middlePositions) {
        this.southPos = southPos.immutable();
        this.middlePositions = List.copyOf(middlePositions);
        // The run's blocks changed: its room re-floods from them on the next step.
        if (level != null) {
            RoomClimates.requestRescan(level, this);
        }
        setChanged();
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        // Purely speed-driven, same as Brass Heater — no manual UI needed.
    }

    @Override
    public void onSpeedChanged(float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
        pointer.forceNextSync();
        // Same real Steam Engine puff as SteamOutletBlockEntity's own valve —
        // see its onSpeedChanged for why this is #play (server-broadcast),
        // not #playAt (client-local no-op on a real server).
        if (level != null && !level.isClientSide) {
            AllSoundEvents.STEAM.play(level, null, worldPosition, 0.6f,
                    0.9f + level.random.nextFloat() * 0.2f);
        }
    }

    /** @return this run's max throughput at a fully open valve — 256 mB/t base, +128 mB/t per assembled middle segment. */
    private int maxSteamConsumptionPerTick() {
        return BASE_MAX_STEAM_CONSUMPTION_PER_TICK + middlePositions.size() * MAX_STEAM_CONSUMPTION_PER_MIDDLE;
    }

    /**
     * @return whether South's water buffer is completely full right now —
     * the "clogged" condition: with nowhere for fresh condensate to go, the
     * whole run stalls (see #tick, which forces heatFraction to 0 whenever
     * this is true) and reads as COLD/FREEZING via the usual
     * {@link #quantizeHeatTier} threshold, exactly like
     * an idle or unpowered radiator — until the water is drained, either by
     * South's own dripstone leak (see RadiatorValveSouthBlockEntity#drip) or
     * by piping it back to a real consumer.
     */
    private boolean isSouthWaterFull() {
        return southPos != null && level.getBlockEntity(southPos) instanceof RadiatorValveSouthBlockEntity southBe
                && southBe.isWaterFull();
    }

    @Override
    public void tick() {
        super.tick();
        // Same valve rule as the Steam Outlet (SteamValve: one full handle turn
        // = fully open), accumulated from the shaft's real rotation each tick.
        float speed = getSpeed();
        if (speed != 0) {
            pointer.chase(SteamValve.step(pointer.getValue(), speed), 1.0, Chaser.LINEAR);
        }
        pointer.tickChaser();

        if (level == null || level.isClientSide) {
            return;
        }

        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof RadiatorValveNorthBlock) || !state.getValue(RadiatorValveNorthBlock.ASSEMBLED)) {
            return;
        }
        SteamHearths.add(this);

        int maxConsumption = maxSteamConsumptionPerTick();
        float valvePosition = pointer.getValue();
        // A thermostat in the room throttles the valve's share further (renewed each second; lapses on its own).
        float throttle = level.getGameTime() < thermostatUntil ? thermostatThrottle : 1f;
        float want = valvePosition * throttle * maxConsumption + drawCarry;
        int desired = (int) want;
        drawCarry = want - desired;
        boolean clogged = isSouthWaterFull();

        float instantFraction = 0;
        if (desired > 0 && !clogged) {
            FluidStack drained = steamTank.drain(desired, IFluidHandler.FluidAction.EXECUTE);
            int consumed = drained.getAmount();
            instantFraction = (float) consumed / maxConsumption;

            // Water production stays tied to the real, instant amount consumed
            // this tick — that's genuine mass conservation, not something to
            // smooth. Only the DISPLAYED heat tier gets smoothed below.
            if (consumed > 0 && southPos != null
                    && level.getBlockEntity(southPos) instanceof RadiatorValveSouthBlockEntity southBe) {
                southBe.receiveCondensate(Math.round(consumed * STEAM_TO_WATER_RATIO));
            }
        }
        // Smoothed rather than assigned outright — a raw single-tick
        // consumed/max ratio flickers hard now that supply and demand sit
        // close together (see the RPM-based rescale): a pipe's flow landing
        // one tick late, or Create's own flow-establishment jitter, would
        // otherwise read as "zero steam this tick" and snap the whole radiator
        // to COLD, then back up next tick — the "flashing" symptom. This
        // settles toward the real rate over about a second instead of
        // reacting to single-tick noise, mirroring why Create's own BoilerData
        // averages water supply over a rolling window rather than trusting one
        // tick's fill() amount.
        heatFraction += (instantFraction - heatFraction) * HEAT_FRACTION_SMOOTHING;

        // Own thresholds now, deliberately NOT Brass Heater's shared
        // 0.25/0.65/0.88 curve — see #quantizeHeatTier's own doc for why.
        // Applied to the whole assembled run (self + every middle + South),
        // not just this block, since the tiered pipe texture (see
        // multi_radiator_*_warm/hot/blazing/freezing.json) is meant to read
        // as one continuous radiator glowing together.
        HeatLevel newTier = quantizeHeatTier(heatFraction, RoomClimates.isFreezingAt(level, worldPosition));
        applyHeatLevel(newTier);

        if (level instanceof ServerLevel serverLevel) {
            tickSmokeParticles(serverLevel, newTier);
            // The steam actually burned (smoothed) is this run's heat into the room: 1 mB = 1 HU. The room decides
            // the temperature; the tier above only says how hard the radiator works.
            ClimateRoom room = RoomClimates.report(serverLevel, this, heatOutputHU());
            roomCells = room.cells();
            if (serverLevel.getGameTime() % ClimateBalance.STEP_TICKS == 0) {
                RoomReadout fresh = RoomReadout.of(room);
                float throttleNow = thermostatThrottle();
                boolean throttleChanged = Float.isNaN(throttleNow) != Float.isNaN(syncedThrottle)
                        || (!Float.isNaN(throttleNow) && Math.abs(throttleNow - syncedThrottle) > 0.01f);
                if (fresh.differsFrom(readout) || throttleChanged) {
                    readout = fresh;
                    syncedThrottle = throttleNow;
                    sendData();
                }
            }
            if (TemperatureMods.present()) {
                tickIceSnowMelt(serverLevel, newTier, room);
            }
        }
    }

    /*
     * Tier thresholds: the share of this run's maximum steam use; a tier only says how hard the radiator works, what
     * the room reads comes from its heat budget (thermal/climate). BLAZING used to need exactly 1.0, which the smoothed
     * fraction (5 % of the gap a tick) never reaches in float (it sticks at 0.99999994), so a fully fed radiator read
     * HOT forever; now 25 / 60 / 90 %.
     */
    private static final float WARM_STEAM_FRACTION = 0.25f;
    private static final float HOT_STEAM_FRACTION = 0.6f;
    private static final float BLAZING_STEAM_FRACTION = 0.9f;

    /** The share of the valve's steam a thermostat allows (0..1), while {@link #thermostatUntil} lasts. */
    private float thermostatThrottle = 1f;
    private long thermostatUntil;
    /** Fractions of a mB carried between ticks, so a small throttled draw still averages out right. */
    private float drawCarry;

    @Override
    public double maxHeatHU() {
        return pointer.getValue() * maxSteamConsumptionPerTick();
    }

    @Override
    public void thermostatThrottle(float throttle, long until) {
        thermostatThrottle = Math.max(0f, Math.min(1f, throttle));
        thermostatUntil = until;
    }

    @Override
    public float thermostatThrottle() {
        return level != null && level.getGameTime() < thermostatUntil ? thermostatThrottle : Float.NaN;
    }

    /** @return the tier {@code fraction} (of this run's own max steam throughput, see {@link #maxSteamConsumptionPerTick}) lands in — COLD/FREEZING below {@link #WARM_STEAM_FRACTION}, same as Brass Heater's own low end. */
    public static HeatLevel quantizeHeatTier(float fraction, boolean coldBiome) {
        if (fraction < WARM_STEAM_FRACTION) {
            return coldBiome ? HeatLevel.FREEZING : HeatLevel.COLD;
        }
        if (fraction < HOT_STEAM_FRACTION) {
            return HeatLevel.WARM;
        }
        if (fraction < BLAZING_STEAM_FRACTION) {
            return HeatLevel.HOT;
        }
        return HeatLevel.BLAZING;
    }

    /** Steam burned per tick right now (smoothed) = the HU/t this run adds to its room. */
    public double heatOutputHU() {
        return heatFraction * maxSteamConsumptionPerTick();
    }

    /**
     * Felt right at the radiator's surface: up to {@link ClimateBalance#SURFACE_MAX_C} at full output, fading to 0
     * {@link ClimateBalance#SURFACE_RADIUS} blocks from the nearest segment. The room's own temperature is separate.
     */
    @Override
    public double surfaceOffsetC(BlockPos pos) {
        if (heatFraction <= 0.01f || isRemoved()) {
            return 0.0;
        }
        double distance = nearestSegmentDistance(pos);
        if (distance >= ClimateBalance.SURFACE_RADIUS) {
            return 0.0;
        }
        return ClimateBalance.SURFACE_MAX_C * heatFraction * (1.0 - distance / ClimateBalance.SURFACE_RADIUS);
    }

    /** The nearest of this run's own segments (self, every middle, South) to {@code pos}, block-centre distance. */
    private double nearestSegmentDistance(BlockPos pos) {
        Vec3 point = Vec3.atCenterOf(pos);
        double best = point.distanceTo(Vec3.atCenterOf(worldPosition));
        for (BlockPos middlePos : middlePositions) {
            best = Math.min(best, point.distanceTo(Vec3.atCenterOf(middlePos)));
        }
        if (southPos != null) {
            best = Math.min(best, point.distanceTo(Vec3.atCenterOf(southPos)));
        }
        return best;
    }

    // --- Ice/snow melting (rules in RoomMelt) ---

    /** How often the melt pass runs, ticks. */
    private static final int MELT_SCAN_INTERVAL_TICKS = 10;

    /** Exposure ticks per room ice position currently mid-melt; pruned as positions stop being ice. */
    private final Map<BlockPos, Integer> meltExposureTicks = new HashMap<>();
    private long meltScanComputedAtTick = -MELT_SCAN_INTERVAL_TICKS;

    /**
     * Ice and snow near a working radiator melt at once (its hot surface, any tier from WARM up); through the rest of
     * the room only while the ROOM is above 0 C. See {@link RoomMelt}.
     */
    private void tickIceSnowMelt(ServerLevel serverLevel, HeatLevel tier, ClimateRoom room) {
        long gameTime = serverLevel.getGameTime();
        if (gameTime - meltScanComputedAtTick < MELT_SCAN_INTERVAL_TICKS) {
            return;
        }
        int elapsedTicks = meltScanComputedAtTick < 0 ? MELT_SCAN_INTERVAL_TICKS
                : (int) (gameTime - meltScanComputedAtTick);
        meltScanComputedAtTick = gameTime;

        boolean surfaceHot = tier == HeatLevel.WARM || tier == HeatLevel.HOT
                || tier == HeatLevel.BLAZING;
        Set<BlockPos> meltedNear = surfaceHot && RoomMelt.nearMeltDue(gameTime, worldPosition, MELT_SCAN_INTERVAL_TICKS)
                ? RoomMelt.meltNear(serverLevel, getAllSegmentPositions()) : Set.of();
        RoomMelt.meltRoom(serverLevel, room, meltedNear, meltExposureTicks, elapsedTicks);
    }

    /**
     * Pushes {@code tier} onto this block's own HEAT_LEVEL (+ the 3
     * Cold-Sweat-only mirror booleans, see RadiatorValveNorthBlock#HEAT_WARM)
     * plus every cached middle position and the South partner — each is a
     * cheap no-op if already at that tier (same "always recheck, no-op
     * internally" pattern BrassHeaterBlockEntity#updateHeatLevelState uses).
     */
    private void applyHeatLevel(HeatLevel tier) {
        boolean warm = tier == HeatLevel.WARM;
        boolean hot = tier == HeatLevel.HOT;
        boolean blazing = tier == HeatLevel.BLAZING;

        BlockState selfState = getBlockState();
        if (selfState.getBlock() instanceof RadiatorValveNorthBlock
                && selfState.getValue(RadiatorValveNorthBlock.HEAT_LEVEL) != tier) {
            level.setBlockAndUpdate(worldPosition, selfState.setValue(RadiatorValveNorthBlock.HEAT_LEVEL, tier)
                    .setValue(RadiatorValveNorthBlock.HEAT_WARM, warm)
                    .setValue(RadiatorValveNorthBlock.HEAT_HOT, hot)
                    .setValue(RadiatorValveNorthBlock.HEAT_BLAZING, blazing));
        }
        for (BlockPos middlePos : middlePositions) {
            BlockState middleState = level.getBlockState(middlePos);
            if (middleState.getBlock() instanceof RadiatorMiddleBlock
                    && middleState.getValue(RadiatorMiddleBlock.HEAT_LEVEL) != tier) {
                level.setBlockAndUpdate(middlePos, middleState.setValue(RadiatorMiddleBlock.HEAT_LEVEL, tier)
                        .setValue(RadiatorMiddleBlock.HEAT_WARM, warm)
                        .setValue(RadiatorMiddleBlock.HEAT_HOT, hot)
                        .setValue(RadiatorMiddleBlock.HEAT_BLAZING, blazing));
            }
        }
        if (southPos != null) {
            BlockState southState = level.getBlockState(southPos);
            if (southState.getBlock() instanceof RadiatorValveSouthBlock
                    && southState.getValue(RadiatorValveSouthBlock.HEAT_LEVEL) != tier) {
                level.setBlockAndUpdate(southPos, southState.setValue(RadiatorValveSouthBlock.HEAT_LEVEL, tier)
                        .setValue(RadiatorValveSouthBlock.HEAT_WARM, warm)
                        .setValue(RadiatorValveSouthBlock.HEAT_HOT, hot)
                        .setValue(RadiatorValveSouthBlock.HEAT_BLAZING, blazing));
            }
        }
    }

    /**
     * @return this run's current HEAT_LEVEL (COLD if not actually assembled
     * right now) — read from the synced blockstate rather than a separate
     * cached field, same source {@link #applyHeatLevel} itself writes to.
     * Used by {@link CatSteamHearthGoal} to decide whether/how cats should be
     * attracted to this run at all right now.
     */
    @Override
    public HeatLevel getHeatTier() {
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof RadiatorValveNorthBlock) || !state.getValue(RadiatorValveNorthBlock.ASSEMBLED)) {
            return HeatLevel.COLD;
        }
        return state.getValue(RadiatorValveNorthBlock.HEAT_LEVEL);
    }

    /**
     * @return every physical segment of this assembled run (self, every
     * middle, South) — the blocks its room floods outward from. Empty (well, just self) until assembled. Used by
     * {@link CatSteamHearthGoal} to find lie-on-top/lie-beside candidate
     * positions.
     */
    @Override
    public List<BlockPos> getAllSegmentPositions() {
        List<BlockPos> segments = new ArrayList<>(middlePositions.size() + 2);
        segments.add(worldPosition);
        segments.addAll(middlePositions);
        if (southPos != null) {
            segments.add(southPos);
        }
        return segments;
    }

    /** The run's room cells as of its last report (see {@link RoomClimates}); replaced wholesale, never mutated. */
    @Override
    public Set<BlockPos> getRoomCache() {
        return roomCells;
    }

    /** @return the fraction (0..1) of maximum steam throughput actually being burned right now. */
    public float getHeatFraction() {
        return heatFraction;
    }

    /** How often (in ticks) a HOT run puffs — a lazier pace than BLAZING's. */
    private static final int SMOKE_INTERVAL_HOT_TICKS = 30;
    /** BLAZING puffs roughly 4x as often as HOT, matching the "even more, faster" ask. */
    private static final int SMOKE_INTERVAL_BLAZING_TICKS = 8;

    /**
     * Server-broadcast visual (see {@code ServerLevel#sendParticles}, same
     * mechanism {@link RadiatorValveSouthBlockEntity#drip} already uses for
     * its own dripstone particle) rather than a client-only
     * {@code level.addParticle} — this end is the only block in the run with
     * a BlockEntity that ticks at all (Middle has none, see
     * {@link RadiatorMiddleBlock}), but the whole assembled radiator should
     * visibly steam along its full length, not just this one block. Only the
     * server actually knows {@link #middlePositions}/{@link #southPos}, so it
     * broadcasts one puff per segment directly instead of relying on any of
     * that data being client-synced.
     * <p>
     * Same white {@code CIOParticles#RADIATOR_SMOKE} technique as before — a
     * steady trickle at HOT, thicker and faster-rising at BLAZING — just fired
     * at self + every middle + South instead of only self.
     */
    private void tickSmokeParticles(ServerLevel serverLevel, HeatLevel tier) {
        if (tier != HeatLevel.HOT && tier != HeatLevel.BLAZING) {
            return;
        }
        boolean blazing = tier == HeatLevel.BLAZING;
        long ticksSinceEpoch = serverLevel.getGameTime() + worldPosition.hashCode();
        int interval = blazing ? SMOKE_INTERVAL_BLAZING_TICKS : SMOKE_INTERVAL_HOT_TICKS;
        if (ticksSinceEpoch % interval != 0) {
            return;
        }
        int countPerSegment = blazing ? 2 + serverLevel.random.nextInt(3) : 1;
        double riseSpeed = blazing ? 0.02 : 0.01;

        puffAt(serverLevel, worldPosition, countPerSegment, riseSpeed);
        for (BlockPos middlePos : middlePositions) {
            puffAt(serverLevel, middlePos, countPerSegment, riseSpeed);
        }
        if (southPos != null) {
            puffAt(serverLevel, southPos, countPerSegment, riseSpeed);
        }
    }

    /**
     * count=0 on {@code sendParticles} means the xDist/yDist/zDist/speed
     * quartet is used as an exact velocity, not a random spread (confirmed by
     * reading {@code ClientPacketListener#handleParticleEvent}'s real source)
     * — so each call here spawns exactly one particle with a controlled
     * upward drift, same as the old client-side {@code addParticle} did, just
     * with the position jitter computed server-side instead.
     */
    private void puffAt(ServerLevel serverLevel, BlockPos pos, int count, double riseSpeed) {
        for (int i = 0; i < count; i++) {
            double x = pos.getX() + 0.5 + (serverLevel.random.nextDouble() - 0.5) * 0.4;
            double y = pos.getY() + 0.9;
            double z = pos.getZ() + 0.5 + (serverLevel.random.nextDouble() - 0.5) * 0.4;
            serverLevel.sendParticles(CIOParticles.RADIATOR_SMOKE.get(), x, y, z, 0, 0.0, riseSpeed, 0.0, 1.0);
        }
    }

    /**
     * @return this block's internal steam buffer when queried from directly
     * below — same convention BrassHeaterBlockEntity uses, and deliberately
     * NOT the FACING face (that's shaft/valve only): a pipe has to run in
     * from under the radiator, not out its exposed end or top.
     */
    @Nullable
    public IFluidHandler getSteamHandler(@Nullable Direction side) {
        if (side == Direction.DOWN) {
            return steamTank;
        }
        return null;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        ThermalTooltip.title(tooltip, "thermal.steam_hearth_inlet");
        BlockState state = getBlockState();
        boolean assembled = state.getBlock() instanceof RadiatorValveNorthBlock && state.getValue(RadiatorValveNorthBlock.ASSEMBLED);
        if (!assembled) {
            ThermalTooltip.problem(tooltip, "thermal.tip.hearth.unassembled");
        } else if (isSouthWaterFull()) {
            ThermalTooltip.problem(tooltip, "thermal.tip.hearth.clogged");
        }
        ThermalTooltip.surface(tooltip, state.getValue(RadiatorValveNorthBlock.HEAT_LEVEL));
        ThermalTooltip.valve(tooltip, pointer.getValue());
        if (pointer.getValue() > 0 && steamTank.isEmpty()) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.no_steam");
        }
        if (!isPlayerSneaking) {
            ThermalTooltip.sneakHint(tooltip);
            return true;
        }
        if (!Float.isNaN(syncedThrottle)) {
            ThermalTooltip.followingThermostat(tooltip);
        }
        if (assembled) {
            readout.addGoggleLines(tooltip);
        }
        return true;
    }

    /** The thermostat throttle as the client knows it (NaN = no thermostat). */
    private float syncedThrottle = Float.NaN;

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("SteamTank", steamTank.writeToNBT(registries, new CompoundTag()));
        tag.putFloat("HeatFraction", heatFraction);
        tag.put("Pointer", pointer.writeNBT());
        if (southPos != null) {
            tag.putLong("SouthPos", southPos.asLong());
            long[] middleLongs = new long[middlePositions.size()];
            for (int i = 0; i < middleLongs.length; i++) {
                middleLongs[i] = middlePositions.get(i).asLong();
            }
            tag.putLongArray("MiddlePositions", middleLongs);
        }
        if (clientPacket) {
            readout.write(tag);
            tag.putFloat("Thermostat", Float.isNaN(syncedThrottle) ? -1f : syncedThrottle);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        steamTank.readFromNBT(registries, tag.getCompound("SteamTank"));
        heatFraction = tag.getFloat("HeatFraction");
        pointer.readNBT(tag.getCompound("Pointer"), clientPacket);
        if (tag.contains("SouthPos")) {
            southPos = BlockPos.of(tag.getLong("SouthPos"));
            long[] middleLongs = tag.getLongArray("MiddlePositions");
            List<BlockPos> positions = new ArrayList<>(middleLongs.length);
            for (long middleLong : middleLongs) {
                positions.add(BlockPos.of(middleLong));
            }
            middlePositions = positions;
        }
        if (clientPacket) {
            readout = RoomReadout.read(tag);
            float t = tag.contains("Thermostat") ? tag.getFloat("Thermostat") : -1f;
            syncedThrottle = t < 0 ? Float.NaN : t;
        }
    }
}
