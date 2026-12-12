package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.pole.client.PoleFedClient;
import com.simibubi.create.api.equipment.goggles.IHaveHoveringInformation;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;

import java.util.List;

/**
 * The C:EE addon's computer, monitor and speaker gain Create's look-at readout, showing
 * "Energized by the pole" while a Utility Pole feeds them ({@link PoleFedClient}).
 */
@Mixin(targets = {
        "com.newclear.ccceaddon.block.entity.CEEComputerBlockEntity",
        "com.newclear.ccceaddon.block.entity.CEEMonitorBlockEntity",
        "com.newclear.ccceaddon.block.entity.CEESpeakerBlockEntity"
}, remap = false)
abstract class PoleFedTooltipMixin implements IHaveHoveringInformation {

    @Override
    public boolean addToTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        BlockEntity self = (BlockEntity) (Object) this;
        int before = tooltip.size();
        PoleFedClient.addLine(self.getLevel(), self.getBlockPos(), tooltip);
        return tooltip.size() > before;
    }
}
