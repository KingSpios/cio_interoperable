package com.cio.createinteroperable.mixin;

import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A sound channel's OpenAL source: the telephone relay seeks a synced sound there ({@code telephone.PhoneLineSound#seek}). */
@Mixin(Channel.class)
public interface ChannelAccessor {
    @Accessor("source")
    int cio$source();
}
