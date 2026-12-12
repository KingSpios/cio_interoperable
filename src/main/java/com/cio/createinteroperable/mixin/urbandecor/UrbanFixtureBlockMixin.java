package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.urbandecor.UrbanFixtureBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Makes Urban Decor's sink, faucet and shower {@link EntityBlock}s so a
 * {@link UrbanFixtureBlockEntity} sits on each: Create's fluid pipes ignore
 * blocks with no block entity, and the fixture needs a ticker to pay for its
 * water. Name-targeted and non-required, like the Let's Do sink mixin.
 */
@Mixin(targets = {
        "net.yirmiri.urban_decor.common.block.appliances.FaucetBlock",
        "net.yirmiri.urban_decor.common.block.appliances.SinkBlock",
        "net.yirmiri.urban_decor.common.block.appliances.ShowerBlock"
})
public abstract class UrbanFixtureBlockMixin implements EntityBlock {

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new UrbanFixtureBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != CIOBlockEntities.URBAN_FIXTURE.get()) {
            return null;
        }
        return level.isClientSide
                ? (l, pos, s, be) -> UrbanFixtureBlockEntity.clientTick(l, pos, s, (UrbanFixtureBlockEntity) be)
                : (l, pos, s, be) -> UrbanFixtureBlockEntity.serverTick(l, pos, s, (UrbanFixtureBlockEntity) be);
    }
}
