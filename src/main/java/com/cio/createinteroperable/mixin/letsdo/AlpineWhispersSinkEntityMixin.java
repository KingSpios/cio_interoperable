package com.cio.createinteroperable.mixin.letsdo;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.letsdo.AlpineFixture;
import com.cio.createinteroperable.letsdo.PipeFluidBuffer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Plumbs Alpine Whispers 1.0.4+'s sink / washbasin ({@code SinkBlockEntity}).
 * Its tap fills the basin one level every 40 ticks while open; with
 * {@link CIOConfig#SINK_REQUIRE_PIPE_SUPPLY} on, each level now costs
 * {@link AlpineFixture#sinkLevelCostMb()} from the water pipes delivered
 * ({@link PipeFluidBuffer}), and the tap closes itself when that runs short —
 * so Alpine Whispers' falling-water and rising-surface animation only plays
 * while water really arrives. Opening a dry tap is refused in
 * {@code AlpineWhispersSinkBlockMixin}.
 *
 * <p>Targeted by name, non-required — a no-op without Alpine Whispers 1.0.4+
 * (earlier versions had no sink block entity).
 */
@Mixin(targets = "net.satisfy.alpinewhispers.core.block.entity.SinkBlockEntity", remap = false)
public abstract class AlpineWhispersSinkEntityMixin implements AlpineFixture.Sink {

    @Shadow
    private int waterLevel;
    @Shadow
    private boolean open;
    @Shadow
    private int fillTicks;

    @Shadow
    public abstract void toggle();

    @Unique
    private PipeFluidBuffer cio$supply;

    @Override
    public PipeFluidBuffer cio$supply() {
        if (cio$supply == null) {
            cio$supply = new PipeFluidBuffer((BlockEntity) (Object) this);
        }
        return cio$supply;
    }

    @Override
    public boolean cio$tapOpen() {
        return open;
    }

    @Override
    public int cio$waterLevel() {
        return waterLevel;
    }

    @Override
    public boolean cio$tickSupply() {
        if (!open || waterLevel >= BASIN_LEVELS) {
            return true;
        }
        int cost = AlpineFixture.sinkLevelCostMb();
        PipeFluidBuffer supply = cio$supply();
        if (supply.amount() < cost) {
            BlockEntity self = (BlockEntity) (Object) this;
            AlpineFixture.runDry(self.getLevel(), self.getBlockPos().above());
            toggle();
            return false;
        }
        if (fillTicks + 1 >= LEVEL_TICKS) {
            supply.take(cost); // Alpine Whispers raises the level later this same tick
        }
        return true;
    }

    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true, require = 0)
    private static void createinteroperable$payForWater(Level level, BlockPos pos, BlockState state,
                                                         @Coerce BlockEntity sink, CallbackInfo ci) {
        if (CIOConfig.SINK_REQUIRE_PIPE_SUPPLY.get() && sink instanceof AlpineFixture fixture
                && !fixture.cio$tickSupply()) {
            ci.cancel();
        }
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void createinteroperable$saveSupply(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo ci) {
        cio$supply().save(tag);
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void createinteroperable$loadSupply(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo ci) {
        cio$supply().load(tag);
    }
}
