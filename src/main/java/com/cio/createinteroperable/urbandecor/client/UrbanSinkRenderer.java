package com.cio.createinteroperable.urbandecor.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import org.joml.Matrix4f;
import com.cio.createinteroperable.urbandecor.UrbanFixtureBlockEntity;
import com.cio.createinteroperable.urbandecor.UrbanFixtures;

/**
 * The water filling an Urban Decor sink's basin while its tap runs, and draining
 * once it is shut (see {@link UrbanFixtureBlockEntity#clientTick}). Taps and
 * showers share the block entity type and draw nothing.
 *
 * <p>Every sink model (all wrappings, plain and dark) has one of four shapes,
 * told apart by its {@code variant}. In each the basin is a 2 px deep dish: the
 * rim stands from y 14 to 16 round an opening, and the floor of the dish is at
 * y 14. The opening of the plain sink (0) and the bare one (1) is x 3..13,
 * z 5..13 (north-facing); the cupboard (2) and full-size (3) sinks have no
 * back lip, so theirs is x 3..13, z 3..13. The water rises from the floor to
 * {@link #FULL_Y}, just under the rim.</p>
 */
public class UrbanSinkRenderer implements BlockEntityRenderer<UrbanFixtureBlockEntity> {
    private static final float FLOOR_Y = 14.0F;
    private static final float FULL_Y = 15.5F;
    private static final float MIN_FILL = 0.02F;

    public UrbanSinkRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(UrbanFixtureBlockEntity sink, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        Level level = sink.getLevel();
        BlockState state = sink.getBlockState();
        if (level == null || sink.kind() != UrbanFixtures.Kind.SINK || !state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return;
        }
        float fill = sink.basinFill(partialTick);
        if (fill <= MIN_FILL) {
            return;
        }
        Property<?> variantProperty = state.getBlock().getStateDefinition().getProperty("variant");
        int variant = variantProperty instanceof IntegerProperty v ? state.getValue(v) : 0;
        // The opening in the north-facing model.
        float z0 = variant >= 2 ? 3.0F : 5.0F;
        float z1 = 13.0F;
        Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        float[] a = UrbanBathtubRenderer.rotate(facing, 3.0F / 16.0F, z0 / 16.0F);
        float[] b = UrbanBathtubRenderer.rotate(facing, 13.0F / 16.0F, z1 / 16.0F);
        float minX = Math.min(a[0], b[0]);
        float maxX = Math.max(a[0], b[0]);
        float minZ = Math.min(a[1], b[1]);
        float maxZ = Math.max(a[1], b[1]);
        float y = (FLOOR_Y + 0.05F + (FULL_Y - FLOOR_Y) * fill) / 16.0F;

        IClientFluidTypeExtensions fluid = IClientFluidTypeExtensions.of(Fluids.WATER);
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(fluid.getStillTexture());
        int tint = fluid.getTintColor(Fluids.WATER.defaultFluidState(), level, sink.getBlockPos());
        int r = tint >> 16 & 0xFF;
        int g = tint >> 8 & 0xFF;
        int bl = tint & 0xFF;
        // Only the part of the sprite the opening covers, so the water's ripples keep their size.
        float u0 = sprite.getU(minX);
        float u1 = sprite.getU(maxX);
        float v0 = sprite.getV(minZ);
        float v1 = sprite.getV(maxZ);

        VertexConsumer consumer = buffers.getBuffer(RenderType.translucent());
        Matrix4f matrix = poseStack.last().pose();
        UrbanToiletRenderer.vertex(consumer, poseStack, matrix, minX, y, minZ, u0, v0, r, g, bl, 200, light);
        UrbanToiletRenderer.vertex(consumer, poseStack, matrix, minX, y, maxZ, u0, v1, r, g, bl, 200, light);
        UrbanToiletRenderer.vertex(consumer, poseStack, matrix, maxX, y, maxZ, u1, v1, r, g, bl, 200, light);
        UrbanToiletRenderer.vertex(consumer, poseStack, matrix, maxX, y, minZ, u1, v0, r, g, bl, 200, light);
    }
}
