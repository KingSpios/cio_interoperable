package com.cio.createinteroperable.letsdo;

import com.cio.createinteroperable.CIOConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

/**
 * The water a pipe has delivered to an Alpine Whispers sink or bathtub, held on
 * that fixture's own block entity (see {@link AlpineFixture}) until its tap draws
 * it. Exposed to pipes as a fill-only {@link IFluidHandler}
 * ({@link SinkSupplyCompat}); water only, since Alpine Whispers only ever draws
 * water in the basin. Capacity is {@link CIOConfig#SINK_BUFFER_CAPACITY_MB}.
 *
 * <p>The owner is told whenever the buffer turns empty or non-empty, so it can
 * sync that one bit to clients (the idle drip only shows while supplied).
 */
public final class PipeFluidBuffer implements IFluidHandler {
    private static final String TAG = "CioSupplyMb";
    /**
     * "No delivery yet". Not {@code Long.MIN_VALUE}: {@code now - Long.MIN_VALUE}
     * overflows to a large negative number, which read as "delivered just now"
     * (a fixture never piped looked supplied, and the "no supply" message became "dry").
     */
    private static final long NEVER = -1L;

    private final BlockEntity owner;
    private final BooleanSupplier required;
    private final IntSupplier capacity;
    private int amount;
    private Runnable changeListener;
    /** Game time of the last accepted pipe delivery — server side only, transient. */
    private long lastDeliveryTick = NEVER;

    public PipeFluidBuffer(BlockEntity owner) {
        this(owner, CIOConfig.SINK_REQUIRE_PIPE_SUPPLY::get);
    }

    /** {@code required} is the config switch that makes this fixture need piped water at all. */
    public PipeFluidBuffer(BlockEntity owner, BooleanSupplier required) {
        this(owner, required, CIOConfig.SINK_BUFFER_CAPACITY_MB::get);
    }

    /** {@code capacity} is the most it holds, in millibuckets. */
    public PipeFluidBuffer(BlockEntity owner, BooleanSupplier required, IntSupplier capacity) {
        this.owner = owner;
        this.required = required;
        this.capacity = capacity;
    }

    /** Called after every change to the amount (not on load); lets the owner sync or react. */
    public void onChange(Runnable listener) {
        this.changeListener = listener;
    }

    /** Whether a pipe delivered water within the last {@code ticks} game ticks. */
    public boolean deliveredWithin(long ticks) {
        Level level = owner.getLevel();
        return lastDeliveryTick != NEVER && level != null && level.getGameTime() - lastDeliveryTick <= ticks;
    }

    public int amount() {
        return amount;
    }

    public boolean isSupplied() {
        return amount > 0;
    }

    public int capacity() {
        return Math.max(1, capacity.getAsInt());
    }

    /** Adds up to {@code mb} of water (a hand-poured bucket); returns what fitted. */
    public int add(int mb) {
        int stored = Math.min(mb, capacity() - amount);
        if (stored <= 0) {
            return 0;
        }
        set(amount + stored);
        return stored;
    }

    /** Takes up to {@code mb}; returns what was taken. */
    public int take(int mb) {
        int taken = Math.min(mb, amount);
        if (taken > 0) {
            set(amount - taken);
        }
        return taken;
    }

    private void set(int value) {
        boolean wasSupplied = amount > 0;
        amount = Math.max(0, value);
        owner.setChanged();
        if (changeListener != null) {
            changeListener.run();
        }
        Level level = owner.getLevel();
        if (wasSupplied != amount > 0 && level != null && !level.isClientSide) {
            level.sendBlockUpdated(owner.getBlockPos(), owner.getBlockState(), owner.getBlockState(), 2);
        }
    }

    /**
     * Whether a supply is hooked up at all: water in the buffer, a recent
     * delivery, or a Create fluid block touching the fixture. Picks between the
     * "no supply" and "dry" messages.
     */
    public boolean hasLiveSupply() {
        Level level = owner.getLevel();
        if (isSupplied() || level == null) {
            return isSupplied();
        }
        if (deliveredWithin(60L)) {
            return true;
        }
        BlockPos pos = owner.getBlockPos();
        for (Direction dir : Direction.values()) {
            BlockEntity next = level.getBlockEntity(pos.relative(dir));
            if (next != null && next.getClass().getName().startsWith("com.simibubi.create.content.fluids")) {
                return true;
            }
        }
        return false;
    }

    public void save(CompoundTag tag) {
        if (amount > 0) {
            tag.putInt(TAG, amount);
        }
    }

    public void load(CompoundTag tag) {
        amount = Math.max(0, tag.getInt(TAG));
    }

    // --- IFluidHandler: fill only --------------------------------------------

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        return amount > 0 ? new FluidStack(Fluids.WATER, amount) : FluidStack.EMPTY;
    }

    @Override
    public int getTankCapacity(int tank) {
        return capacity();
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return stack.getFluid().defaultFluidState().is(FluidTags.WATER);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        Level level = owner.getLevel();
        if (resource.isEmpty() || !isFluidValid(0, resource) || level == null || level.isClientSide
                || !required.getAsBoolean()) {
            return 0;
        }
        int accepted = Math.min(resource.getAmount(), capacity() - amount);
        if (accepted <= 0) {
            return 0;
        }
        if (action.execute()) {
            set(amount + accepted);
            lastDeliveryTick = level.getGameTime();
        }
        return accepted;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        return FluidStack.EMPTY;
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        return FluidStack.EMPTY;
    }
}
