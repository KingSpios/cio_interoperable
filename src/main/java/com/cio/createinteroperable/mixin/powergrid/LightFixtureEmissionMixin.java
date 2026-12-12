package com.cio.createinteroperable.mixin.powergrid;

import com.cio.createinteroperable.cpg.spectral.SpectralBulbWard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Power Grid's bulb fixtures glow by their {@code POWER} blockstate alone; this
 * gives them NeoForge's position-aware {@code getLightEmission} (none of them
 * overrides it) so a fixture holding a UV / IR Bulb gives only a faint glow &mdash;
 * see {@link SpectralBulbWard#lightEmission}.
 */
@Mixin(targets = {
        "org.patryk3211.powergrid.electricity.light.fixture.LightFixtureBlock",
        "org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightBlock",
        "org.patryk3211.powergrid.general.ceilingtile.lamp.CeilingTileLampBlock"
})
public abstract class LightFixtureEmissionMixin {
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        return SpectralBulbWard.lightEmission(state, level, pos);
    }
}
