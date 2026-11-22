package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.telephone.TelephoneListeners;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * The switch on Urban Decor's speaker ({@link UrbanSpeaker}): a bare-hand click (not sneaking)
 * turns it on or off; off, it falls silent at once. Registered with the radio receivers
 * ({@code modules.ComputerModule}), the only thing it plays.
 */
public final class UrbanSpeakers {

    private UrbanSpeakers() {
    }

    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
                || event.getEntity().isSecondaryUseActive()) {
            return;
        }
        BlockEntity be = event.getLevel().getBlockEntity(event.getPos());
        if (!(be instanceof UrbanSpeaker speaker)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getLevel() instanceof ServerLevel level) {
            BlockPos pos = event.getPos().immutable();
            boolean on = !speaker.cio$speakerOn();
            speaker.cio$setSpeakerOn(on);
            level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3f, on ? 0.6f : 0.5f);
            event.getEntity().displayClientMessage(Lang.component(on ? "urban_speaker.on" : "urban_speaker.off"), true);
        }
    }

    /** The speaker at {@code pos} stopped being able to sound (switched off, out of power): silent now. */
    public static void silence(BlockEntity be) {
        if (be.getLevel() instanceof ServerLevel level) {
            TelephoneListeners.silence(level, be.getBlockPos());
        }
    }
}
