package com.cio.createinteroperable.mixin.letsdo;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.letsdo.AlpineFixture;
import com.cio.createinteroperable.letsdo.SinkStates;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The player side of the Alpine Whispers 1.0.4+ sink plumbing (see
 * {@code AlpineWhispersSinkEntityMixin}), while
 * {@link CIOConfig#SINK_REQUIRE_PIPE_SUPPLY} is on:
 * <ul>
 *   <li>Opening the tap with less than one level's worth of piped water is
 *       refused ("no supply" / "dry"). Closing always works.</li>
 *   <li>Pouring a water bucket or bottle in by hand follows
 *       {@link CIOConfig#SINK_ALLOW_MANUAL_BUCKET_FILL}.</li>
 *   <li>The idle drip under a closed tap only shows while the sink is supplied.</li>
 * </ul>
 *
 * <p>Targeted by name, non-required — a no-op without Alpine Whispers.
 */
@Mixin(targets = "net.satisfy.alpinewhispers.core.block.SinkBlock")
public abstract class AlpineWhispersSinkBlockMixin {

    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void createinteroperable$refuseDryTap(BlockState state, Level level, BlockPos pos, Player player,
                                                  BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        if (level.isClientSide || !CIOConfig.SINK_REQUIRE_PIPE_SUPPLY.get()) {
            return;
        }
        BlockPos lower = SinkStates.isUpperHalf(state) ? pos.below() : pos;
        if (level.getBlockEntity(lower) instanceof AlpineFixture.Sink sink
                && !sink.cio$tapOpen()
                && sink.cio$waterLevel() < AlpineFixture.Sink.BASIN_LEVELS
                && sink.cio$supply().amount() < AlpineFixture.sinkLevelCostMb()) {
            AlpineFixture.refuse(level, player, sink.cio$supply(), lower.above());
            cir.setReturnValue(InteractionResult.CONSUME);
        }
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true, require = 0)
    private void createinteroperable$manualFill(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                Player player, InteractionHand hand, BlockHitResult hit,
                                                CallbackInfoReturnable<ItemInteractionResult> cir) {
        if (!CIOConfig.SINK_REQUIRE_PIPE_SUPPLY.get() || CIOConfig.SINK_ALLOW_MANUAL_BUCKET_FILL.get()) {
            return;
        }
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        boolean waterBottle = stack.is(Items.POTION) && potion != null && potion.is(Potions.WATER);
        if (stack.is(Items.WATER_BUCKET) || waterBottle) {
            cir.setReturnValue(ItemInteractionResult.CONSUME); // CONSUME, not SKIP: SKIP would let the bucket pour onto the block
        }
    }

    @Inject(method = "animateTick", at = @At("HEAD"), cancellable = true, require = 0)
    private void createinteroperable$dripOnlyWhenSupplied(BlockState state, Level level, BlockPos pos,
                                                          RandomSource random, CallbackInfo ci) {
        if (CIOConfig.SINK_REQUIRE_PIPE_SUPPLY.get()
                && level.getBlockEntity(pos.below()) instanceof AlpineFixture.Sink sink
                && !sink.cio$tapOpen() && !sink.cio$supply().isSupplied()) {
            ci.cancel();
        }
    }
}
