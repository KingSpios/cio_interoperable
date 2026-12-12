package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.VillageManager;
import com.cio.createinteroperable.compat.TowntopiaHearthFires;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Warm steam heaters join TownTopia's list of leisure campfires and count as lit (see {@link TowntopiaHearthFires}). */
@Mixin(targets = "com.alex.test.village.brain.VillageCampfires", remap = false)
public abstract class TowntopiaCampfiresMixin {

    /** {@code read} has one return per path (graph missing, or the final list); RETURN covers them all. */
    @Inject(method = "read(Lcom/alex/test/village/VillageManager;Lnet/minecraft/server/level/ServerLevel;)Ljava/util/List;",
        at = @At("RETURN"), cancellable = true, require = 0)
    private static void cio$addHearths(VillageManager village, ServerLevel level, CallbackInfoReturnable<List<BlockPos>> cir) {
        List<BlockPos> widened = TowntopiaHearthFires.withHearths(cir.getReturnValue(), village, level);
        if (widened != cir.getReturnValue()) {
            cir.setReturnValue(widened);
        }
    }

    @Inject(method = "isLit(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)Z",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$hearthIsLit(ServerLevel level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaHearthFires.isWarmHearth(level, pos)) {
            cir.setReturnValue(true);
        }
    }
}
