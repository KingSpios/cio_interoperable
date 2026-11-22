package com.cio.createinteroperable.powerkit;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.Nullable;

/**
 * The Domestic (tier 2) and Commercial (tier 3) Power Kits' paint: a dye
 * used on the kit repaints its body box ({@link #COLOR}). {@link Color#FACTORY}
 * is the kit as it comes &mdash; the Domestic kit's vault blue, the
 * Commercial kit's white &mdash; and every dye is a texture generated at build
 * time from the kit's white panel (see {@code src/main/dyeable/}), which the
 * client swaps in for the body box ({@code PowerKitPaintModel}). Shared by
 * both grids' kits; no Power Grid / Electro Energetics types here.
 */
public final class PowerKitPaint {
    public static final EnumProperty<Color> COLOR = EnumProperty.create("color", Color.class);

    private PowerKitPaint() {
    }

    /** The kit's paint: as it comes, or one of the 16 dyes. */
    public enum Color implements StringRepresentable {
        FACTORY(null),
        WHITE(DyeColor.WHITE), ORANGE(DyeColor.ORANGE), MAGENTA(DyeColor.MAGENTA), LIGHT_BLUE(DyeColor.LIGHT_BLUE),
        YELLOW(DyeColor.YELLOW), LIME(DyeColor.LIME), PINK(DyeColor.PINK), GRAY(DyeColor.GRAY),
        LIGHT_GRAY(DyeColor.LIGHT_GRAY), CYAN(DyeColor.CYAN), PURPLE(DyeColor.PURPLE), BLUE(DyeColor.BLUE),
        BROWN(DyeColor.BROWN), GREEN(DyeColor.GREEN), RED(DyeColor.RED), BLACK(DyeColor.BLACK);

        @Nullable
        public final DyeColor dye;

        Color(@Nullable DyeColor dye) {
            this.dye = dye;
        }

        public static Color of(DyeColor dye) {
            return valueOf(dye.name());
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * A dye used on a dyeable kit paints it (one dye used up, unless in
     * creative); the same colour again does nothing. Null when {@code stack}
     * isn't a dye or the kit can't be painted, so the click goes on as before.
     */
    @Nullable
    public static ItemInteractionResult tryDye(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player) {
        if (!(stack.getItem() instanceof DyeItem dyeItem) || !state.hasProperty(COLOR)) {
            return null;
        }
        Color color = Color.of(dyeItem.getDyeColor());
        if (state.getValue(COLOR) == color) {
            return ItemInteractionResult.CONSUME;
        }
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(COLOR, color), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 1f, 1f);
            if (!player.isCreative()) {
                stack.shrink(1);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
}
