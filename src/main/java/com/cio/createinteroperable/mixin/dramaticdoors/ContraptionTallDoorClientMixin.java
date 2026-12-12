package com.cio.createinteroperable.mixin.dramaticdoors;

import com.cio.createinteroperable.compat.DramaticDoorsTallDoors;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Client: an open/close of a Dramatic Doors tall sliding door on a contraption no longer rebuilds the client
 * contraption, so its block entity keeps animating the slide (Create exempts only its own SlidingDoorBlock).
 */
@Mixin(value = AbstractContraptionEntity.class, remap = false)
public abstract class ContraptionTallDoorClientMixin {

    @WrapWithCondition(method = "handleBlockChange", at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/contraptions/Contraption;resetClientContraption()V"), require = 0)
    private boolean cio$keepTallDoorAnimation(Contraption contraption, @Local StructureBlockInfo info,
                                              @Local(argsOnly = true) BlockState newState) {
        return !DramaticDoorsTallDoors.keepClientContraption(info.state(), newState);
    }
}
