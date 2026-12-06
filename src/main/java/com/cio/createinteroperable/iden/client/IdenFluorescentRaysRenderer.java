package com.cio.createinteroperable.iden.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.client.CrayfishClient;
import com.cio.createinteroperable.streetlight.client.StreetlightRenderer;
import com.cio.createinteroperable.urbandecor.client.UrbanLanternRenderer.Quads;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The light rays of a powered Iden's Decor Fluorescent Light, drawn the way the
 * stainless steel lantern's are (additive quads on the Streetlight's glow sheet):
 * rays fall from the lit tube, away from the surface the lamp is fixed to. The tube
 * itself is made bright by CIO's copies of Iden's "on" models (a lit face, see the
 * {@code iden_decor} models in the resources).
 *
 * <p>Iden's lights share one block entity type, so this renderer registers on that
 * type and bails out for every other light block. It also draws the Crayfish node box
 * and wires itself when Refurbished Furniture is installed, since a type has one
 * renderer (Iden registers Crayfish's own for it).</p>
 */
public class IdenFluorescentRaysRenderer implements BlockEntityRenderer<BlockEntity> {
    private static final String FLUORESCENT_CLASS = "net.identidade.iden_decor.block.custom.FluorescentLightBlock";
    private static final int[] TINT = {225, 238, 255};

    /** Pixels, in the model's own floor orientation: the tube's lit face is at y 4, z 5.75..10.25, and spans x 1..15 (a single) to 0..16 (a joined end). */
    private static final float TUBE_Y = 4.0F, Z0 = 5.75F, Z1 = 10.25F;
    private static final float RAY_LENGTH = 10.0F;
    private static final float RAY_U1 = 5.5F / 16.0F, RAY_V1 = 4.0F / 16.0F;

    private static final Map<Block, Boolean> IS_FLUORESCENT = new ConcurrentHashMap<>();

    public IdenFluorescentRaysRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(BlockEntity be, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (isFluorescent(state.getBlock()) && "true".equals(valueOf(state, "powered"))) {
            drawRays(state, poseStack, buffers);
        }
        if (Mods.REFURBISHED_FURNITURE.present()) {
            CrayfishClient.drawNodeOverlayIfNode(be);
        }
    }

    private static boolean isFluorescent(Block block) {
        return IS_FLUORESCENT.computeIfAbsent(block, b -> {
            for (Class<?> c = b.getClass(); c != null && c != Block.class; c = c.getSuperclass()) {
                if (c.getName().equals(FLUORESCENT_CLASS)) {
                    return true;
                }
            }
            return false;
        });
    }

    private static void drawRays(BlockState state, PoseStack poseStack, MultiBufferSource buffers) {
        // Iden's blockstate file: floor, wall (x 90) or ceiling (x 180), then turned about y by facing.
        String face = valueOf(state, "face");
        int xRot = "ceiling".equals(face) ? 180 : "wall".equals(face) ? 90 : 0;
        int yRot = switch (String.valueOf(valueOf(state, "facing"))) {
            case "south" -> 180;
            case "west" -> 270;
            case "north" -> 0;
            default -> 90;
        };
        String part = valueOf(state, "part");
        float x0 = "right".equals(part) || "center".equals(part) ? 0.0F : 1.0F;
        float x1 = "left".equals(part) || "center".equals(part) ? 16.0F : 15.0F;

        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(CreateInteroperable.rl("block/streetlight_glow"));
        VertexConsumer consumer = buffers.getBuffer(StreetlightRenderer.ADDITIVE);

        poseStack.pushPose();
        poseStack.translate(0.5, 0.5, 0.5);
        // Vanilla's blockstate rotation: y about the block's centre after x.
        poseStack.mulPose(new Quaternionf().rotationYXZ((float) Math.toRadians(-yRot), (float) Math.toRadians(-xRot), 0.0F));
        poseStack.translate(-0.5, -0.5, -0.5);
        Quads quads = new Quads(consumer, poseStack, poseStack.last().pose(), sprite, TINT);

        float top = TUBE_Y + RAY_LENGTH;
        // A sheen over the lit tube, then rays falling from its two long edges and its ends.
        quads.flat(x0, x1, Z0, Z1, TUBE_Y + 0.02F, 0.9F);
        quads.ray(x0, Z0 + 0.1F, x1, Z0 + 0.1F, TUBE_Y, top, 1.0F);
        quads.ray(x0, Z1 - 0.1F, x1, Z1 - 0.1F, TUBE_Y, top, 1.0F);
        quads.ray(x0 + 0.1F, Z0, x0 + 0.1F, Z1, TUBE_Y, top, 0.8F);
        quads.ray(x1 - 0.1F, Z0, x1 - 0.1F, Z1, TUBE_Y, top, 0.8F);
        poseStack.popPose();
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

    /** The rays fall up to 10 px out of the block, in any direction. */
    @Override
    public AABB getRenderBoundingBox(BlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(1.0);
    }
}
