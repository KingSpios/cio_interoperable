package com.cio.createinteroperable.letterino;

import java.util.Locale;

/**
 * The typefaces a Letterino can be set in: the Minecraft font plus seven open fonts bundled as
 * TrueType files under {@code assets/createinteroperable/font/letterino/} (licences beside them).
 * Pure data, shared by both sides: the server only stores which one was chosen; each client decides
 * whether it can draw it and falls back to {@link #MINECRAFT} when it cannot (see
 * {@code LetterinoFonts} on the client).
 *
 * <p>Metrics are in Minecraft font units, where the baseline sits at {@link #BASELINE} for every font
 * (vanilla's bitmap font and its FreeType "ttf" provider agree on that). The bundled fonts are loaded
 * at {@link #SIZE} units per em (the JSONs' {@code "size"}), so their numbers come from
 * {@code .claude/skills/letterino/prepare_fonts.py}, which measured them; re-run it and copy them here
 * if a font file changes.</p>
 *
 * @param family   the typeface's own name, shown on the font tiles in its own face
 * @param cap      height of a capital H above the baseline
 * @param desc     depth of the deepest descender (g j p q y) below the baseline
 * @param probe    the advance of "H": a client whose measured "H" differs has not loaded the font
 * @param trailing blank units at the end of every glyph's advance (the bitmap font's 1 px gap)
 */
public enum LetterinoFont {
    MINECRAFT("minecraft", "Minecraft", 7F, 1F, 6F, 1F),
    /** Arimo: metric-compatible with Arial. SIL OFL 1.1. */
    SANS("sans", "Arimo", 16.51F, 4.98F, 17.25F, 0F),
    /** Domitian: a Palatino clone (URW Palladio), converted to TrueType outlines. SIL OFL 1.1. */
    SERIF("serif", "Domitian", 16.61F, 6.79F, 20F, 0F),
    /** Share Tech Mono: a "cyber" terminal face. SIL OFL 1.1, shipped unmodified (Reserved Font Name). */
    TERMINAL("terminal", "Share Tech", 16.8F, 4.08F, 13F, 0F),
    /** Courier Prime: a typewriter serif. SIL OFL 1.1. */
    TYPEWRITER("typewriter", "Courier Prime", 13.91F, 4.82F, 14.5F, 0F),
    /** Poppins Light: a sleek, thin geometric sans. SIL OFL 1.1. */
    THIN("thin", "Poppins", 16.78F, 6.43F, 16.25F, 0F),
    /** UnifrakturMaguntia: an Old English blackletter. SIL OFL 1.1, shipped unmodified (Reserved Font Name). */
    BLACKLETTER("blackletter", "Maguntia", 18.59F, 5.06F, 17.5F, 0F),
    /** Comic Neue: the open Comic Sans alternative. SIL OFL 1.1. */
    COMIC("comic", "Comic Neue", 16.2F, 4.8F, 17.25F, 0F);

    /** Where the baseline sits in every font, in font units below the line's top. */
    public static final float BASELINE = 7F;
    /** The bundled fonts' size in font units per em (their JSONs' {@code "size"}). */
    public static final float SIZE = 24F;

    public final String id;
    /** The typeface's own name (a proper name, never translated; Latin letters every font has). */
    public final String family;
    public final float cap;
    public final float desc;
    public final float probe;
    public final float trailing;

    LetterinoFont(String id, String family, float cap, float desc, float probe, float trailing) {
        this.id = id;
        this.family = family;
        this.cap = cap;
        this.desc = desc;
        this.probe = probe;
        this.trailing = trailing;
    }

    /** Whether the font comes from a bundled TrueType file (everything but the Minecraft font). */
    public boolean bundled() {
        return this != MINECRAFT;
    }

    /** The lang key of the font's name. */
    public String key() {
        return "letterino.font." + id;
    }

    /** The font with this id; the Minecraft font for an unknown or missing id. */
    public static LetterinoFont byId(String id) {
        if (id != null) {
            String wanted = id.toLowerCase(Locale.ROOT);
            for (LetterinoFont f : values()) {
                if (f.id.equals(wanted)) {
                    return f;
                }
            }
        }
        return MINECRAFT;
    }
}
