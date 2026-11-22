package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Villagers open and close tall doors on their route. {@code tryUseRouteDoor} only reads the door, so it sees a
 * vanilla stand-in (oak or iron by Dramatic Doors' mob tag) and keeps its own distance, route and
 * shut-behind rules; the actual open / close in {@code setOpen} goes to Dramatic Doors.
 */
@Mixin(targets = "com.alex.test.village.RouteDoorHandler", remap = false)
public abstract class TowntopiaRouteDoorHandlerMixin {

    @WrapOperation(method = "tryUseRouteDoor", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private BlockState cio$seeTallDoor(ServerLevel level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }

    /** "Is someone standing in the doorway" checks two blocks high for a door, as for a vanilla one. Read only. */
    @WrapOperation(method = "isDoorwayOccupied", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private static BlockState cio$occupiedTallDoor(ServerLevel level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }

    @Inject(method = "setOpen(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/PathfinderMob;)V",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$openTallDoor(ServerLevel level, BlockPos anchor, boolean open, PathfinderMob npc,
                                         CallbackInfo ci) {
        BlockState state = level.getBlockState(anchor);
        if (TowntopiaDoors.isDoor(state)) {
            if (TowntopiaDoors.handOpens(state)) {
                TowntopiaDoors.setOpen(level, anchor, open, npc);
            }
            ci.cancel();
        }
    }

    @Inject(method = "handOpens(Lnet/minecraft/world/level/block/state/BlockState;)Z", at = @At("HEAD"),
        cancellable = true, require = 0)
    private static void cio$tallDoorHandOpens(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaDoors.isDoor(state)) {
            cir.setReturnValue(TowntopiaDoors.handOpens(state));
        }
    }
}
