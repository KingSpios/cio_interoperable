package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.urbandecor.UrbanFixtures;
import com.cio.createinteroperable.urbandecor.UrbanFloorLampBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes Urban Decor's floor lamp need power: an {@link EntityBlock} whose upper half
 * carries a {@link UrbanFloorLampBlockEntity} (the shared Let's Do lamp node). The lamp
 * already has a {@code lit} blockstate with its own on/off models and light level, so the
 * node just drives that: lit only while switched on and powered. A click flips the switch
 * instead of the blockstate, as on the stainless steel lanterns. Name-targeted,
 * non-required &mdash; a no-op without Urban Decor.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.appliances.FloorLampBlock")
public abstract class UrbanFloorLampBlockMixin extends Block implements EntityBlock {

    private UrbanFloorLampBlockMixin(Properties properties) {
        super(properties);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                ? new UrbanFloorLampBlockEntity(pos, state) : null;
    }

    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true)
    private void cio$toggleSwitch(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit,
                                  CallbackInfoReturnable<InteractionResult> cir) {
        if (state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != DoubleBlockHalf.UPPER
                || player.getMainHandItem().is(UrbanFixtures.TOOLBOXES)
                || !(level.getBlockEntity(pos) instanceof UrbanFloorLampBlockEntity lamp)) {
            return;
        }
        if (!level.isClientSide) {
            lamp.toggleSwitch();
            level.playSound(null, pos, lamp.isSwitchedOn() ? SoundEvents.CHERRY_WOOD_BUTTON_CLICK_ON : SoundEvents.CHERRY_WOOD_BUTTON_CLICK_OFF,
                    SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        cir.setReturnValue(InteractionResult.sidedSuccess(level.isClientSide));
    }
}
