package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.pipe.PipeKind;
import com.cio.createinteroperable.thermal.steam.SteamEnginePipeBlock;
import com.simibubi.create.content.kinetics.steamEngine.SteamEngineBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets a Create Steam Engine mount on a pipe (see {@link SteamEnginePipeBlock}):
 * Create's {@code canAttach} only accepts a Fluid Tank behind the engine.
 * <ul>
 *     <li>A plain fluid pipe of any {@link PipeKind} (Create's, or Create:
 *     Encased's andesite / brass / zinc) accepts an engine; placing one encases
 *     the pipe ({@link #createinteroperable$encasePipe}).</li>
 *     <li>An encased engine pipe accepts only the engine on its own engine face,
 *     so one engine fits per pipe block (the player is told why a second one
 *     won't go on, see {@code thermal.SteamEnginePipeEvents}).</li>
 * </ul>
 */
@Mixin(SteamEngineBlock.class)
public abstract class SteamEngineBlockMixin {

    @Inject(method = "canAttach", at = @At("HEAD"), cancellable = true)
    private static void createinteroperable$attachToPipe(LevelReader reader, BlockPos pos, Direction direction,
                                                         CallbackInfoReturnable<Boolean> cir) {
        BlockState target = reader.getBlockState(pos.relative(direction));
        if (target.getBlock() instanceof SteamEnginePipeBlock) {
            cir.setReturnValue(target.getValue(SteamEnginePipeBlock.ENGINE_FACE) == direction.getOpposite());
        } else if (PipeKind.ofPipe(target) != null) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "onPlace", at = @At("TAIL"))
    private void createinteroperable$encasePipe(BlockState state, Level level, BlockPos pos, BlockState oldState,
                                                boolean isMoving, CallbackInfo ci) {
        if (level.isClientSide) {
            return;
        }
        Direction face = SteamEngineBlock.getConnectedDirection(state);
        BlockPos pipePos = pos.relative(face.getOpposite());
        BlockState pipeState = level.getBlockState(pipePos);
        if (PipeKind.ofPipe(pipeState) != null) {
            SteamEnginePipeBlock.encase(level, pipePos, pipeState, face);
        }
    }
}
