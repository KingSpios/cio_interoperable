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
 * Raid shelter: a building's open tall door is shut once nobody is left to come in. {@code keepShut} only reads the
 * door; the shutting goes through {@code RouteDoorHandler.shutDoorAt}, already routed to Dramatic Doors.
 */
@Mixin(targets = "com.alex.test.village.brain.ShelterDoor", remap = false)
public abstract class TowntopiaShelterDoorMixin {

    @WrapOperation(method = "keepShut", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private static BlockState cio$seeTallDoor(ServerLevel level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }
}
