package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Raid warlords pound on a closed tall door (its lower part) with someone inside, as on a vanilla one. */
@Mixin(targets = "com.alex.test.village.raid.warlord.WarlordPoundGoal", remap = false)
public abstract class TowntopiaWarlordPoundMixin {

    @Inject(method = "closedDoor(Lnet/minecraft/world/level/block/state/BlockState;)Z", at = @At("HEAD"),
        cancellable = true, require = 0)
    private static void cio$closedTallDoor(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaDoors.isDoor(state)) {
            cir.setReturnValue(TowntopiaDoors.isDoorBase(state) && !state.getValue(BlockStateProperties.OPEN));
        }
    }
}
