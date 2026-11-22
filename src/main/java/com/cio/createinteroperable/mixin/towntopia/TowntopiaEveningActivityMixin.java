package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Evening home entry: villagers open their tall front door, step in and shut it for the night. {@code isDoor} and
 * {@code setDoor} read a vanilla stand-in; {@code setDoor}'s final {@code DoorBlock.setOpen} goes to Dramatic Doors
 * instead, so the stand-in is never placed.
 */
@Mixin(targets = "com.alex.test.village.brain.EveningActivity", remap = false)
public abstract class TowntopiaEveningActivityMixin {

    @WrapOperation(method = {"isDoor", "setDoor"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private static BlockState cio$seeTallDoor(ServerLevel level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }

    @WrapOperation(method = "setDoor", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/DoorBlock;setOpen(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Z)V"),
        require = 0)
    private static void cio$setTallDoor(DoorBlock door, Entity entity, Level level, BlockState state, BlockPos pos,
                                        boolean open, Operation<Void> original) {
        if (!TowntopiaDoors.setOpenInstead(level, pos, open, entity)) {
            original.call(door, entity, level, state, pos, open);
        }
    }
}
