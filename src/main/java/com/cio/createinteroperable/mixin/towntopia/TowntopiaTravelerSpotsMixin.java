package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Visiting travellers don't pick a tall doorway (or the tile in front of one) as a place to stand. Read only. */
@Mixin(targets = "com.alex.test.village.visitors.TravelerGatheringSpots", remap = false)
public abstract class TowntopiaTravelerSpotsMixin {

    @WrapOperation(method = {"reachableNearDoor", "isBesideDoor", "blocksDoor"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private static BlockState cio$seeTallDoor(ServerLevel level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }
}
