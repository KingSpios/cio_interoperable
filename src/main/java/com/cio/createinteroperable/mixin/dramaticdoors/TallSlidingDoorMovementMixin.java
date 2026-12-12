package com.cio.createinteroperable.mixin.dramaticdoors;

import com.cio.createinteroperable.compat.DramaticDoorsTallDoors;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Two bugs in Dramatic Doors 3.3.2's tall Create sliding doors on contraptions (see {@link DramaticDoorsTallDoors}):
 * <ul>
 *   <li>{@code tick} reads {@code Contraption.presentBlockEntities}, which Create 6.0.10 removed: NoSuchFieldError
 *       on every tick, a world that crashes on load. Redirected to a view over
 *       {@code Contraption.getBlockEntityClientSide}.</li>
 *   <li>Every part toggles itself, so parts flip twice and stay solid while the door looks open. Only the lower
 *       part drives the door now, and a toggle sets all three parts.</li>
 * </ul>
 * Matching a field instruction by name needs no such field to exist, so the redirect applies against 6.0.10.
 */
@Mixin(targets = "com.fizzware.dramaticdoors.neoforge.addons.create.TallSlidingDoorMovementBehaviour", remap = false)
public abstract class TallSlidingDoorMovementMixin {

    @Redirect(method = "tick", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
        target = "Lcom/simibubi/create/content/contraptions/Contraption;presentBlockEntities:Ljava/util/Map;"),
        require = 0)
    private Map<BlockPos, BlockEntity> cio$clientBlockEntities(Contraption contraption) {
        return DramaticDoorsTallDoors.presentBlockEntities(contraption);
    }

    @Inject(method = "tickOpen", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$lowerPartDrives(MovementContext context, boolean currentlyOpen, CallbackInfo ci) {
        if (DramaticDoorsTallDoors.skipPartTick(context)) {
            ci.cancel();
        }
    }

    @Inject(method = "toggleDoor", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$setWholeDoor(BlockPos pos, Contraption contraption, StructureBlockInfo info, CallbackInfo ci) {
        DramaticDoorsTallDoors.toggle(contraption, pos, info);
        ci.cancel();
    }
}
