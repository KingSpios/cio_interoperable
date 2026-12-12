package com.cio.createinteroperable.letsdo.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.client.CrayfishClient;
import com.cio.createinteroperable.streetlight.client.StreetlightRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import com.cio.createinteroperable.letsdo.LetsDoLampBlockEntity;

/**
 * The renderer of the shared CIO lamp block entity ({@link LetsDoLampBlockEntity}).
 *
 * <p>For Iden's Decor's Wall Lamp, Flood Lamp and Floodlight while lit: their glass (the
 * Wall Lamp's two bulbs) is drawn again over itself at full brightness from Iden's own texture,
 * so only the face that lets the light out glows, and light rays leave it the way the
 * Streetlight's do (additive quads on its glow sheet). These blocks have no on/off blockstate
 * (CIO powers them through this block entity), so the glow can't live in a model: an emissive
 * model face would shine unpowered too.</p>
 *
 * <p>The geometry is read from Iden's 3.0.1 models: each lens is one element's face (Flood
 * Lamp element 2 up, Floodlight element 10 north, Wall Lamp bulbs elements 2 and 12), with
 * the element's own rotation and uv, under the blockstate's x / y rotation. Iden's frames in
 * front of those lenses are see-through in the middle (texture alpha checked).</p>
 *
 * <p>With Refurbished Furniture it also draws the Crayfish node box and wires, for every
 * lamp of this type (a type has one renderer).</p>
 */
public class LetsDoLampRenderer implements BlockEntityRenderer<LetsDoLampBlockEntity> {
    private static final String IDEN = "net.identidade.iden_decor.block.custom.";
    private static final int[] WARM = {255, 236, 200};
    private static final int[] COOL = {226, 236, 255};
    /** Pixels the glowing copy sits in front of the real face. */
    private static final float LIFT = 0.03F;
    private static final float RAY_U1 = 5.5F / 16.0F, RAY_V1 = 4.0F / 16.0F;

    private enum Kind { WALL_LAMP, FLOOD_LAMP, FLOODLIGHT }

    private static final Map<Block, Optional<Kind>> KINDS = new ConcurrentHashMap<>();

    public LetsDoLampRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(LetsDoLampBlockEntity lamp, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        BlockState state = lamp.getBlockState();
        Kind kind = kind(state.getBlock());
        if (kind != null && lamp.isLampLit()) {
            draw(kind, state, pose, buffers);
        }
        if (Mods.REFURBISHED_FURNITURE.present()) {
            CrayfishClient.drawNodeOverlayIfNode(lamp);
        }
    }

    private static Kind kind(Block block) {
        return KINDS.computeIfAbsent(block, b -> {
            for (Class<?> c = b.getClass(); c != null && c != Block.class; c = c.getSuperclass()) {
                switch (c.getName()) {
                    case IDEN + "WallLampBlock" -> { return Optional.of(Kind.WALL_LAMP); }
                    case IDEN + "FloodLampBlock" -> { return Optional.of(Kind.FLOOD_LAMP); }
                    case IDEN + "FloodlightBlock" -> { return Optional.of(Kind.FLOODLIGHT); }
                    default -> { }
                }
            }
            return Optional.empty();
        }).orElse(null);
    }

    private static void draw(Kind kind, BlockState state, PoseStack pose, MultiBufferSource buffers) {
        String face = valueOf(state, "face");
        int xRot = "ceiling".equals(face) ? 180 : "wall".equals(face) ? 90 : 0;
        int yRot = switch (String.valueOf(valueOf(state, "facing"))) {
            case "east" -> 90;
            case "south" -> 180;
            case "west" -> 270;
            default -> 0;
        };
        if ("ceiling".equals(face)) {
            // Iden's ceiling variants turn the other way round (north 180, east 270, south 0, west 90).
            yRot = (yRot + 180) % 360;
        }

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        // Vanilla's blockstate rotation: y about the block's centre after x.
        pose.mulPose(new Quaternionf().rotationYXZ((float) Math.toRadians(-yRot), (float) Math.toRadians(-xRot), 0.0F));
        pose.translate(-0.5, -0.5, -0.5);
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

        TextureAtlasSprite glow = sprite(CreateInteroperable.rl("block/streetlight_glow"));
        VertexConsumer rays = buffers.getBuffer(StreetlightRenderer.ADDITIVE);
        VertexConsumer faces = buffers.getBuffer(RenderType.translucent());
        switch (kind) {
            case FLOOD_LAMP -> {
                TextureAtlasSprite tex = sprite(ResourceLocation.parse("iden_decor:block/flood_lamp"));
                pose.pushPose();
                rotateAbout(pose, 8, 8, 8, Axis.XP, -22.5F);
                // Element 2: the glass, a plane facing up at y 5.30, x 4..12, z 3.47..9.47.
                float y = 5.30239F, z0 = 3.47293F, z1 = 9.47293F;
                Vector3f[] lens = {v(4, y, z0), v(4, y, z1), v(12, y, z1), v(12, y, z0)};
                face(faces, pose, tex, lens, v(0, 1, 0), new float[]{13, 3, 9, 0}, COOL);
                rays(rays, pose, glow, lens, v(0, 1, 0), 12.0F, COOL);
                pose.popPose();
            }
            case FLOODLIGHT -> {
                TextureAtlasSprite tex = sprite(ResourceLocation.parse("iden_decor:block/floodlight"));
                pose.pushPose();
                rotateAbout(pose, 8, 7.5F, 8, Axis.XP, 22.5F);
                // Element 10: the glass, a plane facing north at z 7.25, x 3..13, y 3..10.
                float z = 7.25F;
                Vector3f[] lens = {v(13, 10, z), v(13, 3, z), v(3, 3, z), v(3, 10, z)};
                face(faces, pose, tex, lens, v(0, 0, -1), new float[]{6, 0, 9.33333F, 2.33333F}, COOL);
                rays(rays, pose, glow, lens, v(0, 0, -1), 14.0F, COOL);
                pose.popPose();
            }
            case WALL_LAMP -> {
                TextureAtlasSprite tex = sprite(ResourceLocation.parse("iden_decor:block/wall_lamp"));
                // Elements 2 and 12: the two bulbs, 2 x 2 x 2 at y 9..11, z 10..12, in open-topped shades.
                for (float x0 : new float[]{10, 4}) {
                    bulb(faces, pose, tex, x0, 9, 10, x0 + 2, 11, 12);
                    // The light leaves through the top of each shade (x x0-1..x0+3, z 9..13 at y 11).
                    Vector3f[] mouth = {v(x0 - 1, 11, 9), v(x0 - 1, 11, 13), v(x0 + 3, 11, 13), v(x0 + 3, 11, 9)};
                    rays(rays, pose, glow, mouth, v(0, 1, 0), 7.0F, WARM);
                }
            }
        }
        pose.popPose();
    }

    /** The five faces of a bulb cube (its uv [9, 2, 10, 3] on every side, the bottom sits on its base). */
    private static void bulb(VertexConsumer c, PoseStack pose, TextureAtlasSprite tex,
                             float x0, float y0, float z0, float x1, float y1, float z1) {
        float[] uv = {9, 2, 10, 3};
        face(c, pose, tex, new Vector3f[]{v(x0, y1, z0), v(x0, y1, z1), v(x1, y1, z1), v(x1, y1, z0)}, v(0, 1, 0), uv, WARM);
        face(c, pose, tex, new Vector3f[]{v(x1, y1, z0), v(x1, y0, z0), v(x0, y0, z0), v(x0, y1, z0)}, v(0, 0, -1), uv, WARM);
        face(c, pose, tex, new Vector3f[]{v(x0, y1, z1), v(x0, y0, z1), v(x1, y0, z1), v(x1, y1, z1)}, v(0, 0, 1), uv, WARM);
        face(c, pose, tex, new Vector3f[]{v(x1, y1, z1), v(x1, y0, z1), v(x1, y0, z0), v(x1, y1, z0)}, v(1, 0, 0), uv, WARM);
        face(c, pose, tex, new Vector3f[]{v(x0, y1, z0), v(x0, y0, z0), v(x0, y0, z1), v(x0, y1, z1)}, v(-1, 0, 0), uv, WARM);
    }

    /**
     * A full-bright copy of a model face: corners in vanilla's order for that face (uv u0 v0, u0 v1,
     * u1 v1, u1 v0), lifted {@link #LIFT} along the normal, drawn both ways round.
     */
    private static void face(VertexConsumer c, PoseStack pose, TextureAtlasSprite tex, Vector3f[] corners, Vector3f normal,
                             float[] uv, int[] tint) {
        float[][] uvs = {{uv[0], uv[1]}, {uv[0], uv[3]}, {uv[2], uv[3]}, {uv[2], uv[1]}};
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < 4; k++) {
                int i = pass == 0 ? k : 3 - k;
                Vector3f p = corners[i];
                c.addVertex(pose.last().pose(), p.x + normal.x * LIFT, p.y + normal.y * LIFT, p.z + normal.z * LIFT)
                        .setColor(tint[0], tint[1], tint[2], 255)
                        .setUv(tex.getU(uvs[i][0] / 16.0F), tex.getV(uvs[i][1] / 16.0F))
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(pose.last(), normal.x, normal.y, normal.z);
            }
        }
    }

    /** Light rays: one plane from each edge of {@code rim}, out along {@code normal}, bright at the rim and fading. */
    private static void rays(VertexConsumer c, PoseStack pose, TextureAtlasSprite glow, Vector3f[] rim, Vector3f normal,
                             float length, int[] tint) {
        float u0 = glow.getU(0.0F), u1 = glow.getU(RAY_U1), v0 = glow.getV(0.0F), v1 = glow.getV(RAY_V1);
        Vector3f out = new Vector3f(normal).mul(length);
        for (int i = 0; i < 4; i++) {
            Vector3f a = rim[i], b = rim[(i + 1) % 4];
            ray(c, pose, a, u0, v0, tint, 1.0F);
            ray(c, pose, b, u1, v0, tint, 1.0F);
            ray(c, pose, new Vector3f(b).add(out), u1, v1, tint, 1.0F);
            ray(c, pose, new Vector3f(a).add(out), u0, v1, tint, 1.0F);
        }
    }

    private static void ray(VertexConsumer c, PoseStack pose, Vector3f p, float u, float v, int[] tint, float strength) {
        c.addVertex(pose.last().pose(), p.x, p.y, p.z)
                .setColor((int) (tint[0] * strength), (int) (tint[1] * strength), (int) (tint[2] * strength), 255)
                .setUv(u, v)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose.last(), 0.0F, 1.0F, 0.0F);
    }

    /** An element's own rotation, about its origin (model pixels). */
    private static void rotateAbout(PoseStack pose, float ox, float oy, float oz, Axis axis, float degrees) {
        pose.translate(ox, oy, oz);
        pose.mulPose(axis.rotationDegrees(degrees));
        pose.translate(-ox, -oy, -oz);
    }

    private static Vector3f v(float x, float y, float z) {
        return new Vector3f(x, y, z);
    }

    private static TextureAtlasSprite sprite(ResourceLocation id) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(id);
    }

    /** A blockstate property's serialized value by name (Iden's own property objects), or null if the state has none. */
    private static String valueOf(BlockState state, String name) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        if (property == null) {
            return null;
        }
        Comparable<?> value = state.getValue(property);
        return value instanceof StringRepresentable sr ? sr.getSerializedName() : String.valueOf(value);
    }

    /** The rays reach up to 14 px out of the block, any way it is turned. */
    @Override
    public AABB getRenderBoundingBox(LetsDoLampBlockEntity lamp) {
        return new AABB(lamp.getBlockPos()).inflate(1.0);
    }
}
