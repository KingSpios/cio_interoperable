package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The village nav graph treats every part of a Dramatic Doors tall door the way it treats a vanilla door: not a
 * floor, passable, a portal (which is what stops the room scan at the doorway), crossed only along its axis.
 */
@Mixin(targets = "com.alex.test.village.NavGraph", remap = false)
public abstract class TowntopiaNavGraphMixin {

    @Inject(method = "isSolidSurface(Lnet/minecraft/world/level/Level;III)Z", at = @At("HEAD"),
        cancellable = true, require = 0)
    private static void cio$doorIsNoFloor(Level level, int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaDoors.isDoor(level.getBlockState(new BlockPos(x, y, z)))) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isPassable(Lnet/minecraft/world/level/Level;III)Z", at = @At("HEAD"),
        cancellable = true, require = 0)
    private static void cio$doorIsPassable(Level level, int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaDoors.isDoor(level.getBlockState(new BlockPos(x, y, z)))) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "isNavigationNeutral(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$doorMatters(Level level, BlockPos pos, BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaDoors.isDoor(state)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "portalAxis(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/core/Direction$Axis;",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$doorAxis(BlockState state, CallbackInfoReturnable<Direction.Axis> cir) {
        if (TowntopiaDoors.isDoor(state)) {
            cir.setReturnValue(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis());
        }
    }

    /** Locked (non-mob-interactable) tall doors count as shut iron doors while closed, so routes avoid them. */
    @WrapOperation(method = "refreshShutIronDoors", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0)
    private BlockState cio$shutTallDoor(Level level, BlockPos pos, Operation<BlockState> original) {
        return TowntopiaDoors.vanillaProxy(original.call(level, pos));
    }

    /**
     * {@code makeNode} passes {@code portal = feet is DoorBlock or FenceGateBlock} next to
     * {@code NavNode.portalKindOf(feet)}, which {@link TowntopiaNavNodeMixin} answers for tall doors.
     */
    @ModifyArg(method = "makeNode", at = @At(value = "INVOKE",
        target = "Lcom/alex/test/village/NavNode;<init>(IIIDLnet/minecraft/world/level/block/Block;ZZZZZZBB)V"),
        index = 5, require = 0)
    private static boolean cio$doorIsPortal(int x, int z, int surfY, double standY, Block surface, boolean portal,
                                            boolean a, boolean b, boolean c, boolean openTrapdoor,
                                            boolean besideCauldron, byte halfStepSides, byte portalKind) {
        return portal || portalKind != 0;
    }
}
