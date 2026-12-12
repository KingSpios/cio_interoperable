package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Butchers / ranchers leading an animal on a lead hold tall doors open on the way and close them after. The open
 * and close calls go through {@code RouteDoorHandler.openDoorAt / shutDoorAt}, already routed to Dramatic Doors.
 */
@Mixin(targets = "com.alex.test.village.villagers.butcher.lead.LeadDoorways", remap = false)
public abstract class TowntopiaLeadDoorwaysMixin {

    @Inject(method = "isDoorway(Lnet/minecraft/world/level/block/state/BlockState;)Z", at = @At("HEAD"),
        cancellable = true, require = 0)
    private static void cio$tallDoorway(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaDoors.isDoor(state)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "anchorOf(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/BlockPos;",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$tallDoorAnchor(ServerLevel level, BlockPos pos, CallbackInfoReturnable<BlockPos> cir) {
        BlockState state = level.getBlockState(pos);
        if (TowntopiaDoors.isDoor(state)) {
            cir.setReturnValue(TowntopiaDoors.lowerPos(pos, state).immutable());
        }
    }
}
