package com.cio.createinteroperable.pole.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.pole.StreetSign;
import com.cio.createinteroperable.pole.UtilityPoleBlock;
import com.cio.createinteroperable.pole.UtilityPoleFittings;
import com.cio.createinteroperable.pole.UtilityPoleNodes;
import com.cio.createinteroperable.pole.UtilityPoleSegment;
import com.cio.createinteroperable.pole.UtilityPoleSigns;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Draws what a Utility Pole's street signs say, and their paint, over the plate
 * the pole model draws ({@code street_sign}, drawn south: a flat plate at x 8,
 * y 0.5-4.5, z 11-27). Both readable faces, east and west, get the same: inside
 * the sign's 1 px rim (y 1.5-3.5, z 12-26) a dyed sign is the dye's colour (the
 * texture's white field, tinted), and the text is fitted to that field, black on
 * light colours and white on dark ones. Everything turns with the sign's side.
 */
public class StreetSignRenderer<T extends BlockEntity & UtilityPoleFittings> implements BlockEntityRenderer<T> {
    private static final ResourceLocation TEXTURE = CreateInteroperable.rl("block/utility_pole/street_sign");
    /** A texel of the sign face's white field (texture px, 32 x 32 sheet). */
    private static final float WHITE_U = 2.5f / 32, WHITE_V = 1.5f / 32;

    /** The field inside the rim, model px (drawn south). */
    private static final float FIELD_Y0 = 1.5f, FIELD_Y1 = 3.5f, FIELD_Z0 = 12, FIELD_Z1 = 26;
    private static final float PLATE_X = 8;
    /** How far off the plate the paint and the text float, px. */
    private static final float PAINT_OFFSET = 0.06f, TEXT_OFFSET = 0.12f;
    /** Eyeballed nudge of the text off the field's centre, px (user, 2026-10-26): down, and south along the plate. */
    private static final float TEXT_NUDGE_DOWN = 0.075f, TEXT_NUDGE_SOUTH = 0.075f;
    /** Rows of the font a line's glyphs fill (7 + a descender): what has to fit the field's height. */
    private static final float GLYPH_ROWS = 8;

    private static final int DARK_TEXT = 0xFF1E1E1E;
    private static final int LIGHT_TEXT = 0xFFFFFFFF;

    public StreetSignRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(T pole, float partialTick, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        UtilityPoleSigns signs = pole.signs();
        BlockState state = pole.getBlockState();
        if (signs.isEmpty() || !state.hasProperty(UtilityPoleBlock.SEGMENT)
                || state.getValue(UtilityPoleBlock.SEGMENT) == UtilityPoleSegment.BASE) {
            return;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            StreetSign sign = signs.at(side);
            if (sign == null) {
                continue;
            }
            ms.pushPose();
            ms.translate(0.5, 0, 0.5);
            ms.mulPose(Axis.YP.rotationDegrees(-UtilityPoleNodes.degrees(Direction.SOUTH, side)));
            ms.translate(-0.5, 0, -0.5);
            for (boolean east : new boolean[]{true, false}) {
                if (sign.color() != null) {
                    paint(ms, buffer, light, sign.color(), east);
                }
                text(ms, buffer, light, sign, east);
            }
            ms.popPose();
        }
    }

    /** The dye over the field, on the east (+x) or west face. */
    private static void paint(PoseStack ms, MultiBufferSource buffer, int light, DyeColor color, boolean east) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(TEXTURE);
        float u = sprite.getU(WHITE_U), v = sprite.getV(WHITE_V);
        int rgb = color.getTextureDiffuseColor();
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        float x = (PLATE_X + (east ? PAINT_OFFSET : -PAINT_OFFSET)) / 16;
        float y0 = FIELD_Y0 / 16, y1 = FIELD_Y1 / 16;
        // Counter-clockwise as seen from the face's own side: the near end is on the viewer's left.
        float zLeft = (east ? FIELD_Z1 : FIELD_Z0) / 16, zRight = (east ? FIELD_Z0 : FIELD_Z1) / 16;
        float nx = east ? 1 : -1;
        PoseStack.Pose pose = ms.last();
        VertexConsumer vc = buffer.getBuffer(RenderType.cutout());
        vc.addVertex(pose, x, y0, zLeft).setColor(r, g, b, 255).setUv(u, v).setLight(light).setNormal(pose, nx, 0, 0);
        vc.addVertex(pose, x, y0, zRight).setColor(r, g, b, 255).setUv(u, v).setLight(light).setNormal(pose, nx, 0, 0);
        vc.addVertex(pose, x, y1, zRight).setColor(r, g, b, 255).setUv(u, v).setLight(light).setNormal(pose, nx, 0, 0);
        vc.addVertex(pose, x, y1, zLeft).setColor(r, g, b, 255).setUv(u, v).setLight(light).setNormal(pose, nx, 0, 0);
    }

    /** The text, fitted to the field (width and height), centred, on the east or west face. */
    private static void text(PoseStack ms, MultiBufferSource buffer, int light, StreetSign sign, boolean east) {
        String text = sign.text();
        if (text.isBlank()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int width = Math.max(1, font.width(text));
        float scale = Math.min((FIELD_Z1 - FIELD_Z0) / 16 / width, (FIELD_Y1 - FIELD_Y0) / 16 / GLYPH_ROWS);
        ms.pushPose();
        ms.translate((PLATE_X + (east ? TEXT_OFFSET : -TEXT_OFFSET)) / 16, ((FIELD_Y0 + FIELD_Y1) / 2 - TEXT_NUDGE_DOWN) / 16,
                ((FIELD_Z0 + FIELD_Z1) / 2 + TEXT_NUDGE_SOUTH) / 16);
        // Text runs along the font's +x and faces its +z: turn that onto the face (east: +x -> -z; west: +x -> +z).
        ms.mulPose(Axis.YP.rotationDegrees(east ? 90 : -90));
        ms.scale(scale, -scale, scale);
        ms.translate(-width / 2f, -GLYPH_ROWS / 2, 0);
        font.drawInBatch(text, 0, 0, textColor(sign.color()), false, ms.last().pose(), buffer,
                Font.DisplayMode.POLYGON_OFFSET, 0, light);
        ms.popPose();
    }

    /** Black on the white face and on light dyes, white on dark ones (by perceived brightness). */
    static int textColor(DyeColor color) {
        if (color == null) {
            return DARK_TEXT;
        }
        int rgb = color.getTextureDiffuseColor();
        double luminance = (0.299 * (rgb >> 16 & 255) + 0.587 * (rgb >> 8 & 255) + 0.114 * (rgb & 255)) / 255;
        return luminance > 0.5 ? DARK_TEXT : LIGHT_TEXT;
    }

    /** The plate reaches 11 px into the next space: keep drawing while only that part is on screen. */
    @Override
    public AABB getRenderBoundingBox(T pole) {
        return new AABB(pole.getBlockPos()).inflate(1);
    }
}
