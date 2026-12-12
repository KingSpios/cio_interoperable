package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.entity.NpcEntity;
import com.cio.createinteroperable.compat.TowntopiaSeats;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** {@code sitOnChair} for a Refurbished chair or sofa; TownTopia's own chairs go through the original. */
@Mixin(targets = "com.alex.test.entity.NpcEntity", remap = false)
public abstract class TowntopiaSeatNpcMixin {

    @Inject(method = "sitOnChair(Lnet/minecraft/core/BlockPos;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$sitOnRefurbished(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        NpcEntity npc = (NpcEntity) (Object) this;
        if (TowntopiaSeats.seatable(npc.level().getBlockState(pos))) {
            cir.setReturnValue(TowntopiaSeats.sit(npc, pos));
        }
    }
}
