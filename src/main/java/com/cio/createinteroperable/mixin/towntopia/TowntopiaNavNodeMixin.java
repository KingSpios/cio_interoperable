package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Portal kind of a tall door: 1 (opened by hand) for Dramatic Doors' mob-interactable ones, else 2 (locked). */
@Mixin(targets = "com.alex.test.village.NavNode", remap = false)
public abstract class TowntopiaNavNodeMixin {

    @Inject(method = "portalKindOf(Lnet/minecraft/world/level/block/Block;)B", at = @At("HEAD"),
        cancellable = true, require = 0)
    private static void cio$tallDoorKind(Block block, CallbackInfoReturnable<Byte> cir) {
        if (TowntopiaDoors.isDoorBlock(block)) {
            cir.setReturnValue(TowntopiaDoors.portalKind(block));
        }
    }
}
