package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.telephone.SongTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.LevelEvent;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands the jukebox song level events (start and stop) to {@link SongTracker}, so a song is
 * heard down a telephone line whatever plays it: a jukebox, or another mod's music block
 * using the same event.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelSongMixin {
    @Inject(method = "levelEvent(Lnet/minecraft/world/entity/player/Player;ILnet/minecraft/core/BlockPos;I)V", at = @At("HEAD"))
    private void cio$trackSong(@Nullable Player player, int type, BlockPos pos, int data, CallbackInfo ci) {
        if (type == LevelEvent.SOUND_PLAY_JUKEBOX_SONG || type == LevelEvent.SOUND_STOP_JUKEBOX_SONG) {
            SongTracker.onLevelEvent((ServerLevel) (Object) this, type, pos, data);
        }
    }
}
