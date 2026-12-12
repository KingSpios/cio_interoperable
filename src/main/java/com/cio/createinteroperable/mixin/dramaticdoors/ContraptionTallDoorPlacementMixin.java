package com.cio.createinteroperable.mixin.dramaticdoors;

import com.cio.createinteroperable.compat.DramaticDoorsTallDoors;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Disassembly: a Dramatic Doors tall sliding door goes back into the world with VISIBLE = !OPEN and POWERED off,
 * as Create does for its own sliding doors (Create's check matches only its own VISIBLE property instance).
 */
@Mixin(value = Contraption.class, remap = false)
public abstract class ContraptionTallDoorPlacementMixin {

    @ModifyArg(method = "addBlocksToWorld", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"),
        index = 1, require = 0)
    private BlockState cio$tallDoorVisible(BlockState state) {
        return DramaticDoorsTallDoors.onPlacedFromContraption(state);
    }
}
