package com.cio.createinteroperable.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.platform.NativeImage;
import org.lwjgl.util.freetype.FT_Face;
import org.spongepowered.asm.mixin.Mixin;

/**
 * The glyph upload's half of {@link TrueTypeFaceLockMixin}: rasterising a TrueType glyph
 * ({@code FT_Load_Glyph} into the face's glyph slot) holds the same face monitor as
 * {@code TrueTypeGlyphProvider.getGlyph}. The provider passes its own {@code face} object here, so
 * both lock the same instance.
 */
@Mixin(NativeImage.class)
public abstract class NativeImageFontLockMixin {
    @WrapMethod(method = "copyFromFont")
    private boolean cio$lockedCopyFromFont(FT_Face face, int index, Operation<Boolean> original) {
        if (face == null) {
            return original.call(face, index);
        }
        synchronized (face) {
            return original.call(face, index);
        }
    }
}
