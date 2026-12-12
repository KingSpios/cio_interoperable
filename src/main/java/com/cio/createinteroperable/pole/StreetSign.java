package com.cio.createinteroperable.pole;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * A street sign hung on one side of a Utility Pole: what it says, the dye its
 * face is painted (null = the plain white face) and the sign item it was made
 * from, which a wrench gives back.
 */
public record StreetSign(String text, @Nullable DyeColor color, ResourceLocation item) {
    /** Longest text the sign screen takes. */
    public static final int MAX_TEXT = 32;

    public StreetSign withText(String text) {
        return new StreetSign(text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text, color, item);
    }

    public StreetSign withColor(@Nullable DyeColor color) {
        return new StreetSign(text, color, item);
    }

    /** The sign item it was made from. */
    public ItemStack itemStack() {
        return new ItemStack(BuiltInRegistries.ITEM.get(item));
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Text", text);
        if (color != null) {
            tag.putString("Color", color.getSerializedName());
        }
        tag.putString("Item", item.toString());
        return tag;
    }

    static StreetSign load(CompoundTag tag) {
        DyeColor color = tag.contains("Color") ? DyeColor.byName(tag.getString("Color"), null) : null;
        ResourceLocation item = ResourceLocation.tryParse(tag.getString("Item"));
        return new StreetSign(tag.getString("Text"), color,
                item != null ? item : ResourceLocation.withDefaultNamespace("oak_sign"));
    }
}
