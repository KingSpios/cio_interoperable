package com.cio.createinteroperable.thermal.aircon;

import net.createmod.catnip.platform.CatnipServices;
import com.cio.createinteroperable.CIOFluids;
import com.cio.createinteroperable.CIOProperties;
import com.cio.createinteroperable.CIOValueBox;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.thermal.climate.ClimateBalance;
import com.cio.createinteroperable.thermal.climate.ClimateDevice;
import com.cio.createinteroperable.thermal.climate.ClimateRoom;
import com.cio.createinteroperable.thermal.climate.RoomParticles;
import com.cio.createinteroperable.thermal.climate.RoomClimates;
import com.cio.createinteroperable.thermal.climate.RoomReadout;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.IAirCurrentSource;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import com.simibubi.create.foundation.gui.AllIcons;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import com.cio.createinteroperable.thermal.aircon.client.AirconHumClient;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.cio.createinteroperable.thermal.TemperatureMods;
import com.cio.createinteroperable.thermal.ThermalTooltip;
import com.cio.createinteroperable.thermal.climate.RoomDemand;
import com.cio.createinteroperable.thermal.steam.CIOOpenPipeEffects;

/**
 * An Aircon Venter: a length of duct with a grille. Its two duct ends each have ONE role, never both:
 * <ul>
 *   <li>the SUPPLY end takes the line's conditioned air (cold air or hot air, whichever arrives) or steam, and nothing
 *   else, and never gives anything back;</li>
 *   <li>the RETURN end gives the spent air back (warm air after cooling, cool air after heating), and only into a pipe
 *   that holds no other fluid ({@link PipeContents}); it never takes anything in.</li>
 * </ul>
 * Which end supplies: the Create slider on the grille ({@link SupplyMode}: this end, the far end, or automatic). In
 * automatic, the HVAC line feeding it through its pipes says ({@link #assignSupplyFace}); failing that, the end air last
 * arrived through; failing that, the model's east end. So hot air only ever goes back up the pipe it is meant to, and
 * the pipes on a venter never see two fluids from it.
 * <p>
 * Per tick a venter takes up to {@link #DEMAND_PER_TICK} of supply air: half is blown into the room through the grille
 * (gone), half becomes return air. Cold air cools the room 1 HU per mB, hot air heats it 1 HU per mB, steam heats it
 * too ({@link #tickSteam}). Warm air blown from high up (a ceiling venter) reaches the room slowly: its heat eases in
 * over a few seconds per block of height ({@link #heatDescentTau}).
 * <p>
 * Venters side by side with the same orientation are one duct ({@link AirconVenterAssembly}): supply and return both
 * travel on downstream (away from the supply end), and the last venter gives the return out of its far end. An empty
 * hand shuts a venter ({@link CIOProperties#VENTER_CLOSED}): it takes and blows nothing, only passing air along a duct.
 * <p>
 * Also a Create {@link IAirCurrentSource}: the grille blows a real air current (pushes entities) while it works.
 */
public class AirconVenterBlockEntity extends SmartBlockEntity implements IAirCurrentSource, IHaveGoggleInformation, ClimateDevice {
    /** mB of supply air a venter takes per tick at full flow: half blown into the room, half turned into return air. */
    /** mB/t of supply air a venter takes wide open (1 mB = 1 HU/t). */
    public static final int DEMAND_PER_TICK = 50;
    private static final int BLOWN_PER_TICK = DEMAND_PER_TICK / 2;
    private static final int TANK_CAPACITY_MB = DEMAND_PER_TICK * 4;
    private static final float ACTIVITY_SMOOTHING = 0.08f;
    private static final float ACTIVITY_EPSILON = 0.01f;
    private static final float MAX_FAN_SPEED = 128f;
    private static final int AIR_CURRENT_REBUILD_INTERVAL = 8;
    private static final int ENTITY_SEARCH_INTERVAL = 5;
    private static final int EXTRA_PARTICLE_BASE_INTERVAL = 10;
    private static final int SUPPLY_GRACE_TICKS = 40;
    /** How long a face the air last came through stays the supply face in automatic, ticks. */
    private static final int LEARNED_HOLD_TICKS = 200;
    /** How long a line's word on the supply face holds without being renewed, ticks. */
    private static final int ASSIGNED_HOLD_TICKS = 60;

    /** Which duct end is the supply: the slider on the grille. */
    public enum SupplyMode implements INamedIconOptions {
        AUTO(AllIcons.I_REFRESH, "venter.supply.auto"),
        THIS_END(AllIcons.I_MTD_LEFT, "venter.supply.this_end"),
        FAR_END(AllIcons.I_MTD_RIGHT, "venter.supply.far_end");

        private final AllIcons icon;
        private final String key;

        SupplyMode(AllIcons icon, String key) {
            this.icon = icon;
            this.key = "createinteroperable." + key;
        }

        @Override
        public AllIcons getIcon() {
            return icon;
        }

        @Override
        public String getTranslationKey() {
            return key;
        }
    }

    private long lastSupplyTick = Long.MIN_VALUE / 2;

    /** Supply air waiting to be used: cold air or hot air, one at a time. */
    private final FluidTank supplyTank = new FluidTank(TANK_CAPACITY_MB) {
        @Override
        public boolean isFluidValid(FluidStack stack) {
            return PipeContents.isAir(stack.getFluid());
        }
    };
    /** Spent air waiting to go back. */
    private final FluidTank returnTank = new FluidTank(TANK_CAPACITY_MB) {
        @Override
        public boolean isFluidValid(FluidStack stack) {
            return PipeContents.isAir(stack.getFluid());
        }
    };
    /** Steam piped into the supply end: a venter on a steam line is a heater. */
    private final FluidTank steamIntake = new FluidTank(STEAM_TANK_MB) {
        @Override
        public boolean isFluidValid(FluidStack stack) {
            return stack.getFluid() == CIOFluids.STEAM_STILL.get();
        }
    };

    private static final int STEAM_VENTED_PER_TICK = 48;
    private static final int STEAM_TANK_MB = STEAM_VENTED_PER_TICK * 4;
    private static final int STEAM_PUFF_INTERVAL_TICKS = 5;
    private float steamActivity = 0f;

    private final AirCurrent airCurrent = new AirCurrent(this);
    private int airCurrentCooldown = 0;
    private int entitySearchCooldown = 0;

    private boolean clogged = false;
    /** 0..1: how much of {@link #DEMAND_PER_TICK} of cold air the venter used, smoothed. */
    private float activity = 0f;
    /** 0..1: the same for hot air. */
    private float hotActivity = 0f;
    /** Its room's EFFECTS setting (the zone thermostat's), refreshed each second and synced for Create's air-flow particle. */
    private RoomParticles particles = RoomParticles.FULL;
    /** Heat that has reached the room so far, HU/t (eases toward what the hot air brings, see {@link #heatDescentTau}). */
    private float heatDelivered = 0f;
    /** Air blocks below the grille's open cell down to the floor (for a downward vent), refreshed now and then. */
    private int dropBlocks = 0;
    private long dropScanTick = Long.MIN_VALUE / 2;
    private int chainLength = 1;
    private int chainIndexFromWest = 0;

    private ScrollOptionBehaviour<SupplyMode> supplyMode;
    /** Automatic: the face the feeding line named, and until when. */
    @Nullable
    private Direction assignedFace;
    private long assignedUntil;
    /** Automatic: the face air last arrived through, and when. */
    @Nullable
    private Direction learnedFace;
    private long learnedTick = Long.MIN_VALUE / 2;
    /** The supply face as last decided (synced, for the goggles). */
    @Nullable
    private Direction supplyFaceSynced;

    private final DuctFace[] ductFaces = new DuctFace[6];

    public AirconVenterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        supplyMode = new ScrollOptionBehaviour<>(SupplyMode.class, Lang.component("venter.supply"), this, supplySlot());
        behaviours.add(supplyMode);
    }

    // --- the slider: a small box on the grille, near the model's east (this) end ---

    private static CIOValueBox supplySlot() {
        return new CIOValueBox(13.0, -0.05, 8.0, Direction.DOWN, 4 / 16f, AirconVenterBlockEntity::orient).fromAnySide();
    }

    /** A model point (authored grille-down at FACING=NORTH) in the world, for any orientation. */
    private static Vec3 orient(BlockState state, Vec3 point) {
        if (!(state.getBlock() instanceof AirconVenterBlock)) {
            return point;
        }
        Direction vent = AirconVenterBlock.ventOf(state);
        Direction east = AirconVenterBlock.rotate(Direction.EAST, state.getValue(AirconVenterBlock.FACING));
        Vec3 e = Vec3.atLowerCornerOf(east.getNormal());
        Vec3 u = Vec3.atLowerCornerOf(vent.getOpposite().getNormal());
        Vec3 s = e.cross(u);
        double dx = point.x - 0.5, dy = point.y - 0.5, dz = point.z - 0.5;
        return new Vec3(0.5, 0.5, 0.5).add(e.scale(dx)).add(u.scale(dy)).add(s.scale(dz));
    }

    // --- faces ---

    public Direction ventSide() {
        return AirconVenterBlock.ventOf(getBlockState());
    }

    private Direction modelEast() {
        BlockState state = getBlockState();
        return AirconVenterBlock.rotate(Direction.EAST, state.hasProperty(AirconVenterBlock.FACING) ? state.getValue(AirconVenterBlock.FACING) : Direction.NORTH);
    }

    private boolean isDuct(Direction side) {
        Direction east = modelEast();
        return side == east || side == east.getOpposite();
    }

    public boolean isClosed() {
        BlockState state = getBlockState();
        return state.hasProperty(CIOProperties.VENTER_CLOSED) && state.getValue(CIOProperties.VENTER_CLOSED);
    }

    /** The air the feeding unit is sending now (true = hot), and until when that word holds. */
    private boolean assignedHot;
    private long assignedAirUntil;

    /**
     * Called by the HVAC line feeding this venter (each second): it is sending {@code hot} air. An empty venter then
     * knows which way to set its damper (it used to guess cold, and shut on a room that wanted heat), and air of the
     * other kind still standing in it is stale and goes.
     */
    public void assignAir(boolean hot, long gameTime) {
        assignedHot = hot;
        assignedAirUntil = gameTime + ASSIGNED_HOLD_TICKS;
    }

    /** An HVAC unit's purge reached this venter: drop all held air; {@code hot} air comes next. */
    public void purgeAir(boolean hot, long gameTime) {
        assignAir(hot, gameTime);
        supplyTank.setFluid(FluidStack.EMPTY);
        returnTank.setFluid(FluidStack.EMPTY);
        if (damper < DAMPER_CLOSED && !isClosed()) {
            damper = DAMPER_CLOSED; // reopen enough to take the new air straight away; the room decides the rest
        }
        setChanged();
    }

    /** Whether the air this venter works with is hot: what it holds, else what its unit said is coming. */
    private boolean airIsHot() {
        if (!supplyTank.isEmpty()) {
            return PipeContents.same(supplyTank.getFluid().getFluid(), CIOFluids.HOT_AIR_STILL.get());
        }
        return level != null && level.getGameTime() < assignedAirUntil && assignedHot;
    }

    /** Called by the HVAC line feeding this venter (each second): its supply comes through {@code face}. */
    public void assignSupplyFace(Direction face, long gameTime) {
        if (isDuct(face)) {
            assignedFace = face;
            assignedUntil = gameTime + ASSIGNED_HOLD_TICKS;
        }
    }

    /** The duct end the supply comes in through, or null in automatic before anything has been heard. */
    @Nullable
    public Direction supplyFace() {
        SupplyMode mode = supplyMode == null ? SupplyMode.AUTO : supplyMode.get();
        Direction east = modelEast();
        if (mode == SupplyMode.THIS_END) {
            return east;
        }
        if (mode == SupplyMode.FAR_END) {
            return east.getOpposite();
        }
        long now = level == null ? 0 : level.getGameTime();
        if (assignedFace != null && now < assignedUntil && isDuct(assignedFace)) {
            return assignedFace;
        }
        if (learnedFace != null && now - learnedTick < LEARNED_HOLD_TICKS && isDuct(learnedFace)) {
            return learnedFace;
        }
        return null;
    }

    /** The supply face, or the model's east end when nothing decides it yet. */
    private Direction supplyFaceOrDefault() {
        Direction face = supplyFace();
        return face != null ? face : modelEast();
    }

    /** The return (downstream) end. */
    private Direction returnFace() {
        return supplyFaceOrDefault().getOpposite();
    }

    private boolean isReceivingSupply() {
        return level != null && level.getGameTime() - lastSupplyTick <= SUPPLY_GRACE_TICKS;
    }

    /**
     * Takes supply air or steam in through {@code side}. In automatic before a supply face is known, either end takes
     * it and becomes the supply end.
     */
    private int acceptSupply(Direction side, FluidStack resource, IFluidHandler.FluidAction action) {
        if (resource.isEmpty() || level == null) {
            return 0;
        }
        Direction supply = supplyFace();
        if (supply != null ? side != supply : !isDuct(side)) {
            return 0;
        }
        if ((isClosed() || damper < DAMPER_CLOSED) && !relaysOn) {
            return 0; // shut: the air flows on to the next venter down the pipe
        }
        int filled;
        if (steamIntake.isFluidValid(resource)) {
            filled = steamIntake.fill(resource, action);
        } else if (PipeContents.isAir(resource.getFluid())) {
            filled = supplyTank.fill(resource, action);
        } else {
            return 0;
        }
        if (filled > 0 && action.execute()) {
            lastSupplyTick = level.getGameTime();
            if (supply == null) {
                learnedFace = side;
                learnedTick = lastSupplyTick;
            } else if (side == learnedFace) {
                learnedTick = lastSupplyTick;
            }
        }
        return filled;
    }

    /** Gives return air out through {@code side}: only the return end, only into a pipe holding no other fluid. */
    private FluidStack giveReturn(Direction side, int maxDrain, IFluidHandler.FluidAction action) {
        if (level == null || returnTank.isEmpty() || side != returnFace() || supplyFace() == null) {
            return FluidStack.EMPTY;
        }
        if (PipeContents.carriesOther(level, worldPosition, side, returnTank.getFluid().getFluid())) {
            return FluidStack.EMPTY;
        }
        return returnTank.drain(maxDrain, action);
    }

    /** One duct end as Create sees it; its role is decided per call. */
    private final class DuctFace implements IFluidHandler {
        private final Direction side;

        DuctFace(Direction side) {
            this.side = side;
        }

        @Override
        public int getTanks() {
            return 2;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return tank == 0 ? supplyTank.getFluid() : returnTank.getFluid();
        }

        @Override
        public int getTankCapacity(int tank) {
            return TANK_CAPACITY_MB;
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return tank == 0 && (PipeContents.isAir(stack.getFluid()) || steamIntake.isFluidValid(stack));
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return acceptSupply(side, resource, action);
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            if (returnTank.isEmpty() || !PipeContents.same(resource.getFluid(), returnTank.getFluid().getFluid())) {
                return FluidStack.EMPTY;
            }
            return giveReturn(side, resource.getAmount(), action);
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            return giveReturn(side, maxDrain, action);
        }
    }

    @Nullable
    public IFluidHandler getFluidHandler(@Nullable Direction side) {
        if (side == null || !(getBlockState().getBlock() instanceof AirconVenterBlock) || !isDuct(side)) {
            return null;
        }
        DuctFace face = ductFaces[side.get3DDataValue()];
        if (face == null) {
            face = new DuctFace(side);
            ductFaces[side.get3DDataValue()] = face;
        }
        return face;
    }

    private boolean isVentObstructed() {
        BlockPos frontPos = worldPosition.relative(ventSide());
        BlockState frontState = level.getBlockState(frontPos);
        return !frontState.getCollisionShape(level, frontPos).isEmpty();
    }

    private void applyChainedState(boolean active) {
        BlockState state = getBlockState();
        if (state.getBlock() instanceof AirconVenterBlock && state.getValue(AirconVenterBlock.ASSEMBLED) != active) {
            level.setBlockAndUpdate(worldPosition, state.setValue(AirconVenterBlock.ASSEMBLED, active));
        }
    }

    /** This venter passes air along a duct (it has a chain neighbour downstream): it may take air even while shut. */
    private boolean relaysOn;

    @Override
    public void tick() {
        super.tick();
        if (level == null) {
            return;
        }
        // Never tick the air current at speed 0: Create's AirCurrent#tick dereferences a direction only set while moving.
        if (airCurrentCooldown-- <= 0) {
            airCurrentCooldown = AIR_CURRENT_REBUILD_INTERVAL;
            airCurrent.rebuild();
        }
        if (getSpeed() != 0) {
            airCurrent.tick();
        }
        if (level.isClientSide) {
            tickHum(Math.max(activity, hotActivity));
            return;
        }
        if ((level.getGameTime() + worldPosition.hashCode()) % 20 == 0) {
            ClimateRoom room = climateRoom();
            particles = room == null ? RoomParticles.FULL : room.particles(level.getGameTime());
        }
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof AirconVenterBlock)) {
            return;
        }
        AirconVenterAssembly.ChainInfo chainInfo = AirconVenterAssembly.computeChainInfo(level, worldPosition, state);
        chainLength = chainInfo.length();
        chainIndexFromWest = chainInfo.indexFromWest();
        boolean chainActive = chainInfo.isActive();
        applyChainedState(chainActive);
        clogged = isVentObstructed();
        boolean closed = isClosed();

        Direction downstream = returnFace();
        AirconVenterBlockEntity next = chainActive ? chainNeighbour(downstream, state) : null;
        relaysOn = next != null;
        Direction supplyNow = supplyFace();
        if (supplyNow != supplyFaceSynced) {
            supplyFaceSynced = supplyNow;
        }

        float instantCold = 0f, instantHot = 0f;
        if (!supplyTank.isEmpty() && level.getGameTime() < assignedAirUntil
                && PipeContents.same(supplyTank.getFluid().getFluid(), CIOFluids.HOT_AIR_STILL.get()) != assignedHot) {
            supplyTank.setFluid(FluidStack.EMPTY); // stale air of the other kind: the unit has turned round
        }
        tickDamper();
        if (!clogged && !closed && !supplyTank.isEmpty()) {
            FluidStack supply = supplyTank.getFluid();
            boolean hot = PipeContents.same(supply.getFluid(), CIOFluids.HOT_AIR_STILL.get());
            // Fractional demand carried over, so a small room's few HU/t are metered exactly.
            takeCarry = Math.min(takeCarry + DEMAND_PER_TICK * damper, DEMAND_PER_TICK + 1f);
            int take = Math.min((int) takeCarry, supplyTank.getFluidAmount());
            takeCarry -= take;
            // Half the air goes into the room; the other half comes back as return air, if there is room for it.
            int blown = Math.min(take, Math.round(BLOWN_PER_TICK * damper));
            int converted = take - blown;
            Fluid spent = hot ? CIOFluids.COLD_AIR_STILL.get() : CIOFluids.HOT_AIR_STILL.get();
            int returned = hot ? converted / 2 : converted * 2;
            if (!returnTank.isEmpty() && !PipeContents.same(returnTank.getFluid().getFluid(), spent)) {
                returnTank.drain(returnTank.getFluidAmount(), IFluidHandler.FluidAction.EXECUTE); // the old kind: let it go
            }
            // Return air the return pipes can't take right now is let out at the grille: it never holds back the air the
            // room gets (cooling returns twice the air it converts, more than a return pipe carries for many venters).
            int room = returnTank.getCapacity() - returnTank.getFluidAmount();
            returned = Math.min(returned, room);
            int used = blown + converted;
            if (used > 0) {
                supplyTank.drain(used, IFluidHandler.FluidAction.EXECUTE);
                if (returned > 0) {
                    returnTank.fill(new FluidStack(spent, returned), IFluidHandler.FluidAction.EXECUTE);
                }
            }
            float instant = used / (float) DEMAND_PER_TICK;
            if (hot) {
                instantHot = instant;
            } else {
                instantCold = instant;
            }
        }
        // A duct: whatever is left (all of it while shut) moves on downstream with the return air.
        if (next != null) {
            pushTo(next, supplyTank, downstream);
            pushTo(next, returnTank, null);
        }
        activity += (instantCold - activity) * ACTIVITY_SMOOTHING;
        hotActivity += (instantHot - hotActivity) * ACTIVITY_SMOOTHING;
        if (activity < ACTIVITY_EPSILON / 4) {
            activity = 0f;
        }
        if (hotActivity < ACTIVITY_EPSILON / 4) {
            hotActivity = 0f;
        }
        tickHeatDescent();
        tickSteam(state, closed, next, downstream);

        if (level instanceof ServerLevel roomLevel) {
            tickRoom(roomLevel);
        }
        if ((level.getGameTime() & 3) == 0) {
            notifyUpdate();
        }
        float blowing = Math.max(activity, hotActivity);
        if (blowing > ACTIVITY_EPSILON && level instanceof ServerLevel serverLevel) {
            if (entitySearchCooldown-- <= 0) {
                entitySearchCooldown = ENTITY_SEARCH_INTERVAL;
                airCurrent.findEntities();
            }
            tickExtraParticles(serverLevel, blowing, hotActivity > activity);
        }
    }

    @Nullable
    private AirconVenterBlockEntity chainNeighbour(Direction toward, BlockState self) {
        BlockPos pos = worldPosition.relative(toward);
        if (!AirconVenterAssembly.sameOrientation(level.getBlockState(pos), self)) {
            return null;
        }
        return level.getBlockEntity(pos) instanceof AirconVenterBlockEntity venter ? venter : null;
    }

    /**
     * Moves what is in {@code tank} into the next venter of the duct: supply air into its supply (the next venter is
     * fed through the face towards this one), return air into its return air.
     */
    private void pushTo(AirconVenterBlockEntity next, FluidTank tank, @Nullable Direction downstream) {
        if (tank.isEmpty()) {
            return;
        }
        FluidStack stack = tank.getFluid().copy();
        int moved;
        if (downstream != null) {
            next.assignSupplyFace(downstream.getOpposite(), level.getGameTime());
            moved = next.supplyTank.fill(stack, IFluidHandler.FluidAction.EXECUTE);
            if (moved > 0) {
                next.lastSupplyTick = level.getGameTime();
            }
        } else {
            if (!next.returnTank.isEmpty() && !PipeContents.same(next.returnTank.getFluid().getFluid(), stack.getFluid())) {
                return;
            }
            moved = next.returnTank.fill(stack, IFluidHandler.FluidAction.EXECUTE);
        }
        if (moved > 0) {
            tank.drain(moved, IFluidHandler.FluidAction.EXECUTE);
        }
    }

    // --- warm air from above takes its time ---

    /**
     * Heat from hot air eases into the room over {@code 20 + 40 x height} ticks, height = the air blocks under a
     * downward grille down to the floor (a few seconds for a ceiling venter, almost at once for a floor or wall one).
     * Cold air sinks, so cooling is never delayed. Steam heat is not delayed either (it is let out like a loose pipe).
     */
    private double heatDescentTau() {
        return 20.0 + 40.0 * dropBlocks;
    }

    private void tickHeatDescent() {
        long now = level.getGameTime();
        if (now - dropScanTick >= 100) {
            dropScanTick = now;
            dropBlocks = 0;
            if (ventSide() == Direction.DOWN) {
                BlockPos below = worldPosition.below();
                for (int i = 0; i < 8; i++) {
                    BlockState s = level.getBlockState(below);
                    if (!s.getCollisionShape(level, below).isEmpty()) {
                        break;
                    }
                    dropBlocks++;
                    below = below.below();
                }
                dropBlocks = Math.max(0, dropBlocks - 1); // standing room: the first blocks under the grille don't count
            }
        }
        float arriving = hotActivity * DEMAND_PER_TICK;
        heatDelivered += (float) ((arriving - heatDelivered) / heatDescentTau());
        if (arriving <= 0f && heatDelivered < 0.05f) {
            heatDelivered = 0f;
        }
    }

    /** Whether warm air from this venter is still on its way down (for the goggles). */
    public boolean heatStillSinking() {
        return hotActivity * DEMAND_PER_TICK - heatDelivered > 1f && dropBlocks > 0;
    }

    /** Client: asks for this venter's share of the capped aircon hum. */
    private void tickHum(float activity) {
        if (activity <= ACTIVITY_EPSILON) {
            return;
        }
        float pitch = 0.8f + 0.2f * activity;
        float volume = 0.2f + 0.5f * activity;
        BlockPos pos = worldPosition;
        CatnipServices.PLATFORM.executeOnClientOnly(() -> () -> AirconHumClient.request(pos, volume, pitch));
    }

    /** Vanilla particles blown out of the grille, denser and faster with the flow (Create's own air-flow particle ignores velocity). */
    private void tickExtraParticles(ServerLevel serverLevel, float activity, boolean warm) {
        long ticksSinceEpoch = serverLevel.getGameTime() + worldPosition.hashCode();
        int interval = Math.max(1, Math.round(EXTRA_PARTICLE_BASE_INTERVAL / Math.max(activity, 0.05f)));
        if (ticksSinceEpoch % interval != 0) {
            return;
        }
        int count = RoomParticles.scaled(1 + Math.round(activity * 3), particles.venters, serverLevel.random);
        double speed = 0.03 + activity * 0.06;
        Direction vent = ventSide();
        for (int i = 0; i < count; i++) {
            double x = worldPosition.getX() + 0.5 + vent.getStepX() * 0.45 + (vent.getStepX() == 0 ? (serverLevel.random.nextDouble() - 0.5) * 0.4 : 0);
            double y = worldPosition.getY() + 0.5 + vent.getStepY() * 0.45 + (vent.getStepY() == 0 ? (serverLevel.random.nextDouble() - 0.5) * 0.4 : 0);
            double z = worldPosition.getZ() + 0.5 + vent.getStepZ() * 0.45 + (vent.getStepZ() == 0 ? (serverLevel.random.nextDouble() - 0.5) * 0.4 : 0);
            serverLevel.sendParticles(warm ? ParticleTypes.WHITE_ASH : ParticleTypes.CLOUD, x, y, z, 0,
                    vent.getStepX() * speed, vent.getStepY() * speed, vent.getStepZ() * speed, 1.0);
        }
    }

    /**
     * Heating with steam: burns up to {@link #STEAM_VENTED_PER_TICK} of piped steam and lets it out through the grille
     * like a loose pipe end, then hands what is left down the duct. A clogged or shut vent burns nothing.
     */
    private void tickSteam(BlockState state, boolean closed, @Nullable AirconVenterBlockEntity next, Direction downstream) {
        float instant = 0f;
        if (!clogged && !closed) {
            FluidStack burnt = steamIntake.drain(STEAM_VENTED_PER_TICK, IFluidHandler.FluidAction.EXECUTE);
            instant = burnt.getAmount() / (float) STEAM_VENTED_PER_TICK;
        }
        if (next != null && !steamIntake.isEmpty()) {
            int moved = next.steamIntake.fill(steamIntake.getFluid().copy(), IFluidHandler.FluidAction.EXECUTE);
            steamIntake.drain(moved, IFluidHandler.FluidAction.EXECUTE);
        }
        steamActivity += (instant - steamActivity) * ACTIVITY_SMOOTHING;
        if (instant > 0f && steamActivity < ACTIVITY_EPSILON) {
            steamActivity = ACTIVITY_EPSILON * 2;
        }
        if (steamActivity > ACTIVITY_EPSILON && level instanceof ServerLevel serverLevel
                && (serverLevel.getGameTime() + worldPosition.hashCode()) % STEAM_PUFF_INTERVAL_TICKS == 0
                && RoomParticles.scaled(1, particles.venters, serverLevel.random) > 0) {
            CIOOpenPipeEffects.ventAt(serverLevel, worldPosition, ventSide(), steamActivity);
        }
    }

    public boolean isVentingSteam() {
        return steamActivity > ACTIVITY_EPSILON;
    }

    // --- Damper: one set temperature for every venter on a line ---

    private static final float DAMPER_CLOSED = 0.01f;
    private static final float DAMPER_SMOOTHING = 0.1f;
    private static final int THERMOSTAT_HOLD_TICKS = 60;

    private float damper = 1f;
    private float takeCarry;
    private float thermostatC = Float.NaN;
    private long thermostatUntil = 0;

    /** Called by the line that feeds this venter while it runs AUTO: every venter on one line works to one set temperature. */
    public void assignThermostat(float setpointC, long gameTime) {
        thermostatC = setpointC;
        thermostatUntil = gameTime + THERMOSTAT_HOLD_TICKS;
    }

    // --- Metering: the room's exact need, from its thermostat or worked out here (see RoomDemand) ---

    /** Outside air to let in and conditioned air to take, HU/t each, signed (+ heat); and until when. */
    private double meterOutsideHU, meterAirHU;
    private long meterUntil;
    /** The metering came from a thermostat (else this venter works it out itself for its unit's AUTO). */
    private boolean meterFromThermostat;

    /**
     * Called by the room's thermostat each second with this venter's share of the room's plan
     * ({@link RoomDemand.Plan#outsidePerVenter()}, {@link RoomDemand.Plan#airPerVenter()}): it lets in exactly that
     * much outside air and takes exactly that much conditioned air, when the air its unit makes is that kind.
     */
    public void meter(double outsideHU, double airHU, long until) {
        meterOutsideHU = outsideHU;
        meterAirHU = airHU;
        meterUntil = until;
        meterFromThermostat = true;
    }

    /** Whether this venter can take part in a room's plan: open and not blocked. */
    public boolean canMeter() {
        return !clogged && !isClosed();
    }

    private boolean metered() {
        return level != null && level.getGameTime() < meterUntil;
    }

    /**
     * The conditioned air this venter is asking for, HU/t, signed (+ heat, - cooling); 0 when nothing meters it. The
     * HVAC unit feeding it makes the sum of its venters' calls.
     */
    public double callHU() {
        if (!metered() || !canMeter()) {
            return 0.0;
        }
        return meterAirHU;
    }

    // --- TURBO: the room's plan closes in faster (RoomDemand#gain); it never overrides the plan ---

    /** "There" for TURBO's readouts and the time estimates, C. */
    public static final float TURBO_BAND_C = 0.25f;
    private long boostUntil;

    /** Called by the unit feeding this venter each second: its TURBO setting (any number = on), or NaN when off. */
    public void boost(float setpointC, long gameTime) {
        boostUntil = Float.isNaN(setpointC) ? 0 : gameTime + THERMOSTAT_HOLD_TICKS;
    }

    /** TURBO is on at the unit feeding it: its room's plan runs at the TURBO speed. */
    public boolean turboOn() {
        return level != null && level.getGameTime() < boostUntil;
    }

    /** Whether TURBO has this venter (nearly) wide open right now. */
    public boolean isBoosting() {
        return turboOn() && canMeter() && damper >= 0.95f;
    }

    /** How long warm air from this venter takes to reach the room below it, ticks (0 for a floor or wall venter). */
    public double heatLagTicks() {
        return dropBlocks > 0 ? heatDescentTau() : 0.0;
    }

    /** No thermostat: a unit in AUTO set a temperature; work out this venter's share of its room's plan itself. */
    private void selfMeter() {
        if (level == null || (metered() && meterFromThermostat) || level.getGameTime() >= thermostatUntil
                || Float.isNaN(thermostatC) || (level.getGameTime() + worldPosition.hashCode()) % 20 != 0) {
            return;
        }
        ClimateRoom room = climateRoom();
        if (room == null) {
            return;
        }
        RoomDemand.Plan plan = RoomDemand.plan(room, thermostatC, room.temperatureC(), false, level.getGameTime());
        meterOutsideHU = plan.outsidePerVenter();
        meterAirHU = plan.airPerVenter();
        meterUntil = thermostatUntil;
        meterFromThermostat = false;
    }

    // --- Computers: a damper limit, and opening / closing by hand ---

    /** At most this open (0..1), set by a computer through a thermostat; NaN = no limit. Saved. */
    private float remoteLimit = Float.NaN;

    public float getRemoteLimit() {
        return remoteLimit;
    }

    /** A computer's damper limit, 0..1, or NaN to hand control back. */
    public void setRemoteLimit(float limit) {
        remoteLimit = Float.isNaN(limit) ? Float.NaN : Mth.clamp(limit, 0f, 1f);
        setChanged();
    }

    /** Shuts or opens the venter (as an empty-hand click does). */
    public void setClosed(boolean closed) {
        BlockState state = getBlockState();
        if (level != null && !level.isClientSide && state.hasProperty(CIOProperties.VENTER_CLOSED)
                && state.getValue(CIOProperties.VENTER_CLOSED) != closed) {
            level.setBlockAndUpdate(worldPosition, state.setValue(CIOProperties.VENTER_CLOSED, closed));
        }
    }

    /** What the venter is blowing: "cold", "hot", "steam" or "none". */
    public String airKind() {
        if (steamActivity > ACTIVITY_EPSILON) {
            return "steam";
        }
        if (hotActivity > ACTIVITY_EPSILON) {
            return "hot";
        }
        return activity > ACTIVITY_EPSILON ? "cold" : "none";
    }

    // --- Ventilation: outside air for free when it moves the room toward the setting ---

    private double ventilationHU;
    private boolean ventilatingSynced;

    public boolean isVentilating() {
        return Math.abs(ventilationHU) > 0.05;
    }

    /** Outside air let in, HU/t signed: exactly the metered amount, while open (see {@link RoomDemand}). */
    private double ventilationHU(@Nullable ClimateRoom room) {
        if (room == null || !metered() || !canMeter() || Double.isNaN(room.naturalC())) {
            return 0.0;
        }
        return meterOutsideHU;
    }

    /** Called by every HVAC line whose supply pipes reach this venter, each second. */
    public void rememberMotor(BlockPos motor, long gameTime) {
        motors.put(motor.immutable(), gameTime + THERMOSTAT_HOLD_TICKS);
    }

    /** The lead motors of the HVAC units whose supply pipes reach this venter, and until when each claim holds. */
    private final Map<BlockPos, Long> motors = new HashMap<>();
    private long thermostatControlledUntil;
    private boolean thermostatControlled;

    /** The lead motor of the line feeding this venter (within the last few seconds), else null. Server side. */
    @Nullable
    public BlockPos feedingMotor() {
        List<BlockPos> all = feedingMotors();
        return all.isEmpty() ? null : all.get(0);
    }

    /** Every unit feeding this venter right now (several units may share one supply network). Server side. */
    public List<BlockPos> feedingMotors() {
        if (level == null || motors.isEmpty()) {
            return List.of();
        }
        long now = level.getGameTime();
        motors.values().removeIf(until -> until <= now);
        return List.copyOf(motors.keySet());
    }

    public void markThermostat(long until) {
        thermostatControlledUntil = until;
    }

    public boolean isThermostatControlled() {
        return thermostatControlled;
    }

    /**
     * Metered (a thermostat, or the unit's AUTO): opens exactly as far as the conditioned air this venter is asked for
     * ({@link #meterAirHU} / {@link #DEMAND_PER_TICK}), and shuts when its room needs the other kind of air than its unit
     * makes: then the room is left to the outside air and its own drift. Not metered (a unit on manual COOL / HEAT):
     * wide open.
     */
    private void tickDamper() {
        selfMeter();
        float target = 1f;
        if (metered()) {
            boolean hot = airIsHot();
            boolean wanted = hot ? meterAirHU > 0 : meterAirHU < 0;
            target = wanted ? Mth.clamp((float) (Math.abs(meterAirHU) / DEMAND_PER_TICK), 0f, 1f) : 0f;
        }
        if (!Float.isNaN(remoteLimit)) {
            target = Math.min(target, remoteLimit);
        }
        if (isClosed()) {
            target = 0f;
            damper = 0f;
        }
        damper += (target - damper) * DAMPER_SMOOTHING;
    }

    public float getDamper() {
        return damper;
    }

    // --- Room heat budget (thermal/climate) ---

    private static final float WORKING_ACTIVITY_THRESHOLD = 0.01f;

    private Set<BlockPos> roomCells = Set.of();
    private RoomReadout readout = RoomReadout.NONE;

    private boolean isWorking() {
        return !clogged && !isClosed() && (activity > WORKING_ACTIVITY_THRESHOLD || hotActivity > WORKING_ACTIVITY_THRESHOLD);
    }

    /** HU/t of cooling right now: every mB of cold air the venter takes in (smoothed) is 1 HU out of the room. */
    public double coolingHU() {
        return clogged || isClosed() ? 0.0 : activity * DEMAND_PER_TICK;
    }

    /** HU/t of heating right now: hot air that has reached the room, plus steam vented. */
    public double heatingHU() {
        return clogged || isClosed() ? 0.0 : heatDelivered + steamActivity * STEAM_VENTED_PER_TICK;
    }

    @Override
    public List<BlockPos> climateSeeds() {
        BlockPos front = worldPosition.relative(ventSide());
        if (level != null && !clogged && level.isLoaded(front)) {
            return List.of(worldPosition, front);
        }
        return List.of(worldPosition);
    }

    @Override
    public BlockPos climateAnchor() {
        return worldPosition;
    }

    /**
     * Only the outlet cell spreads the room: the venter's own block (its back, its sides, the face opposite its outlet)
     * seals like the wall or ceiling it is set into, so the pipe space behind it never joins the room. With no outlet
     * cell (clogged, unloaded) the block itself spreads, or the room would be empty.
     */
    @Override
    public boolean climateSeedSpreads(BlockPos seed) {
        return !seed.equals(worldPosition) || climateSeeds().size() < 2;
    }

    @Override
    public double surfaceOffsetC(BlockPos pos) {
        if (isRemoved() || clogged || isClosed()) {
            return 0.0;
        }
        double net = steamActivity + hotActivity - activity;
        if (Math.abs(net) < 0.01) {
            return 0.0;
        }
        double distance = Vec3.atCenterOf(pos).distanceTo(Vec3.atCenterOf(worldPosition));
        if (distance >= ClimateBalance.SURFACE_RADIUS) {
            return 0.0;
        }
        return ClimateBalance.SURFACE_MAX_C * Mth.clamp(net, -1.0, 1.0) * (1.0 - distance / ClimateBalance.SURFACE_RADIUS);
    }

    /** Client: the share of Create's air-flow particles this venter's grille shows (its zone thermostat's EFFECTS tab). */
    public float airFlowParticleShare() {
        return particles.venters;
    }

    @Nullable
    public ClimateRoom climateRoom() {
        return level == null ? null : RoomClimates.roomOf(level, this);
    }

    private void tickRoom(ServerLevel serverLevel) {
        ventilationHU = ventilationHU(climateRoom());
        ClimateRoom room = RoomClimates.report(serverLevel, this, heatingHU() - coolingHU() + ventilationHU);
        roomCells = room.cells();
        if (serverLevel.getGameTime() % ClimateBalance.STEP_TICKS == 0) {
            readout = RoomReadout.of(room);
        }
        if (TemperatureMods.present()) {
            tickWaterFreeze(serverLevel, room);
        }
    }

    // --- Water freezing: the cooling mirror of the radiators' RoomMelt ---

    private static final int FREEZE_SCAN_INTERVAL_TICKS = 5;
    private static final double FREEZE_SECONDS_AT_ZERO_C = 10.0;
    private static final double FREEZE_SECONDS_AT_MIN = 0.5;
    private static final double FREEZE_COLDEST_C = -25.0;

    private final Map<BlockPos, Integer> freezeExposureTicks = new HashMap<>();
    private long freezeScanComputedAtTick = -FREEZE_SCAN_INTERVAL_TICKS;

    private static int freezeRequiredTicks(double roomC) {
        if (!(roomC < 0.0)) {
            return Integer.MAX_VALUE;
        }
        double coldness = Mth.clamp((float) (roomC / FREEZE_COLDEST_C), 0f, 1f);
        double requiredSeconds = FREEZE_SECONDS_AT_ZERO_C - coldness * (FREEZE_SECONDS_AT_ZERO_C - FREEZE_SECONDS_AT_MIN);
        return Math.max(1, (int) Math.round(requiredSeconds * 20.0));
    }

    private void tickWaterFreeze(ServerLevel serverLevel, ClimateRoom room) {
        long gameTime = serverLevel.getGameTime();
        if (gameTime - freezeScanComputedAtTick < FREEZE_SCAN_INTERVAL_TICKS) {
            return;
        }
        int elapsedTicks = freezeScanComputedAtTick < 0 ? FREEZE_SCAN_INTERVAL_TICKS : (int) (gameTime - freezeScanComputedAtTick);
        freezeScanComputedAtTick = gameTime;
        // Open space is the outside: the weather freezes (or doesn't) what lies there, not the room.
        int requiredTicks = room.isOpen() ? Integer.MAX_VALUE : freezeRequiredTicks(room.temperatureC());
        if (requiredTicks == Integer.MAX_VALUE) {
            freezeExposureTicks.clear();
            return;
        }
        Set<BlockPos> stillWater = new HashSet<>();
        for (BlockPos pos : room.waterSources()) {
            // Only a plain water block freezes: a waterlogged slab, fence or pipe would be replaced by the ice, whole.
            BlockState water = serverLevel.getBlockState(pos);
            if (!water.is(Blocks.WATER) || !water.getFluidState().isSource()) {
                continue;
            }
            stillWater.add(pos);
            int exposure = freezeExposureTicks.getOrDefault(pos, 0) + elapsedTicks;
            if (exposure >= requiredTicks) {
                serverLevel.setBlockAndUpdate(pos, Blocks.ICE.defaultBlockState());
                room.noteBlockChange();
            } else {
                freezeExposureTicks.put(pos, exposure);
            }
        }
        freezeExposureTicks.keySet().retainAll(stillWater);
    }

    public int getCooledRoomSize() {
        return isWorking() ? readout.airBlocks() : 0;
    }

    public double getOutsideTempC() {
        ClimateRoom room = climateRoom();
        return room != null ? room.naturalC() : Double.NaN;
    }

    public boolean isClogged() {
        return clogged;
    }

    // --- IAirCurrentSource: blows out of the vent face ---

    @Override
    @Nullable
    public AirCurrent getAirCurrent() {
        return airCurrent;
    }

    @Override
    @Nullable
    public Level getAirCurrentWorld() {
        return level;
    }

    @Override
    public BlockPos getAirCurrentPos() {
        return worldPosition;
    }

    @Override
    public float getSpeed() {
        float blowing = Math.max(activity, hotActivity);
        return blowing <= ACTIVITY_EPSILON ? 0f : blowing * MAX_FAN_SPEED;
    }

    @Override
    public Direction getAirflowOriginSide() {
        return ventSide();
    }

    @Override
    @Nullable
    public Direction getAirFlowDirection() {
        return getSpeed() > 0 ? ventSide() : null;
    }

    @Override
    public boolean isSourceRemoved() {
        return isRemoved();
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        ThermalTooltip.title(tooltip, "thermal.ac_vent_venter");
        boolean overLimit = chainLength > AirconVenterAssembly.MAX_CHAIN;
        boolean relaying = chainLength >= 2 && chainIndexFromWest < AirconVenterAssembly.MAX_CHAIN;
        if (overLimit && !relaying) {
            ThermalTooltip.problem(tooltip, "thermal.tip.vent.chain");
        }
        if (isClosed()) {
            ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermal.tip.vent.closed");
            return true;
        }
        if (clogged) {
            ThermalTooltip.problem(tooltip, "thermal.tip.vent.blocked");
        }
        if (ventilatingSynced) {
            ThermalTooltip.line(tooltip, ThermalTooltip.COLD, "thermal.tip.vent.fresh");
        } else if (hotActivity > 0.01f) {
            ThermalTooltip.line(tooltip, ThermalTooltip.WARM, hotActivity < 0.5f ? "thermal.tip.vent.warm_gentle" : "thermal.tip.vent.warm_strong");
        } else if (activity > 0.01f) {
            ThermalTooltip.line(tooltip, ThermalTooltip.COLD, activity < 0.5f ? "thermal.tip.vent.gentle" : "thermal.tip.vent.strong");
        } else if (!isReceivingSupply()) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.vent.no_air");
        } else {
            ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermal.tip.vent.resting");
        }
        if (steamActivity > 0.01f) {
            ThermalTooltip.line(tooltip, ThermalTooltip.WARM, "thermal.tip.vent.steam");
        }
        if (!isPlayerSneaking) {
            ThermalTooltip.sneakHint(tooltip);
            return true;
        }
        if (hotActivity > 0.01f && sinkingSynced) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.vent.sinking");
        }
        if (supplyFaceSyncedClient != null) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT,
                    supplyFaceSyncedClient == modelEast() ? "thermal.tip.vent.supply_this" : "thermal.tip.vent.supply_far");
        }
        if (damper < 0.99f) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.vent.damper");
        }
        if (thermostatControlled) {
            ThermalTooltip.followingThermostat(tooltip);
        }
        readout.addGoggleLines(tooltip);
        return true;
    }

    /** Client copies for the goggles. */
    @Nullable
    private Direction supplyFaceSyncedClient;
    private boolean sinkingSynced;

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("SupplyTank", supplyTank.writeToNBT(registries, new CompoundTag()));
        tag.put("ReturnTank", returnTank.writeToNBT(registries, new CompoundTag()));
        tag.putBoolean("Clogged", clogged);
        tag.putFloat("Activity", activity);
        tag.putFloat("HotActivity", hotActivity);
        tag.putFloat("HeatDelivered", heatDelivered);
        tag.put("SteamIntake", steamIntake.writeToNBT(registries, new CompoundTag()));
        tag.putFloat("SteamActivity", steamActivity);
        tag.putFloat("Damper", damper);
        if (!Float.isNaN(remoteLimit)) {
            tag.putFloat("RemoteLimit", remoteLimit);
        }
        tag.putBoolean("Ventilating", isVentilating());
        tag.putBoolean("Thermostat", level != null && level.getGameTime() < thermostatControlledUntil);
        if (clientPacket) {
            Direction face = supplyFaceSynced;
            tag.putByte("SupplyFace", (byte) (face == null ? -1 : face.get3DDataValue()));
            tag.putBoolean("Sinking", heatStillSinking());
            tag.putByte("Particles", (byte) particles.ordinal());
            readout.write(tag);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        // Old venters kept their air as ColdAirIntake / HotAirOutput: that air is simply let go.
        supplyTank.readFromNBT(registries, tag.getCompound("SupplyTank"));
        returnTank.readFromNBT(registries, tag.getCompound("ReturnTank"));
        clogged = tag.getBoolean("Clogged");
        activity = tag.getFloat("Activity");
        hotActivity = tag.getFloat("HotActivity");
        heatDelivered = tag.getFloat("HeatDelivered");
        steamIntake.readFromNBT(registries, tag.getCompound("SteamIntake"));
        steamActivity = tag.getFloat("SteamActivity");
        damper = tag.contains("Damper") ? tag.getFloat("Damper") : 1f;
        remoteLimit = tag.contains("RemoteLimit") ? tag.getFloat("RemoteLimit") : Float.NaN;
        thermostatControlled = tag.getBoolean("Thermostat");
        ventilatingSynced = tag.getBoolean("Ventilating");
        if (clientPacket) {
            int face = tag.contains("SupplyFace") ? tag.getByte("SupplyFace") : -1;
            supplyFaceSyncedClient = face < 0 ? null : Direction.from3DDataValue(face);
            sinkingSynced = tag.getBoolean("Sinking");
            particles = RoomParticles.byId(tag.getByte("Particles"));
            readout = RoomReadout.read(tag);
        }
    }
}
