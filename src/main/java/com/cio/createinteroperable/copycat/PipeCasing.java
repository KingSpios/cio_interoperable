package com.cio.createinteroperable.copycat;

import com.cio.createinteroperable.pipe.PipeKind;
import net.minecraft.world.level.block.state.BlockState;

/** A block entity that is a fluid pipe in a Copycat Pipe Casing: what the casing's model draws from. */
public interface PipeCasing {
    /** The kind of pipe inside. */
    PipeKind pipe();

    /** The block the casing copies. */
    BlockState material();
}
