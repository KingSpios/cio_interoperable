package com.cio.createinteroperable.inverter.cee;

import net.minecraft.core.BlockPos;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jetbrains.annotations.Nullable;

/** The block side of {@link ConverterAbuse}: repairing a burnt unit, and what it drops. */
public final class ConverterRepair {
    private ConverterRepair() {
    }

    @Nullable
    private static ConverterAbuse abuseOf(@Nullable BlockEntity be) {
        if (be instanceof InverterBlockEntity inverter) {
            return inverter.abuse();
        }
        RectifierState rectifier = RectifierState.of(be);
        return rectifier == null ? null : rectifier.abuse();
    }

    /** The result of clicking a burnt unit with the repair part, or null to carry on as usual. */
    @Nullable
    public static ItemInteractionResult use(ItemStack held, Level level, BlockPos pos, Player player) {
        BlockEntity be = level.getBlockEntity(pos);
        ConverterAbuse abuse = abuseOf(be);
        if (abuse == null || !abuse.repair(player, held)) {
            return null;
        }
        if (!level.isClientSide) {
            be.setChanged();
            level.sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A burnt unit is scrap: breaking it gives nothing back, so it can't be replaced for free. */
    public static boolean burnt(LootParams.Builder params) {
        ConverterAbuse abuse = abuseOf(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY));
        return abuse != null && abuse.isBurnt();
    }
}
