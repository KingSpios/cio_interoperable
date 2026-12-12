package com.cio.createinteroperable.copycat.client;

import com.cio.createinteroperable.CIOBlocks;
import com.cio.createinteroperable.copycat.CopycatPipeBlocks;
import com.cio.createinteroperable.copycat.FlooringCopycatBlockEntity;
import com.cio.createinteroperable.copycat.FlooringCopycatBlockEntity.Half;
import com.simibubi.create.foundation.model.BakedModelHelper;
import com.simibubi.create.foundation.model.BakedQuadHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Flooring Copycat's look: the top half from the top block's model, the
 * bottom half from the bottom block's, each cropped at the middle (y = 8 px)
 * with Create's {@link BakedModelHelper#cropAndMove}. Quads wholly above the
 * middle come only from the top block, wholly below only from the bottom one,
 * and side faces are split between the two. When one half's block can be seen
 * through (glass), the other block's face is drawn again at the middle, so the
 * seam isn't hollow.
 *
 * <p>The top half's quads have their tint index moved up by {@link #TOP_TINT}
 * so {@link #color} knows which block to ask for the tint (grass, leaves).
 * Reads both blocks from the block entity in {@link #getModelData}, never a
 * standalone {@code ModelManager} lookup (see {@code CopycatEncasedPipeModel}
 * for why).</p>
 */
public final class FlooringCopycatModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<BlockState> TOP = new ModelProperty<>();
    private static final ModelProperty<BlockState> BOTTOM = new ModelProperty<>();
    private static final ModelProperty<ModelData> TOP_DATA = new ModelProperty<>();
    private static final ModelProperty<ModelData> BOTTOM_DATA = new ModelProperty<>();
    /** Added to a top-half quad's tint index (when it has one). */
    public static final int TOP_TINT = 1000;
    private static final double MIDDLE = 0.5;
    private static final double EPSILON = 1e-4;

    private FlooringCopycatModel(BakedModel base) {
        super(base);
    }

    /** Wraps every state's model of the block; from {@code ModelEvent.ModifyBakingResult}. */
    public static void wrap(Map<ModelResourceLocation, BakedModel> models) {
        for (BlockState state : CIOBlocks.FLOORING_COPYCAT.get().getStateDefinition().getPossibleStates()) {
            models.computeIfPresent(BlockModelShaper.stateToModelLocation(state), (location, model) -> new FlooringCopycatModel(model));
        }
    }

    /** Tints each half like the block it copies; from {@code RegisterColorHandlersEvent.Block}. */
    public static int color(BlockState state, @Nullable BlockAndTintGetter level, @Nullable BlockPos pos, int tintIndex) {
        if (level == null || pos == null || !(level.getBlockEntity(pos) instanceof FlooringCopycatBlockEntity floor)) {
            return -1;
        }
        Half half = tintIndex >= TOP_TINT ? Half.TOP : Half.BOTTOM;
        int index = tintIndex >= TOP_TINT ? tintIndex - TOP_TINT : tintIndex;
        return Minecraft.getInstance().getBlockColors().getColor(floor.material(half), level, pos, index);
    }

    @Override
    public @NotNull ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        FlooringCopycatBlockEntity floor = level.getBlockEntity(pos) instanceof FlooringCopycatBlockEntity be ? be : null;
        BlockState top = floor != null ? floor.material(Half.TOP) : CopycatPipeBlocks.copycatBase();
        BlockState bottom = floor != null ? floor.material(Half.BOTTOM) : CopycatPipeBlocks.copycatBase();
        return modelData.derive()
                .with(TOP, top).with(TOP_DATA, modelOf(top).getModelData(level, pos, top, ModelData.EMPTY))
                .with(BOTTOM, bottom).with(BOTTOM_DATA, modelOf(bottom).getModelData(level, pos, bottom, ModelData.EMPTY))
                .build();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(@NotNull BlockState state, @NotNull RandomSource rand, @NotNull ModelData data) {
        return ChunkRenderTypeSet.union(typesOf(data, Half.TOP, rand), typesOf(data, Half.BOTTOM, rand));
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand,
                                    @NotNull ModelData data, @Nullable RenderType renderType) {
        if (state == null) {
            return super.getQuads(null, side, rand, data, renderType);
        }
        List<BakedQuad> quads = new ArrayList<>();
        ChunkRenderTypeSet topTypes = typesOf(data, Half.TOP, rand);
        ChunkRenderTypeSet bottomTypes = typesOf(data, Half.BOTTOM, rand);
        if (renderType == null || topTypes.contains(renderType)) {
            addHalf(data, Half.TOP, side, rand, renderType, quads);
            if (side == null && seeThrough(bottomTypes)) {
                addSeam(data, Half.TOP, rand, renderType, quads);
            }
        }
        if (renderType == null || bottomTypes.contains(renderType)) {
            addHalf(data, Half.BOTTOM, side, rand, renderType, quads);
            if (side == null && seeThrough(topTypes)) {
                addSeam(data, Half.BOTTOM, rand, renderType, quads);
            }
        }
        return quads;
    }

    /** {@code half}'s block's quads for {@code side}, those reaching into the half cropped to it. */
    private static void addHalf(ModelData data, Half half, @Nullable Direction side, RandomSource rand,
                                @Nullable RenderType renderType, List<BakedQuad> quads) {
        BlockState material = materialOf(data, half);
        AABB keep = half == Half.TOP
                ? new AABB(-1, MIDDLE, -1, 2, 2, 2)
                : new AABB(-1, -1, -1, 2, MIDDLE, 2);
        for (BakedQuad quad : modelOf(material).getQuads(material, side, rand, materialDataOf(data, half), renderType)) {
            double[] range = yRange(quad);
            boolean reaches = half == Half.TOP ? range[1] > MIDDLE + EPSILON : range[0] < MIDDLE - EPSILON;
            if (!reaches) {
                continue;
            }
            boolean inside = half == Half.TOP ? range[0] >= MIDDLE - EPSILON : range[1] <= MIDDLE + EPSILON;
            int[] vertices = inside ? quad.getVertices()
                    : BakedModelHelper.cropAndMove(quad.getVertices(), quad.getSprite(), keep, Vec3.ZERO);
            quads.add(rebuild(quad, vertices, half));
        }
    }

    /**
     * {@code half}'s block's face toward the other half (the top's underside, the
     * bottom's top), moved to the middle: seen through the other half's glass.
     */
    private static void addSeam(ModelData data, Half half, RandomSource rand, @Nullable RenderType renderType,
                                List<BakedQuad> quads) {
        BlockState material = materialOf(data, half);
        Direction face = half == Half.TOP ? Direction.DOWN : Direction.UP;
        Vec3 move = new Vec3(0, half == Half.TOP ? MIDDLE : -MIDDLE, 0);
        AABB all = new AABB(-1, -1, -1, 2, 2, 2);
        for (BakedQuad quad : modelOf(material).getQuads(material, face, rand, materialDataOf(data, half), renderType)) {
            quads.add(rebuild(quad, BakedModelHelper.cropAndMove(quad.getVertices(), quad.getSprite(), all, move), half));
        }
    }

    /** A copy of {@code quad} with {@code vertices}; the top half's tint index moved up by {@link #TOP_TINT}. */
    private static BakedQuad rebuild(BakedQuad quad, int[] vertices, Half half) {
        int tint = quad.getTintIndex();
        if (half == Half.TOP && tint >= 0) {
            tint += TOP_TINT;
        }
        if (tint == quad.getTintIndex() && vertices == quad.getVertices()) {
            return quad;
        }
        return new BakedQuad(vertices, tint, quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion());
    }

    /** {min y, max y} of the quad's corners, block units. */
    private static double[] yRange(BakedQuad quad) {
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        int[] vertices = quad.getVertices();
        for (int vertex = 0; vertex < 4; vertex++) {
            double y = BakedQuadHelper.getXYZ(vertices, vertex).y;
            min = Math.min(min, y);
            max = Math.max(max, y);
        }
        return new double[]{min, max};
    }

    @Override
    public TextureAtlasSprite getParticleIcon(@NotNull ModelData data) {
        return modelOf(materialOf(data, Half.TOP)).getParticleIcon(materialDataOf(data, Half.TOP));
    }

    private static ChunkRenderTypeSet typesOf(ModelData data, Half half, RandomSource rand) {
        BlockState material = materialOf(data, half);
        return modelOf(material).getRenderTypes(material, rand, materialDataOf(data, half));
    }

    /** Whether the block could be seen through: it draws in any layer besides solid. */
    private static boolean seeThrough(ChunkRenderTypeSet types) {
        for (RenderType type : types) {
            if (type != RenderType.solid()) {
                return true;
            }
        }
        return false;
    }

    private static BlockState materialOf(ModelData data, Half half) {
        BlockState material = data.get(half == Half.TOP ? TOP : BOTTOM);
        return material == null ? CopycatPipeBlocks.copycatBase() : material;
    }

    private static ModelData materialDataOf(ModelData data, Half half) {
        ModelData materialData = data.get(half == Half.TOP ? TOP_DATA : BOTTOM_DATA);
        return materialData == null ? ModelData.EMPTY : materialData;
    }

    private static BakedModel modelOf(BlockState state) {
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
    }
}
