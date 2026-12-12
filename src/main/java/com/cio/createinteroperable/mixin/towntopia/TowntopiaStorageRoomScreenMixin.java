package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.cio.createinteroperable.compat.TowntopiaPowerKits;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Set;

/**
 * Client, the storage room screen (its own copy of the schematic code): tall door cells (read only), and every CIO
 * Power Kit in or on the walls of the room drawn with a labelled box.
 */
@Mixin(targets = "com.alex.test.ui.screen.StorageRoomScreen", remap = false)
public abstract class TowntopiaStorageRoomScreenMixin {

    @Shadow
    private boolean addDraw(ClientLevel world, BlockPos pos, double dy, BlockPos target) {
        throw new AssertionError();
    }

    @Shadow
    private void addBlockBox(BlockPos pos, double y0, double y1, BlockPos target, String label) {
        throw new AssertionError();
    }

    @WrapOperation(method = "doorCells", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private BlockState cio$seeTallDoor(ClientLevel level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }

    /** {@code world} is null for a room in an unloaded area; then nothing is drawn, as for the rest of the shell. */
    @Inject(method = "addShell(Lnet/minecraft/client/multiplayer/ClientLevel;Ljava/util/Set;Ljava/util/Set;Ljava/util/List;)V",
        at = @At("TAIL"), require = 0)
    private void cio$drawPowerKits(ClientLevel world, Set<BlockPos> floor, Set<BlockPos> inside, List<BlockPos> doors,
                                   CallbackInfo ci) {
        for (BlockPos kit : TowntopiaPowerKits.find(world, inside)) {
            this.addDraw(world, kit, 0.0, null);
            this.addBlockBox(kit, 0.0, 1.0, null, TowntopiaPowerKits.LABEL);
        }
    }
}
