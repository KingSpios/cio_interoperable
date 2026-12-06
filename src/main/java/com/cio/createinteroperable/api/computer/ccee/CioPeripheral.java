package com.cio.createinteroperable.api.computer.ccee;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Base of CIO's peripherals (public for add-ons such as Texel Utopia's signals): one per block entity, owned by its {@link CceeLink}.
 * Tracks the computers it is mounted on (a computer cabled to the block gets it on
 * a free side, see {@link CceeLink}) so events can reach them. Calls through
 * {@code cee.getPeripheral(pin)} reach the same methods but never attach, so
 * events only go to mounted computers.
 *
 * <p>Methods that touch the block run on the server thread
 * ({@code mainThread = true}, one tick each); {@code getStatus}-style calls return
 * everything in one go for that reason.</p>
 */
public abstract class CioPeripheral implements IPeripheral {

    protected final SmartBlockEntity be;
    private final Set<IComputerAccess> computers = ConcurrentHashMap.newKeySet();

    protected CioPeripheral(SmartBlockEntity be) {
        this.be = be;
    }

    @Override
    public void attach(IComputerAccess computer) {
        computers.add(computer);
        onComputersChanged(computers.size());
    }

    @Override
    public void detach(IComputerAccess computer) {
        computers.remove(computer);
        onComputersChanged(computers.size());
    }

    /** {@code count} computers are now mounted on this block. */
    protected void onComputersChanged(int count) {
    }

    /** Queues {@code name} on every mounted computer, the peripheral's name first, then {@code args}. */
    protected void queue(String name, Object... args) {
        for (IComputerAccess computer : computers) {
            Object[] full = new Object[args.length + 1];
            full[0] = computer.getAttachmentName();
            System.arraycopy(args, 0, full, 1, args.length);
            computer.queueEvent(name, full);
        }
    }

    /** One server tick, from the link. */
    protected void serverTick() {
    }

    /** The block is gone or unloaded. */
    protected void unload() {
    }

    /** Throws when the block entity is gone, so a call on a stale handle fails clearly. */
    protected void checkPresent() throws LuaException {
        if (be.isRemoved()) {
            throw new LuaException("This block is no longer there");
        }
    }

    @Override
    public Object getTarget() {
        return be;
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other == this;
    }
}
