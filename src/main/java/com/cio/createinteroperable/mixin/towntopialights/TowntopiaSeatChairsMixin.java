package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageChairs;
import com.cio.createinteroperable.compat.TowntopiaSeats;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** TownTopia's chair search accepts Refurbished chairs and sofas, and sees one a player is sitting on as taken. */
@Mixin(targets = "com.alex.test.village.VillageChairs", remap = false)
public abstract class TowntopiaSeatChairsMixin {

    @Shadow
    private static BlockPos approachTile(NavGraph graph, BlockPos chair, Direction front) {
        throw new AssertionError("mixin");
    }

    @Inject(method = "chairAt(Lnet/minecraft/server/level/ServerLevel;Lcom/alex/test/village/NavGraph;Lnet/minecraft/core/BlockPos;)Lcom/alex/test/village/VillageChairs$Chair;",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$refurbishedSeat(ServerLevel level, NavGraph graph, BlockPos pos,
                                            CallbackInfoReturnable<VillageChairs.Chair> cir) {
        if (!level.isLoaded(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (TowntopiaSeats.usable(state)) {
            Direction front = TowntopiaSeats.front(state);
            BlockPos approach = approachTile(graph, pos.immutable(), front);
            cir.setReturnValue(approach == null ? null : new VillageChairs.Chair(pos.immutable(), front, approach));
        }
    }

    @Inject(method = "isOccupied(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)Z",
        at = @At("RETURN"), cancellable = true, require = 0)
    private static void cio$playerOnSeat(ServerLevel level, BlockPos chair, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && TowntopiaSeats.playerSeated(level, chair)) {
            cir.setReturnValue(true);
        }
    }
}
