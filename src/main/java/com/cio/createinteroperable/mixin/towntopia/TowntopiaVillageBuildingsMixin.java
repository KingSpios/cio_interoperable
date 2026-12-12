package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/**
 * Item-frame registration ({@code findDoorNear}, the town hall scan, "entrance still standing") and the
 * existing-buildings auto scan find a Dramatic Doors tall door by its lower part.
 */
@Mixin(targets = "com.alex.test.village.VillageBuildings", remap = false)
public abstract class TowntopiaVillageBuildingsMixin {

    @Shadow
    @Final
    private Set<BlockPos> autoScanDoors;

    @Inject(method = "isDoorBase(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$tallDoorBase(Level level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaDoors.isDoorBase(level.getBlockState(pos))) {
            cir.setReturnValue(true);
        }
    }

    /** The one-shot scan at founding reads each nav node's feet block; a tall door's lower part reads as a door base. */
    @WrapOperation(method = "scanExistingRooms", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private BlockState cio$foundingScanTallDoor(ServerLevel level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }

    /** The auto scan's per-node loop checks doors inline; its gate check right after sees the same position. */
    @WrapOperation(method = "tickExistingBuildingsScan", at = @At(value = "INVOKE",
        target = "Lcom/alex/test/village/VillageBuildings;isGateBase(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z"),
        require = 0)
    private boolean cio$collectTallDoors(Level level, BlockPos pos, Operation<Boolean> original) {
        if (TowntopiaDoors.isDoorBase(level.getBlockState(pos))) {
            this.autoScanDoors.add(pos.immutable());
        }
        return original.call(level, pos);
    }
}
