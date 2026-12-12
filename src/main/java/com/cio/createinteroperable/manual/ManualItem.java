package com.cio.createinteroperable.manual;

import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.manual.client.ManualClient;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * The Interoperable Manual: a book that opens {@code ManualScreen}. Right-click opens it where it
 * was left; sneak + right-click on a block opens that block's page (sneaking skips the block's own
 * click, so every block reaches {@link #useOn}). Nothing is sent to the server: the manual is
 * client-side reading, and only the page-turn sound plays for others.
 */
public class ManualItem extends Item {
    public ManualItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            ManualClient.open(null);
        } else {
            level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.6f, 1f);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }
        Level level = context.getLevel();
        if (level.isClientSide) {
            BlockState state = level.getBlockState(context.getClickedPos());
            ManualClient.open(BuiltInRegistries.ITEM.getKey(state.getBlock().asItem()).toString());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CIOTooltips.summary(tooltip, Lang.component("manual.item.summary"));
        CIOTooltips.details(tooltip, Lang.component("manual.item.use"), Lang.component("manual.item.sneak"));
    }
}
