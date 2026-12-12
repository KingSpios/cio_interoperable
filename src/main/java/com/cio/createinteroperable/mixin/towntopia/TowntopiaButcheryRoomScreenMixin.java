package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Client: the butchery room screen calls a tall-door entrance a single door rather than an opening. {@code buildRoom}
 * reads two states (floor tiles and the entrance); a floor tile is never a door, so only the entrance changes.
 */
@Mixin(targets = "com.alex.test.ui.screen.ButcheryRoomScreen", remap = false)
public abstract class TowntopiaButcheryRoomScreenMixin {

    @WrapOperation(method = "buildRoom", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private BlockState cio$seeTallDoor(ClientLevel level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }
}
