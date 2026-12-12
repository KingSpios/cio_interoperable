"""Prepare the Letterino's bundled fonts for Minecraft 1.21.1's FreeType "ttf" provider.

Usage (fontTools >= 4.40):
    python -I prepare_fonts.py <download_dir> <assets_font_dir>

<download_dir> holds the upstream files exactly as fetched (see SKILL.md, "Fonts"):
    raw_Arimo.ttf  raw_ShareTechMono.ttf  raw_CourierPrime.ttf  raw_PoppinsLight.ttf
    raw_UnifrakturMaguntia.ttf  raw_ComicNeue.ttf  domitian/Domitian-Roman.otf
<assets_font_dir> is src/main/resources/assets/createinteroperable/font/letterino

What it does, per font:
  * Domitian ships as CFF (.otf). Minecraft refuses anything FreeType does not call "TrueType",
    so its cubic outlines are converted to quadratic glyf outlines (cu2qu).
  * Arimo is a variable font: pinned to its Regular instance (wght 400) so the file is static.
  * Fonts whose licence has a Reserved Font Name (Share Tech Mono, UnifrakturMaguntia) are copied
    byte for byte: OFL counts a subset as a modified version, which may not keep that name.
  * Everything else is subset to printable ASCII, Latin-1, Latin Extended-A, Greek, Cyrillic and a few
    punctuation marks (whatever of those the font has; a character it lacks falls back, glyph by glyph,
    to the Minecraft font through the JSON's reference provider).
  * Prints the metrics LetterinoFont needs (cap height, descender depth, H advance) at SIZE.
"""
import json
import os
import shutil
import sys

from fontTools import subset
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont, newTable
from fontTools.varLib import instancer

# Must match the "size" and "oversample" in the font JSONs and LetterinoFont.SIZE.
SIZE = 24
OVERSAMPLE = 4

FONTS = [
    # id, source file, Java enum name, may be modified (False = the licence has a Reserved Font Name:
    # OFL forbids a modified version, which includes a subset, from keeping that name, so it ships as is)
    ("sans", "raw_Arimo.ttf", "SANS", True),
    ("serif", "domitian/Domitian-Roman.otf", "SERIF", True),
    ("terminal", "raw_ShareTechMono.ttf", "TERMINAL", False),      # RFN 'Share'
    ("typewriter", "raw_CourierPrime.ttf", "TYPEWRITER", True),
    ("thin", "raw_PoppinsLight.ttf", "THIN", True),
    ("blackletter", "raw_UnifrakturMaguntia.ttf", "BLACKLETTER", False),  # RFN UnifrakturMaguntia
    ("comic", "raw_ComicNeue.ttf", "COMIC", True),
]

UNICODES = (list(range(0x20, 0x7F)) + list(range(0xA0, 0x180)) + list(range(0x370, 0x400)) + list(range(0x400, 0x500))
            + [0x2013, 0x2014, 0x2018, 0x2019, 0x201A, 0x201C, 0x201D, 0x201E, 0x2020, 0x2021,
               0x2022, 0x2026, 0x20AC, 0x2122])

DESCENDERS = "gjpqy"


def cff_to_glyf(font):
    """Replace a CFF table with quadratic glyf outlines (fontTools' otf2ttf recipe)."""
    glyph_order = font.getGlyphOrder()
    glyph_set = font.getGlyphSet()
    glyf = newTable("glyf")
    glyf.glyphOrder = glyph_order
    glyf.glyphs = {}
    for name in glyph_order:
        pen = TTGlyphPen(glyph_set)
        glyph_set[name].draw(Cu2QuPen(pen, max_err=1.0, reverse_direction=True))
        glyf.glyphs[name] = pen.glyph()
    font["loca"] = newTable("loca")
    font["glyf"] = glyf
    del font["CFF "]
    if "VORG" in font:
        del font["VORG"]
    font["maxp"] = newTable("maxp")
    maxp = font["maxp"]
    maxp.tableVersion = 0x00010000
    for attr in ("maxZones", "maxTwilightPoints", "maxStorage", "maxFunctionDefs", "maxInstructionDefs",
                 "maxStackElements", "maxSizeOfInstructions", "maxComponentElements"):
        setattr(maxp, attr, 0)
    maxp.maxZones = 1
    maxp.maxComponentDepth = 0
    post = font["post"]
    post.formatType = 2.0
    post.extraNames = []
    post.mapping = {}
    post.glyphOrder = glyph_order
    font["head"].glyphDataFormat = 0
    font.sfntVersion = "\x00\x01\x00\x00"
    font["glyf"].compile(font)  # fills bounding boxes
    font.recalcBBoxes = True


def metrics(font):
    upm = font["head"].unitsPerEm
    cmap = font.getBestCmap()
    glyf = font["glyf"]

    def bounds(ch):
        g = glyf[cmap[ord(ch)]]
        g.recalcBounds(glyf)
        return g.yMin, g.yMax

    cap = bounds("H")[1]
    desc = -min(bounds(c)[0] for c in DESCENDERS)
    adv = font["hmtx"][cmap[ord("H")]][0]
    scale = SIZE / upm
    return {
        "capUnits": round(cap * scale, 2),
        "descUnits": round(desc * scale, 2),
        # FreeType hints advances to whole pixels at SIZE * OVERSAMPLE
        "probeH": round(adv * scale * OVERSAMPLE) / OVERSAMPLE,
    }


def main(src, out):
    os.makedirs(out, exist_ok=True)
    report = {}
    for font_id, file, enum, modifiable in FONTS:
        path = os.path.join(out, font_id + ".ttf")
        if not modifiable:
            shutil.copyfile(os.path.join(src, file), path)
            check = TTFont(path)
            assert check.sfntVersion == "\x00\x01\x00\x00" and "glyf" in check, font_id + " is not TrueType"
            report[enum] = metrics(check) | {"bytes": os.path.getsize(path), "unmodified": True}
            continue
        font = TTFont(os.path.join(src, file))
        if "fvar" in font:
            font = instancer.instantiateVariableFont(font, {"wght": 400}, static=True)
        if "CFF " in font:
            cff_to_glyf(font)
        options = subset.Options()
        options.name_IDs = ["*"]
        options.name_languages = ["*"]
        options.notdef_outline = True
        options.layout_features = ["*"]
        sub = subset.Subsetter(options)
        sub.populate(unicodes=UNICODES)
        sub.subset(font)
        font.save(path)
        check = TTFont(path)
        assert check.sfntVersion == "\x00\x01\x00\x00" and "glyf" in check, font_id + " is not TrueType"
        report[enum] = metrics(check) | {"bytes": os.path.getsize(path)}
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
