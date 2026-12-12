package com.cio.createinteroperable.letterino.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.letterino.LetterinoGlow.Power;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import com.cio.createinteroperable.letterino.Letterino;
import com.cio.createinteroperable.letterino.LetterinoBlockEntity;
import com.cio.createinteroperable.letterino.LetterinoFlow;
import com.cio.createinteroperable.letterino.LetterinoFont;
import com.cio.createinteroperable.letterino.LetterinoGlow;
import com.cio.createinteroperable.letterino.LetterinoSettings;

/**
 * Draws a Letterino's slice of its panel's sign: the backing (planks, wool, iron) and the letters.
 *
 * <p>Everything is drawn in the block's own frame, facing south (the model's), turned by the
 * block's facing, on the lettering plane just in front of the model's display plane. The panel's
 * letters are placed by {@link LetterinoFlow} (block perfect or auto fit) in panel coordinates; each
 * block draws the letters assigned to its column, which may reach into the blocks beside and above it
 * (letters may be up to 3 blocks tall), and the backing of its own column, up to the lettering height.
 * Letters are drawn in the panel's font if this client can draw it ({@link LetterinoFonts}), else in
 * Minecraft's own; full-bright while the sign is powered, with a faint halo; unpowered they are dark
 * tubes lit only by the world.</p>
 */
public class LetterinoRenderer extends SafeBlockEntityRenderer<LetterinoBlockEntity> {
    private static final float PX = 1F / 16F;
    /** Backing in front of the model's plane, letters in front of the backing (blocks). */
    private static final float BACKING_LIFT = 0.004F, LETTER_LIFT = 0.024F, HALO_LIFT = 0.009F, HALO_STEP = 0.003F;
    /** The artist's letter_back strips sit 0.11 px behind the display plane. */
    private static final float SUPPORT_DEPTH = 0.11F * PX;
    private static final ResourceLocation SUPPORT_TEXTURE = CreateInteroperable.rl("block/back_support");

    private final Font font;

    public LetterinoRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    @Override
    protected void renderSafe(LetterinoBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof Letterino.Sign) || be.getLevel() == null) {
            return;
        }
        LetterinoSettings s = be.settings();
        int panel = be.panelLength();
        LetterinoFonts.MeasuredFont font = LetterinoFonts.measure(s.font, s.bold, s.italic);
        double time = be.getLevel().getGameTime() + partialTicks;
        double phase = be.phase(time);
        LetterinoFlow.Result layout = LetterinoFlow.compute(s, panel, be.headroom(), font, (int) (phase / 8.0));
        float plane = (float) (state.getValue(Letterino.OFFSET).plane * PX);

        Letterino.Mount mount = state.getValue(Letterino.MOUNT);

        ms.pushPose();
        ms.translate(0.5, 0, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(-state.getValue(Letterino.FACING).toYRot()));
        ms.translate(-0.5, 0, -0.5);

        // the text frame: the block's face turned by the mount (a column's text runs up or down, an
        // upside-down hanging sign's right to left); x along the text, y towards the letters' tops
        ms.pushPose();
        roll(ms, mount.textRoll);
        // the model's 1 px base strip sits at the letters' feet, or at their heads on an upright hanging sign
        // (a hidden plate leaves nothing to trim: the backing fills the whole face)
        boolean stripOnTop = (mount.modelRoll - mount.textRoll + 360) % 360 == 180;
        boolean plate = state.getValue(Letterino.PLATE);
        if (s.background != LetterinoSettings.Background.TRANSPARENT) {
            drawBacking(ms, buffer, light, plane + BACKING_LIFT, layout.rows(), sprite(s), plate, stripOnTop);
        } else {
            drawSupports(ms, buffer, light, plane - SUPPORT_DEPTH, layout.rows());
        }
        ms.popPose();
        if (!s.text.isEmpty()) {
            if (s.both && viewerBehind(be, state, plane)) {
                // the back of the sign: turn the frame half a turn about the block's centre, so the text
                // reads from behind; its plane lies the other way. A row starts at the chain's other end.
                // A column keeps its reading direction (up stays up), so its blocks keep their order and
                // the letters' tops point the other way: the lines shift back over the same blocks.
                ms.translate(0.5, 0, 0.5);
                ms.mulPose(Axis.YP.rotationDegrees(180F));
                ms.translate(-0.5, 0, -0.5);
                roll(ms, mount.textRoll);
                if (mount.column()) {
                    ms.translate(0, 1 - layout.rows(), 0);
                    drawLetters(be, s, layout, font, ms, buffer, light, 1F - plane, phase, time, be.panelIndex());
                } else {
                    drawLetters(be, s, layout, font, ms, buffer, light, 1F - plane, phase, time, panel - 1 - be.panelIndex());
                }
            } else {
                roll(ms, mount.textRoll);
                drawLetters(be, s, layout, font, ms, buffer, light, plane, phase, time, be.panelIndex());
            }
        }
        ms.popPose();
    }

    /** Turns the block's face about its centre, counter-clockwise as seen from the front. */
    private static void roll(PoseStack ms, int degrees) {
        if (degrees % 360 == 0) {
            return;
        }
        ms.translate(0.5, 0.5, 0);
        ms.mulPose(Axis.ZP.rotationDegrees(degrees));
        ms.translate(-0.5, -0.5, 0);
    }

    // --- backing ------------------------------------------------------------------------------

    private static TextureAtlasSprite sprite(LetterinoSettings s) {
        BlockState block = switch (s.background) {
            case PLANKS -> Blocks.OAK_PLANKS.defaultBlockState();
            case IRON -> Blocks.IRON_BLOCK.defaultBlockState();
            default -> BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(
                    DyeColor.byId(s.wool).getName() + "_wool")).defaultBlockState();
        };
        return Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(block);
    }

    /**
     * One tile per block of height, the lowest one 15/16 tall: its bottom pixel row (its top one when
     * {@code stripOnTop}, an upright hanging sign) stays the model's base strip.
     */
    private static void drawBacking(PoseStack ms, MultiBufferSource buffer, int light, float z, int rows, TextureAtlasSprite sprite,
                                    boolean plate, boolean stripOnTop) {
        VertexConsumer vc = buffer.getBuffer(Sheets.solidBlockSheet());
        PoseStack.Pose pose = ms.last();
        float span = sprite.getV1() - sprite.getV0();
        for (int r = 0; r < rows; r++) {
            boolean trimBottom = plate && r == 0 && !stripOnTop, trimTop = plate && r == 0 && stripOnTop;
            float y0 = trimBottom ? PX : r;
            float y1 = trimTop ? 1 - PX : r + 1;
            // v grows downward: the top edge uses the smaller v; a trimmed edge stops 1/16 short of the sprite's
            float vTop = trimTop ? sprite.getV0() + span / 16F : sprite.getV0();
            float vBottom = trimBottom ? sprite.getV0() + span * (15F / 16F) : sprite.getV1();
            vertex(vc, pose, 0, y0, z, sprite.getU0(), vBottom, light);
            vertex(vc, pose, 1, y0, z, sprite.getU1(), vBottom, light);
            vertex(vc, pose, 1, y1, z, sprite.getU1(), vTop, light);
            vertex(vc, pose, 0, y1, z, sprite.getU0(), vTop, light);
            // the back face: the same picture seen from behind (left and right swap, so u does too)
            vertexBack(vc, pose, 1, y0, z, sprite.getU0(), vBottom, light);
            vertexBack(vc, pose, 0, y0, z, sprite.getU1(), vBottom, light);
            vertexBack(vc, pose, 0, y1, z, sprite.getU1(), vTop, light);
            vertexBack(vc, pose, 1, y1, z, sprite.getU0(), vTop, light);
        }
    }

    /**
     * The artist's {@code letter_back_tall} strips (eight 1 px strips, every other pixel column), one
     * row of them per block of letter height: the model's tall strip for the bottom row and its "bleed"
     * strip for the rows above (2 and 3 tall letters). Drawn only while there is no backing, which
     * would hide them. Texture column 1 faces the front, column 0 the back, as in the model.
     */
    private static void drawSupports(PoseStack ms, MultiBufferSource buffer, int light, float z, int rows) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS).getSprite(SUPPORT_TEXTURE);
        VertexConsumer vc = buffer.getBuffer(Sheets.cutoutBlockSheet());
        PoseStack.Pose pose = ms.last();
        float du = (sprite.getU1() - sprite.getU0()) / 16F;
        float vTop = sprite.getV0(), vBottom = sprite.getV1();
        for (int r = 0; r < rows; r++) {
            for (int i = 0; i < 8; i++) {
                float xa = 2 * i * PX, xb = (2 * i + 1) * PX;
                float c0 = sprite.getU0(), c1 = c0 + du, c2 = c1 + du;
                vertex(vc, pose, xa, r, z, c1, vBottom, light);
                vertex(vc, pose, xb, r, z, c2, vBottom, light);
                vertex(vc, pose, xb, r + 1, z, c2, vTop, light);
                vertex(vc, pose, xa, r + 1, z, c1, vTop, light);
                vertexBack(vc, pose, xb, r, z, c0, vBottom, light);
                vertexBack(vc, pose, xa, r, z, c1, vBottom, light);
                vertexBack(vc, pose, xa, r + 1, z, c1, vTop, light);
                vertexBack(vc, pose, xb, r + 1, z, c0, vTop, light);
            }
        }
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float u, float v, int light) {
        vc.addVertex(pose, x, y, z).setColor(255, 255, 255, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0F, 0F, 1F);
    }

    private static void vertexBack(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float u, float v, int light) {
        vc.addVertex(pose, x, y, z).setColor(255, 255, 255, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0F, 0F, -1F);
    }

    // --- letters ------------------------------------------------------------------------------

    /** Whether the camera is on the back side of this sign's lettering plane. */
    private static boolean viewerBehind(LetterinoBlockEntity be, BlockState state, float plane) {
        net.minecraft.world.phys.Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        net.minecraft.core.Direction f = state.getValue(Letterino.FACING);
        double along = (cam.x - (be.getBlockPos().getX() + 0.5)) * f.getStepX()
                + (cam.z - (be.getBlockPos().getZ() + 0.5)) * f.getStepZ();
        return along < plane - 0.5;
    }

    private void drawLetters(LetterinoBlockEntity be, LetterinoSettings s, LetterinoFlow.Result layout, LetterinoFonts.MeasuredFont font,
                             PoseStack ms, MultiBufferSource buffer, int light, float plane, double phase, double time, int column) {
        Power power = be.power();
        boolean lit = power.lit();
        int rgb = s.rgb();
        // a halo copy sits 0.9 px of the Minecraft font's 8 px line out: the same share of any font's line
        float haloUnits = 0.9F / 8F * (font.font().cap + font.font().desc);
        // "Render Neon Blur for non-Minecraft fonts" off: the TrueType faces get crisp letters only
        boolean halo = s.neonBlur || font.font() == LetterinoFont.MINECRAFT;
        for (LetterinoFlow.Glyph g : layout.glyphs()) {
            if (g.column() != column) {
                continue;
            }
            float b = LetterinoGlow.brightness(power, s.mode, g.slot(), phase, time);
            int packed = lit ? LightTexture.FULL_BRIGHT : light;
            int colour = lit ? argb(255, rgb, Math.max(b, 0.06F)) : argb(255, rgb, 0.22F);
            FormattedCharSequence glyph = LetterinoFonts.glyph(g.ch(), font.style());
            drawGlyph(glyph, g, g.x() - column, ms, buffer, plane, colour, packed, halo && lit && b > 0.35F ? b : 0F, haloUnits * g.sy());
        }
    }

    private void drawGlyph(FormattedCharSequence glyph, LetterinoFlow.Glyph g, float x, PoseStack ms, MultiBufferSource buffer,
                           float plane, int colour, int light, float halo, float haloOffset) {
        if (halo > 0F) {
            int haloColour = (colour & 0x00FFFFFF) | ((int) (halo * 70F) << 24);
            for (int i = 0; i < 4; i++) {
                float dx = i == 0 ? -haloOffset : i == 1 ? haloOffset : 0F;
                float dy = i == 2 ? -haloOffset : i == 3 ? haloOffset : 0F;
                ms.pushPose();
                // each halo copy at its own depth, so where their corners overlap (the bowl of a "p") they never z-fight
                ms.translate(x + dx, g.y() + dy, plane + HALO_LIFT + i * HALO_STEP);
                ms.scale(g.sx(), -g.sy(), g.sy());
                font.drawInBatch(glyph, 0F, 0F, haloColour, false, ms.last().pose(), buffer, Font.DisplayMode.NORMAL, 0, light);
                ms.popPose();
            }
        }
        ms.pushPose();
        ms.translate(x, g.y(), plane + LETTER_LIFT);
        ms.scale(g.sx(), -g.sy(), g.sy());
        font.drawInBatch(glyph, 0F, 0F, colour, false, ms.last().pose(), buffer, Font.DisplayMode.NORMAL, 0, light);
        ms.popPose();
    }

    private static int argb(int alpha, int rgb, float level) {
        int r = Math.min(255, (int) ((rgb >> 16 & 255) * level));
        int g = Math.min(255, (int) ((rgb >> 8 & 255) * level));
        int b = Math.min(255, (int) ((rgb & 255) * level));
        return alpha << 24 | r << 16 | g << 8 | b;
    }

    /** Signs are read from afar: 6 chunks (vanilla block entities stop at 64 blocks, 4 chunks). */
    public static final int VIEW_DISTANCE = 6 * 16;

    @Override
    public int getViewDistance() {
        return VIEW_DISTANCE;
    }

    /** The letters rise up to 2 blocks above the row and may run a few blocks along it (a 3-tall auto-fit "W"). */
    @Override
    public AABB getRenderBoundingBox(LetterinoBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(5.0);
    }
}
