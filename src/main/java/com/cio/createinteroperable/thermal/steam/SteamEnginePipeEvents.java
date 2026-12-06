package com.cio.createinteroperable.thermal.steam;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Tells the player why a second Steam Engine won't go on a pipe that already
 * carries one (Create would otherwise just refuse silently — see
 * {@code SteamEngineBlockMixin}).
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class SteamEnginePipeEvents {

    private SteamEnginePipeEvents() {
    }

    @SubscribeEvent
    static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!CreateSteamBlocks.isSteamEngine(event.getItemStack())) {
            return;
        }
        Level level = event.getLevel();
        BlockPos clicked = event.getPos();
        BlockState state = level.getBlockState(clicked);
        if (!(state.getBlock() instanceof SteamEnginePipeBlock) || !SteamEnginePipeBlock.hasEngine(level, clicked, state)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        if (!level.isClientSide) {
            event.getEntity().displayClientMessage(
                    Lang.component("thermal.one_steam_engine_per_pipe").withStyle(ChatFormatting.GOLD), true);
        }
    }
}
