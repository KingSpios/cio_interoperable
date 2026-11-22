package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Route building treats a tall door like a vanilla one. Both methods only read the door:
 * <ul>
 *   <li>{@code kindOf}: steps through it are door steps (kind 1);</li>
 *   <li>{@code column} (the per-column collision boxes a step is checked against): vanilla doors and gates are
 *       skipped there, because the route door handler opens them on the way. Missing that, a closed tall door's
 *       collision cut the route just before it ("[FollowCut] a step the block shapes rule out ... feet
 *       tall_..._door", 0.1.373 playtest), so the door was never on the route, never opened, and the villager
 *       never reached their bed.</li>
 * </ul>
 */
@Mixin(targets = "com.alex.test.village.FollowRoute", remap = false)
public abstract class TowntopiaFollowRouteMixin {

    @WrapOperation(method = {"kindOf", "column"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private static BlockState cio$seeTallDoor(ServerLevel level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }
}
