package com.cio.createinteroperable.mixin.powergrid;

import com.cio.createinteroperable.cpg.spectral.SpectralBulbWard;
import com.cio.createinteroperable.modules.PowerGridModule;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightBlockEntity;
import org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightLightBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A Factory Light holding a UV / IR Bulb projects CIO's faint
 * {@link com.cio.createinteroperable.cpg.spectral.SpectralBeamLightBlock} down its beam
 * instead of PG's light 10/15 blocks &mdash; same reach (to the first solid
 * block, at most PG's projection range) &mdash; replacing any PG left; unlit,
 * it clears both. PG's own projected blocks only remove themselves once no lit
 * Factory Light is above, so a lit spectral one would otherwise keep them.
 */
@Mixin(targets = "org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightBlockEntity")
public abstract class FactoryLightProjectionMixin {
    @Inject(method = "projectDown()V", at = @At("HEAD"), cancellable = true)
    private void createinteroperable$spectralProjection(CallbackInfo ci) {
        FactoryLightBlockEntity self = (FactoryLightBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null || SpectralBulbWard.kindOf(self.getBulbState()) == null) {
            return;
        }
        Block beam = PowerGridModule.SPECTRAL_BEAM_LIGHT.get();
        boolean lit = self.getPowerLevel() > 0;
        for (int i = 1; i < FactoryLightBlockEntity.projectionDistance(); i++) {
            BlockPos pos = self.getBlockPos().below(i);
            BlockState state = level.getBlockState(pos);
            boolean ours = state.is(beam);
            boolean pgs = state.getBlock() instanceof FactoryLightLightBlock;
            if (lit) {
                if (ours) {
                    continue;
                }
                if (!pgs && !state.isAir()) {
                    break;
                }
                level.setBlock(pos, beam.defaultBlockState(), 11);
            } else {
                if (!ours && !pgs) {
                    break;
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 11);
            }
        }
        ci.cancel();
    }
}
