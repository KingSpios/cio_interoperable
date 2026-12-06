package com.cio.createinteroperable.thermal.aircon;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

/**
 * What one block of an HVAC line ({@link AirconLine}: a motor, lead or follower, or a Heating Inverter) knows about its
 * place in the line: which motor leads it and which of its faces, if any, is the line's supply or return port. The lead
 * writes it into every member each second ({@link AirconMotorUnit}); it lapses after {@link #HOLD_TICKS} without that.
 * <p>
 * The member's fluid capability is a {@link Port} per side that asks this link at call time, so the capability never
 * changes (nothing to invalidate) and answering "is there a handler" never reads the level: Create asks that from
 * render threads.
 */
public final class AirconPortLink {
    static final int HOLD_TICKS = 60;

    private final BlockEntity owner;
    /** Server only: the lead's shared logic. */
    @Nullable
    private AirconMotorUnit lead;
    /** The lead's position (synced, for opening its screen from any member). */
    @Nullable
    private BlockPos leadPos;
    @Nullable
    private Direction supplySide, returnSide;
    private long until;

    private final Port[] ports = new Port[6];

    public AirconPortLink(BlockEntity owner) {
        this.owner = owner;
    }

    /** Called by the lead on its scan. Returns true when what the client needs to know changed. */
    boolean set(AirconMotorUnit lead, BlockPos leadPos, @Nullable Direction supplySide, @Nullable Direction returnSide, long until) {
        boolean changed = !leadPos.equals(this.leadPos) || supplySide != this.supplySide || returnSide != this.returnSide;
        this.lead = lead;
        this.leadPos = leadPos.immutable();
        this.supplySide = supplySide;
        this.returnSide = returnSide;
        this.until = until;
        return changed;
    }

    private boolean live() {
        Level level = owner.getLevel();
        return lead != null && level != null && level.getGameTime() < until && !owner.isRemoved();
    }

    /** The lead's logic while this link is fresh (server), else null. */
    @Nullable
    public AirconMotorUnit lead() {
        return live() ? lead : null;
    }

    @Nullable
    public BlockPos leadPos() {
        return leadPos;
    }

    @Nullable
    public Direction supplySide() {
        return supplySide;
    }

    @Nullable
    public Direction returnSide() {
        return returnSide;
    }

    /** +1 when {@code face} is the supply port (pushes out), -1 the return port (pulls in), 0 otherwise. */
    public int portSign(Direction face) {
        if (face == supplySide) {
            return 1;
        }
        return face == returnSide ? -1 : 0;
    }

    /** The handler for {@code side}; the role is decided when Create actually moves fluid. */
    public IFluidHandler port(Direction side) {
        Port port = ports[side.get3DDataValue()];
        if (port == null) {
            port = new Port(side);
            ports[side.get3DDataValue()] = port;
        }
        return port;
    }

    public void write(CompoundTag tag) {
        if (leadPos != null) {
            tag.putLong("LineLead", leadPos.asLong());
        }
        tag.putByte("LineSupply", (byte) (supplySide == null ? -1 : supplySide.get3DDataValue()));
        tag.putByte("LineReturn", (byte) (returnSide == null ? -1 : returnSide.get3DDataValue()));
    }

    public void read(CompoundTag tag) {
        leadPos = tag.contains("LineLead") ? BlockPos.of(tag.getLong("LineLead")) : null;
        int s = tag.contains("LineSupply") ? tag.getByte("LineSupply") : -1;
        int r = tag.contains("LineReturn") ? tag.getByte("LineReturn") : -1;
        supplySide = s < 0 ? null : Direction.from3DDataValue(s);
        returnSide = r < 0 ? null : Direction.from3DDataValue(r);
    }

    /** One face of a line block: the supply port gives the line's conditioned air, the return port takes air back. */
    private final class Port implements IFluidHandler {
        private final Direction side;

        Port(Direction side) {
            this.side = side;
        }

        @Nullable
        private IFluidHandler target() {
            AirconMotorUnit unit = lead();
            if (unit == null) {
                return null;
            }
            if (side == supplySide) {
                return unit.supplyPort(owner.getBlockPos(), side);
            }
            if (side == returnSide) {
                return unit.returnPort();
            }
            return null;
        }

        @Override
        public int getTanks() {
            IFluidHandler t = target();
            return t == null ? 1 : t.getTanks();
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            IFluidHandler t = target();
            return t == null ? FluidStack.EMPTY : t.getFluidInTank(tank);
        }

        @Override
        public int getTankCapacity(int tank) {
            IFluidHandler t = target();
            return t == null ? 0 : t.getTankCapacity(tank);
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            IFluidHandler t = target();
            return t != null && t.isFluidValid(tank, stack);
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            IFluidHandler t = target();
            return t == null ? 0 : t.fill(resource, action);
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            IFluidHandler t = target();
            return t == null ? FluidStack.EMPTY : t.drain(resource, action);
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            IFluidHandler t = target();
            return t == null ? FluidStack.EMPTY : t.drain(maxDrain, action);
        }
    }
}
