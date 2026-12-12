package com.cio.createinteroperable.api.computer;

import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;

/**
 * Makes a Create {@link SmartBlockEntity} reachable from computers. Add {@link #behaviour} in
 * {@code addBehaviours}; the link itself comes from whichever computer integration is installed
 * (see {@code api.computer.ccee}). Without one, every call here is a no-op.
 */
public final class ComputerLinkApi {
    private ComputerLinkApi() {
    }

    /** The behaviour that holds the block's {@link ComputerLink}; add it to the block entity's behaviours. */
    public static BlockEntityBehaviour behaviour(SmartBlockEntity be) {
        return new ComputerLinkBehaviour(be);
    }

    /** The block's link, or null when no computer integration serves it. */
    @Nullable
    public static ComputerLink linkOf(BlockEntity be) {
        return ComputerLinkBehaviour.linkOf(be);
    }

    /** Queues a computer event ({@code os.pullEvent} name and arguments) for every attached computer. */
    public static void event(BlockEntity be, String name, Object... args) {
        ComputerLinkBehaviour.event(be, name, args);
    }
}
