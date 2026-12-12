package com.cio.createinteroperable.goggles;

import com.cio.createinteroperable.Lang;
import com.simibubi.create.content.equipment.goggles.GogglesItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Radio Goggles: Create's Engineer's Goggles (every goggle readout, via
 * {@link GogglesItem#addIsWearingPredicate}) that also show the rings radiating from
 * ComputerCraft CEE Addon antennas on the air.
 */
public class RadioGogglesItem extends GogglesItem {

    public RadioGogglesItem(Properties properties) {
        super(properties);
    }

    public static boolean isWorn(Player player) {
        return player.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof RadioGogglesItem;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Lang.component("radio_goggles.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
