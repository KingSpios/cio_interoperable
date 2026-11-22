package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.mixin.BlockDefaultStateInvoker;
import com.cio.createinteroperable.urbandecor.UrbanOven;
import com.cio.createinteroperable.urbandecor.UrbanStoves;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Turns Urban Decor's stove from a decoration into a cooker: it gets a furnace block
 * entity (Urban Decor's own {@code furnace_decor}, the microwave's, made valid for it
 * by {@link UrbanStoves}), a {@code lit} blockstate for its glowing burners, a GUI on
 * click, and the same powered, fuel-free cooking as the oven (the power node is
 * {@code UrbanFurnaceNodeMixin}, which names the stove). Its drops spill when it is broken.
 *
 * <p>The block declares neither {@code useWithoutItem} nor {@code onRemove}, so this
 * mixin extends a superclass of the target ({@link Block}) and adds real overrides.
 * Name-targeted and non-required: nothing without Urban Decor.</p>
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.appliances.StoveBlock")
public abstract class UrbanStoveBlockMixin extends Block implements EntityBlock {

    private UrbanStoveBlockMixin(Properties properties) {
        super(properties);
    }

    @Inject(method = "createBlockStateDefinition", at = @At("TAIL"))
    private void cio$addLit(StateDefinition.Builder<Block, BlockState> builder, CallbackInfo ci) {
        builder.add(AbstractFurnaceBlock.LIT);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void cio$startCold(CallbackInfo ci) {
        Block self = (Block) (Object) this;
        ((BlockDefaultStateInvoker) self).cio$registerDefaultState(self.defaultBlockState().setValue(AbstractFurnaceBlock.LIT, false));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        BlockEntityType<?> type = UrbanStoves.furnaceType();
        return type == null ? null : type.create(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != UrbanStoves.furnaceType()) {
            return null;
        }
        return (l, pos, s, be) -> {
            if (!(be instanceof UrbanOven oven) || oven.cio$ovenTick(l, pos, s)) {
                AbstractFurnaceBlockEntity.serverTick(l, pos, s, (AbstractFurnaceBlockEntity) be);
            }
        };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof MenuProvider menu) {
            player.openMenu(menu);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof Container container) {
            Containers.dropContents(level, pos, container);
            level.updateNeighbourForOutputSignal(pos, this);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
