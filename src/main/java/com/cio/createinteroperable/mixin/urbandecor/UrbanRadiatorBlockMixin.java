package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.mixin.BlockDefaultStateInvoker;
import com.cio.createinteroperable.thermal.HeatLevel;
import com.cio.createinteroperable.urbandecor.UrbanRadiatorBlockEntity;
import com.cio.createinteroperable.urbandecor.UrbanRadiators;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.neoforged.neoforge.common.extensions.IBlockExtension;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes Urban Decor's radiator a steam heater: an {@link EntityBlock} carrying a
 * {@link UrbanRadiatorBlockEntity} (Create's pipes need a block entity before they
 * look for a fluid handler) and a {@link UrbanRadiators#HEAT_LEVEL} property that
 * starts at COLD. Name-targeted and non-required, like the other Urban Decor mixins.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.appliances.RadiatorBlock")
public abstract class UrbanRadiatorBlockMixin implements EntityBlock, IBlockExtension {
    @Inject(method = "createBlockStateDefinition", at = @At("TAIL"))
    private void createinteroperable$addHeatLevel(StateDefinition.Builder<Block, BlockState> builder, CallbackInfo ci) {
        builder.add(UrbanRadiators.HEAT_LEVEL);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void createinteroperable$startCold(CallbackInfo ci) {
        Block self = (Block) (Object) this;
        ((BlockDefaultStateInvoker) self).cio$registerDefaultState(
                self.defaultBlockState().setValue(UrbanRadiators.HEAT_LEVEL, HeatLevel.COLD));
    }

    /** The faint glow of a working radiator, from the blockstate alone (the light engine asks off-thread). */
    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        return state.hasProperty(UrbanRadiators.HEAT_LEVEL) ? state.getValue(UrbanRadiators.HEAT_LEVEL).lightLevel() : 0;
    }

    @Override
    public boolean hasDynamicLightEmission(BlockState state) {
        return true;
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new UrbanRadiatorBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != CIOBlockEntities.URBAN_RADIATOR.get()) {
            return null;
        }
        return (l, pos, s, be) -> UrbanRadiatorBlockEntity.serverTick(l, pos, s, (UrbanRadiatorBlockEntity) be);
    }
}
