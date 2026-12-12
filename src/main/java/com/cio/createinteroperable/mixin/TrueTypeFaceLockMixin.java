package com.cio.createinteroperable.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.TrueTypeGlyphProvider;
import it.unimi.dsi.fastutil.ints.IntSet;
import org.lwjgl.util.freetype.FT_Face;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Makes one TrueType font face safe to read from several threads: every read of a provider's
 * FreeType face holds that face's monitor ({@link NativeImageFontLockMixin} takes the same one for
 * the glyph upload).
 *
 * <p>Vanilla 1.21.1 {@code FontManager.finalizeProviderLoading} runs one background task per font set,
 * in parallel, and calls {@code getGlyph} on every provider of the set for every glyph. A provider a
 * font {@code reference}s is shared between sets, and {@code getGlyph} does {@code FT_Load_Glyph}
 * into the face's single glyph slot with no lock (only face creation / deletion hold
 * {@code FreeTypeUtil.LIBRARY_LOCK}). So any TrueType face reachable from two font sets (a font mod
 * such as I-Want-A-Better-Font making {@code minecraft:default} TrueType, a resource pack doing the
 * same to {@code minecraft:include/default}, ...) is hit from several threads at once and the game
 * crashes natively while loading. Different faces still load in parallel; after loading only the
 * render thread reads a face, so the monitor is uncontended.</p>
 */
@Mixin(TrueTypeGlyphProvider.class)
public abstract class TrueTypeFaceLockMixin {
    @Shadow
    private FT_Face face;

    @WrapMethod(method = "getGlyph")
    private GlyphInfo cio$lockedGetGlyph(int character, Operation<GlyphInfo> original) {
        FT_Face f = face;
        if (f == null) {
            return original.call(character); // closed: vanilla throws its own error
        }
        synchronized (f) {
            return original.call(character);
        }
    }

    @WrapMethod(method = "getSupportedGlyphs")
    private IntSet cio$lockedGetSupportedGlyphs(Operation<IntSet> original) {
        FT_Face f = face;
        if (f == null) {
            return original.call();
        }
        synchronized (f) {
            return original.call();
        }
    }
}
