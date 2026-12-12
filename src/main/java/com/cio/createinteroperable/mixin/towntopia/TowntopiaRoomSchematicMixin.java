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
 * Client, the shared room schematic (house, butchery, mine and ranch screens):
 * <ul>
 *   <li>marks a tall door (and its double-door leaf) as the door cells (read only);</li>
 *   <li>draws every CIO Power Kit in or on the walls of the room, with a labelled box.</li>
 * </ul>
 */
@Mixin(targets = "com.alex.test.ui.screen.RoomSchematicView", remap = false)
public abstract class TowntopiaRoomSchematicMixin {

    @Shadow
    abstract boolean addDraw(ClientLevel world, BlockPos pos, double dy, BlockPos target);

    @Shadow
    abstract void addBlockBox(BlockPos pos, double y0, double y1, BlockPos target, String label);

    @WrapOperation(method = "doorCells", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private static BlockState cio$seeTallDoor(ClientLevel level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }

    /** The 6-argument {@code addShell} delegates to this one, so every room screen passes through here. */
    @Inject(method = "addShell(Lnet/minecraft/client/multiplayer/ClientLevel;Ljava/util/Set;Ljava/util/Set;Ljava/util/List;Lnet/minecraft/core/BlockPos;Ljava/lang/String;Z)V",
        at = @At("TAIL"), require = 0)
    private void cio$drawPowerKits(ClientLevel world, Set<BlockPos> floor, Set<BlockPos> inside, List<BlockPos> doors,
                                   BlockPos doorTarget, String doorLabel, boolean walls, CallbackInfo ci) {
        for (BlockPos kit : TowntopiaPowerKits.find(world, inside)) {
            this.addDraw(world, kit, 0.0, null);
            this.addBlockBox(kit, 0.0, 1.0, null, TowntopiaPowerKits.LABEL);
        }
    }
}
