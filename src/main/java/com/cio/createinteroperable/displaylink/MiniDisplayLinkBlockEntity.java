package com.cio.createinteroperable.displaylink;

import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The Mini Display Link's block entity: Create's, with a "linked" test for the antenna. */
public class MiniDisplayLinkBlockEntity extends DisplayLinkBlockEntity {
    public MiniDisplayLinkBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** True once the link has been pointed at a block (Create's own "not linked" test for its click message). */
    public boolean isLinked() {
        return !targetOffset.equals(BlockPos.ZERO);
    }

    /** No glowing bulb on this model. */
    @Override
    public Vec3 getBulbOffset(BlockState state) {
        return Vec3.ZERO;
    }
}
