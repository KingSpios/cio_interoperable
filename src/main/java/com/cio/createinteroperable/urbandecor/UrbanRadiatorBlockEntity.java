package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CIOFluids;
import com.cio.createinteroperable.CIOParticles;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.thermal.TemperatureMods;
import com.cio.createinteroperable.thermal.HeatLevel;
import com.cio.createinteroperable.thermal.ThermalTooltip;
import com.cio.createinteroperable.thermal.radiator.RadiatorValveNorthBlockEntity;
import com.cio.createinteroperable.thermal.steam.SteamHearth;
import com.cio.createinteroperable.thermal.steam.SteamHearths;
import com.cio.createinteroperable.thermal.climate.ClimateBalance;
import com.cio.createinteroperable.thermal.climate.ClimateRoom;
import com.cio.createinteroperable.thermal.climate.RoomClimates;
import com.cio.createinteroperable.thermal.climate.RoomMelt;
import com.cio.createinteroperable.thermal.climate.RoomReadout;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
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

/**
 * Turns Urban Decor's radiator into a small Steam Hearth: steam arrives through
 * a Create pipe on its back face, it burns that steam (no valve, no condensate,
 * so nothing to drain and nothing to clog), and it warms the room it stands in.
 * Attached by {@code UrbanRadiatorBlockMixin}.
 *
 * <p>Half a bare Multi Radiator run: up to {@link #MAX_STEAM_PER_TICK} mB/t of
 * steam, which is the HU/t it puts into its room ({@link RoomClimates}; the room
 * decides the temperature from its size and leaks). Its tier uses the Hearth's
 * curve on its own share of that maximum: how hard it works, never the room's
 * temperature. Ice melts and snow goes ({@link RoomMelt}), HOT and BLAZING smoke,
 * and cats lie beside it ({@link SteamHearth}).
 *
 * <p>The heat tier lives in {@link UrbanRadiators#HEAT_LEVEL}, which the mixin
 * adds to Urban Decor's block; CIO's own blockstate file picks the texture.
 */
public class UrbanRadiatorBlockEntity extends BlockEntity implements SteamHearth, IHaveGoggleInformation {
    /** Half a bare Multi Radiator run's 24 mB/t. */
    private static final int MAX_STEAM_PER_TICK = 12;
    private static final int TANK_CAPACITY_MB = 600;
    /** Same settling as the Hearth: the shown tier follows the real rate over about a second. */
    private static final float HEAT_FRACTION_SMOOTHING = 0.05f;

    private static final int MELT_SCAN_INTERVAL_TICKS = 10;

    private static final int SMOKE_INTERVAL_HOT_TICKS = 30;
    private static final int SMOKE_INTERVAL_BLAZING_TICKS = 8;

    private final FluidTank steamTank = new FluidTank(TANK_CAPACITY_MB) {
        @Override
        public boolean isFluidValid(FluidStack stack) {
            return stack.getFluid() == CIOFluids.STEAM_STILL.get();
        }

        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };

    private float heatFraction;
    private Set<BlockPos> roomCells = Set.of();
    private RoomReadout readout = RoomReadout.NONE;

    private final Map<BlockPos, Integer> meltExposureTicks = new HashMap<>();
    private long meltScanAtTick = -MELT_SCAN_INTERVAL_TICKS;

    public UrbanRadiatorBlockEntity(BlockPos pos, BlockState state) {
        super(CIOBlockEntities.URBAN_RADIATOR.get(), pos, state);
    }

    /** The steam buffer, on the back face only: the one place a pipe may join. */
    @Nullable
    public IFluidHandler steamHandler(@Nullable Direction side) {
        return side == UrbanFixtures.back(getBlockState()) ? steamTank : null;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, UrbanRadiatorBlockEntity radiator) {
        if (!(level instanceof ServerLevel serverLevel) || !state.hasProperty(UrbanRadiators.HEAT_LEVEL)) {
            return;
        }
        radiator.tick(serverLevel, state);
    }

    private void tick(ServerLevel serverLevel, BlockState state) {
        SteamHearths.add(this);

        // A thermostat in the room throttles the intake (renewed each second; lapses on its own).
        float throttle = serverLevel.getGameTime() < thermostatUntil ? thermostatThrottle : 1f;
        float want = MAX_STEAM_PER_TICK * throttle + drawCarry;
        int asked = (int) want;
        drawCarry = want - asked;
        int consumed = asked <= 0 ? 0 : steamTank.drain(asked, IFluidHandler.FluidAction.EXECUTE).getAmount();
        heatFraction += ((float) consumed / MAX_STEAM_PER_TICK - heatFraction) * HEAT_FRACTION_SMOOTHING;

        HeatLevel tier = RadiatorValveNorthBlockEntity.quantizeHeatTier(
                heatFraction, RoomClimates.isFreezingAt(serverLevel, worldPosition));
        if (state.getValue(UrbanRadiators.HEAT_LEVEL) != tier) {
            serverLevel.setBlock(worldPosition, state.setValue(UrbanRadiators.HEAT_LEVEL, tier), Block.UPDATE_ALL);
        }

        tickSmoke(serverLevel, tier);
        // The steam burned is this radiator's heat into its room (1 mB = 1 HU); the room decides the temperature.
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
                setChanged();
                BlockState current = getBlockState();
                serverLevel.sendBlockUpdated(worldPosition, current, current, Block.UPDATE_CLIENTS);
            }
        }
        if (TemperatureMods.present()) {
            tickIceSnowMelt(serverLevel, tier, room);
        }
    }

    private float thermostatThrottle = 1f;
    private long thermostatUntil;
    private float drawCarry;
    /** The thermostat throttle as the client knows it (NaN = no thermostat). */
    private float syncedThrottle = Float.NaN;

    @Override
    public double maxHeatHU() {
        return MAX_STEAM_PER_TICK;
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

    /** Steam burned per tick right now (smoothed) = the HU/t this radiator adds to its room. */
    @Override
    public double heatOutputHU() {
        return heatFraction * MAX_STEAM_PER_TICK;
    }

    /** Felt right at the panel: up to {@link ClimateBalance#SURFACE_MAX_C} at full output, fading out by {@link ClimateBalance#SURFACE_RADIUS}. */
    @Override
    public double surfaceOffsetC(BlockPos pos) {
        if (heatFraction <= 0.01f || isRemoved()) {
            return 0.0;
        }
        double distance = Vec3.atCenterOf(pos).distanceTo(Vec3.atCenterOf(worldPosition));
        if (distance >= ClimateBalance.SURFACE_RADIUS) {
            return 0.0;
        }
        return ClimateBalance.SURFACE_MAX_C * heatFraction * (1.0 - distance / ClimateBalance.SURFACE_RADIUS);
    }

    // --- Ice and snow ---

    private void tickIceSnowMelt(ServerLevel serverLevel, HeatLevel tier, ClimateRoom room) {
        long gameTime = serverLevel.getGameTime();
        if (gameTime - meltScanAtTick < MELT_SCAN_INTERVAL_TICKS) {
            return;
        }
        int elapsedTicks = meltScanAtTick < 0 ? MELT_SCAN_INTERVAL_TICKS : (int) (gameTime - meltScanAtTick);
        meltScanAtTick = gameTime;
        boolean surfaceHot = tier == HeatLevel.WARM || tier == HeatLevel.HOT
                || tier == HeatLevel.BLAZING;
        Set<BlockPos> meltedNear = surfaceHot && RoomMelt.nearMeltDue(gameTime, worldPosition, MELT_SCAN_INTERVAL_TICKS)
                ? RoomMelt.meltNear(serverLevel, List.of(worldPosition)) : Set.of();
        RoomMelt.meltRoom(serverLevel, room, meltedNear, meltExposureTicks, elapsedTicks);
    }

    // --- Particles ---

    /** A white puff above the radiator at HOT, thicker and faster at BLAZING. */
    private void tickSmoke(ServerLevel serverLevel, HeatLevel tier) {
        if (tier != HeatLevel.HOT && tier != HeatLevel.BLAZING) {
            return;
        }
        boolean blazing = tier == HeatLevel.BLAZING;
        int interval = blazing ? SMOKE_INTERVAL_BLAZING_TICKS : SMOKE_INTERVAL_HOT_TICKS;
        if ((serverLevel.getGameTime() + worldPosition.hashCode()) % interval != 0) {
            return;
        }
        int count = blazing ? 2 + serverLevel.random.nextInt(3) : 1;
        double riseSpeed = blazing ? 0.02 : 0.01;
        for (int i = 0; i < count; i++) {
            double x = worldPosition.getX() + 0.5 + (serverLevel.random.nextDouble() - 0.5) * 0.4;
            double y = worldPosition.getY() + 0.9;
            double z = worldPosition.getZ() + 0.5 + (serverLevel.random.nextDouble() - 0.5) * 0.4;
            serverLevel.sendParticles(CIOParticles.RADIATOR_SMOKE.get(), x, y, z, 0, 0.0, riseSpeed, 0.0, 1.0);
        }
    }

    // --- SteamHearth (cats, ambient temperature) ---

    @Override
    public HeatLevel getHeatTier() {
        BlockState state = getBlockState();
        return state.hasProperty(UrbanRadiators.HEAT_LEVEL)
                ? state.getValue(UrbanRadiators.HEAT_LEVEL) : HeatLevel.COLD;
    }

    @Override
    public Set<BlockPos> getRoomCache() {
        return roomCells;
    }

    @Override
    public List<BlockPos> getAllSegmentPositions() {
        return List.of(worldPosition);
    }

    /** A wall panel: cats lie on the floor around it, never on top. */
    @Override
    public boolean catsMayLieOnTop() {
        return false;
    }

    /** The 3x3 around the radiator on its own level. */
    @Override
    public List<BlockPos> preferredCatSpots() {
        List<BlockPos> spots = new ArrayList<>(8);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    spots.add(worldPosition.offset(dx, 0, dz));
                }
            }
        }
        return spots;
    }

    // --- Goggles ---

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        ThermalTooltip.title(tooltip, "thermal.steam_radiator");
        BlockState state = getBlockState();
        if (state.hasProperty(UrbanRadiators.HEAT_LEVEL)) {
            ThermalTooltip.surface(tooltip, state.getValue(UrbanRadiators.HEAT_LEVEL));
        }
        if (steamTank.isEmpty()) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.no_steam");
        }
        if (!isPlayerSneaking) {
            ThermalTooltip.sneakHint(tooltip);
            return true;
        }
        if (!Float.isNaN(syncedThrottle)) {
            ThermalTooltip.followingThermostat(tooltip);
        }
        readout.addGoggleLines(tooltip);
        return true;
    }

    // --- Persistence ---

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Steam", steamTank.writeToNBT(registries, new CompoundTag()));
        tag.putFloat("HeatFraction", heatFraction);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        steamTank.readFromNBT(registries, tag.getCompound("Steam"));
        heatFraction = tag.getFloat("HeatFraction");
        readout = RoomReadout.read(tag);
        float t = tag.contains("Thermostat") ? tag.getFloat("Thermostat") : -1f;
        syncedThrottle = t < 0 ? Float.NaN : t;
    }

    /** Heat and the room readout reach the client for the goggles. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("HeatFraction", heatFraction);
        readout.write(tag);
        tag.putFloat("Thermostat", Float.isNaN(syncedThrottle) ? -1f : syncedThrottle);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
