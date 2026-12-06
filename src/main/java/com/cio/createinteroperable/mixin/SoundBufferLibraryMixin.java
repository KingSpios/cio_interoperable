package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.telephone.client.PhoneLineSound;
import com.mojang.blaze3d.audio.SoundBuffer;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Short sounds heard down a telephone line: a {@link PhoneLineSound} asks for the twin
 * file name of the sound it plays, answered here with the original, filtered, in Minecraft's
 * own buffer cache (so it is filtered once, and released on a resource reload like the rest).
 */
@Mixin(SoundBufferLibrary.class)
public abstract class SoundBufferLibraryMixin {
    @Shadow
    @Final
    private ResourceProvider resourceManager;

    @Shadow
    @Final
    private Map<ResourceLocation, CompletableFuture<SoundBuffer>> cache;

    @Inject(method = "getCompleteBuffer", at = @At("HEAD"), cancellable = true)
    private void cio$phoneLineBuffer(ResourceLocation file, CallbackInfoReturnable<CompletableFuture<SoundBuffer>> cir) {
        if (PhoneLineSound.originalFile(file) != null) {
            cir.setReturnValue(cache.computeIfAbsent(file, twin -> PhoneLineSound.filteredBuffer(resourceManager, twin)));
        }
    }
}
