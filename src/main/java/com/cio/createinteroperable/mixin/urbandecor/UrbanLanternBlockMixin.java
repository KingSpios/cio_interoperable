package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.mixin.BlockDefaultStateInvoker;
import com.cio.createinteroperable.urbandecor.UrbanLanternBlockEntity;
import com.cio.createinteroperable.urbandecor.UrbanLanterns;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.neoforged.neoforge.common.extensions.IBlockExtension;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes Urban Decor's stainless steel lanterns need power: an {@link EntityBlock}
 * carrying a {@link UrbanLanternBlockEntity} (the shared Let's Do lamp node, 6 W),
 * a {@link UrbanLanterns#LIT} blockstate that starts dark, and no light cast while
 * it is dark (NeoForge's position-aware emission, as the fairy lights do). CIO's
 * own blockstate file shows the dark model.
 *
 * <p>Unlike the Let's Do lamps this ignores {@code lamps.requirePower}: the
 * lantern has no other way to be lit. Name-targeted, non-required &mdash; a no-op
 * without Urban Decor.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.StainlessSteelLanternBlock")
public abstract class UrbanLanternBlockMixin extends LanternBlock implements EntityBlock, IBlockExtension {

    private UrbanLanternBlockMixin(Properties properties) {
        super(properties);
    }

    /** Urban Decor's lantern declares no such method (it is vanilla's), so this is a real override rather than an injection. */
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(UrbanLanterns.LIT);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void cio$startDark(CallbackInfo ci) {
        Block self = (Block) (Object) this;
        ((BlockDefaultStateInvoker) self).cio$registerDefaultState(self.defaultBlockState().setValue(UrbanLanterns.LIT, false));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new UrbanLanternBlockEntity(pos, state);
    }

    /**
     * A click switches the lantern off and on (vanilla lanterns have no click action). It
     * bills only while it is on, whether or not the grid powers it at that moment; the
     * node ({@link UrbanLanternBlockEntity}) lights it when it is both on and powered.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof UrbanLanternBlockEntity lantern)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            lantern.toggleSwitch();
            level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, lantern.isSwitchedOn() ? 1.2F : 0.9F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The cached vanilla emission (15, or 10 for the soul lantern) only while lit. */
    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        return state.hasProperty(UrbanLanterns.LIT) && !state.getValue(UrbanLanterns.LIT) ? 0 : state.getLightEmission();
    }

    @Override
    public boolean hasDynamicLightEmission(BlockState state) {
        return true;
    }
}
