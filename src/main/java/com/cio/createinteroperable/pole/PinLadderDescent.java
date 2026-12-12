package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Safety net for the pin ladder's sneak-to-descend ({@code mixin/PoleLadderClimbMixin}): after
 * each tick, a sneaking player in the ring who did not move down and is not standing on
 * something is moved down by hand. Only for the local player (a remote player's movement comes
 * from its own client), and only when the tick did not already descend, so it cannot double the speed.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class PinLadderDescent {
    private static final double SPEED = 0.15;

    private PinLadderDescent() {
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide() || !player.isLocalPlayer() || !player.isShiftKeyDown()
                || player.onGround() || player.getY() - player.yo < -0.05
                || !UtilityPolePinLadders.inRing(player.level(), player)) {
            return;
        }
        player.move(MoverType.SELF, new Vec3(0, -SPEED, 0));
        player.resetFallDistance();
    }
}
