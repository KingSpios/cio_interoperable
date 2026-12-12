package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The builder desk's "what room is this blueprint" guess counts a tall door (once, by its lower part) as a door. */
@Mixin(targets = "com.alex.test.village.villagers.builder.blueprint.BlueprintRoomGuess$Counts", remap = false)
public abstract class TowntopiaBlueprintGuessMixin {

    @Shadow
    int doors;

    @Inject(method = "add(Lnet/minecraft/world/level/block/state/BlockState;I)V", at = @At("HEAD"),
        cancellable = true, require = 0)
    private void cio$countTallDoor(BlockState state, int n, CallbackInfo ci) {
        if (TowntopiaDoors.isDoor(state)) {
            if (TowntopiaDoors.isDoorBase(state)) {
                this.doors += n;
            }
            ci.cancel();
        }
    }
}
