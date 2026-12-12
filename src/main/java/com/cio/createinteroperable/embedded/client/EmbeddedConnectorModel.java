package com.cio.createinteroperable.embedded.client;

import com.cio.createinteroperable.embedded.EmbeddedCasing;
import com.cio.createinteroperable.embedded.EmbeddedConnector;
import com.cio.createinteroperable.embedded.EmbeddedLayout;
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
import net.minecraft.world.level.block.Block;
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
 * An Embedded Connector's look, wrapped round its blockstate model (pins,
 * hinges and the lid, shut or open). Around them it draws the walls from the
 * block the casing copies, the way the Copycat Encased Pipe does: the copied
 * block's own faces, the front one with the opening cut out, and its faces
 * cropped and moved in to line the cavity, so each wall shows the part of the
 * texture it would on a full block (Create's {@link BakedModelHelper#cropAndMove}).
 * The material is read from the level when the chunk is meshed.
 */
public final class EmbeddedConnectorModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<BlockState> MATERIAL = new ModelProperty<>();
    private static final ModelProperty<ModelData> MATERIAL_DATA = new ModelProperty<>();
    private static final ChunkRenderTypeSet PARTS = ChunkRenderTypeSet.of(RenderType.cutout());
    private static final double EPSILON = 1e-4;

    private final EmbeddedLayout layout;

    private EmbeddedConnectorModel(BakedModel parts, EmbeddedLayout layout) {
        super(parts);
        this.layout = layout;
    }

    /** Wraps every state's model of {@code block}; from {@code ModelEvent.ModifyBakingResult}. */
    public static void wrap(Map<ModelResourceLocation, BakedModel> models, Block block, EmbeddedLayout layout) {
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            models.computeIfPresent(BlockModelShaper.stateToModelLocation(state), (location, model) -> new EmbeddedConnectorModel(model, layout));
        }
    }

    /** Tints the walls like the block they copy (grass, leaves); from {@code RegisterColorHandlersEvent.Block}. */
    public static int color(BlockState state, @Nullable BlockAndTintGetter level, @Nullable BlockPos pos, int tintIndex) {
        if (level == null || pos == null || !(level.getBlockEntity(pos) instanceof EmbeddedCasing.Holder holder)) {
            return -1;
        }
        return Minecraft.getInstance().getBlockColors().getColor(holder.casing().material(), level, pos, tintIndex);
    }

    @Override
    public @NotNull ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        BlockState material = level.getBlockEntity(pos) instanceof EmbeddedCasing.Holder holder
                ? holder.casing().material() : EmbeddedCasing.defaultMaterial();
        ModelData materialData = modelOf(material).getModelData(level, pos, material, ModelData.EMPTY);
        return modelData.derive().with(MATERIAL, material).with(MATERIAL_DATA, materialData).build();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(@NotNull BlockState state, @NotNull RandomSource rand, @NotNull ModelData data) {
        BlockState material = materialOf(data);
        return ChunkRenderTypeSet.union(PARTS, modelOf(material).getRenderTypes(material, rand, materialDataOf(data)));
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand,
                                    @NotNull ModelData data, @Nullable RenderType renderType) {
        if (state == null) {
            return super.getQuads(null, side, rand, data, renderType);
        }
        BlockState material = materialOf(data);
        ModelData materialData = materialDataOf(data);
        BakedModel materialModel = modelOf(material);

        List<BakedQuad> quads = new ArrayList<>();
        if (renderType == null || PARTS.contains(renderType)) {
            quads.addAll(super.getQuads(state, side, rand, ModelData.EMPTY, null));
        }
        if (renderType != null && !materialModel.getRenderTypes(material, rand, materialData).contains(renderType)) {
            return quads;
        }
        Direction facing = state.getValue(EmbeddedConnector.FACING);
        AABB cavity = layout.cavity(facing);
        // the block's outside: whole faces, the front one round the opening
        for (BakedQuad quad : materialModel.getQuads(material, side, rand, materialData, renderType)) {
            if (quad.getDirection() == facing && liesOn(quad, facing)) {
                crop(quad, facing, cavity, true, quads);
            } else {
                quads.add(quad);
            }
        }
        // the cavity's lining, never culled by a neighbour
        if (side == null) {
            for (Direction face : Direction.values()) {
                if (face == facing.getOpposite()) {
                    continue;
                }
                for (BakedQuad quad : materialModel.getQuads(material, face, rand, materialData, renderType)) {
                    if (quad.getDirection() == face && liesOn(quad, face)) {
                        crop(quad, face, cavity, false, quads);
                    }
                }
            }
        }
        return quads;
    }

    @Override
    public TextureAtlasSprite getParticleIcon(@NotNull ModelData data) {
        BlockState material = materialOf(data);
        return modelOf(material).getParticleIcon(materialDataOf(data));
    }

    /**
     * {@code quad}, lying on the block's {@code face}, cropped to the cavity's
     * outline across that face. {@code frame}: keep what's round the outline
     * (the front, with the opening cut out, as four strips); otherwise keep
     * what's inside it and move it in to the cavity wall facing the same way.
     */
    private static void crop(BakedQuad quad, Direction face, AABB cavity, boolean frame, List<BakedQuad> quads) {
        Direction.Axis normal = face.getAxis();
        Direction.Axis a = normal == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
        Direction.Axis b = normal == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
        double aMin = cavity.min(a), aMax = cavity.max(a), bMin = cavity.min(b), bMax = cavity.max(b);
        double[][] boxes = frame
                ? new double[][] {{0, aMin, 0, 1}, {aMax, 1, 0, 1}, {aMin, aMax, 0, bMin}, {aMin, aMax, bMax, 1}}
                : new double[][] {{aMin, aMax, bMin, bMax}};
        Vec3 move = Vec3.ZERO;
        if (!frame) {
            boolean positive = face.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            double shift = positive ? cavity.min(normal) - 1 : cavity.max(normal);
            move = new Vec3(normal == Direction.Axis.X ? shift : 0, normal == Direction.Axis.Y ? shift : 0,
                    normal == Direction.Axis.Z ? shift : 0);
        }
        for (double[] box : boxes) {
            double[] min = new double[3], max = new double[3];
            min[normal.ordinal()] = -1;
            max[normal.ordinal()] = 2;
            min[a.ordinal()] = box[0];
            max[a.ordinal()] = box[1];
            min[b.ordinal()] = box[2];
            max[b.ordinal()] = box[3];
            AABB crop = new AABB(min[0], min[1], min[2], max[0], max[1], max[2]);
            int[] vertices = BakedModelHelper.cropAndMove(quad.getVertices(), quad.getSprite(), crop, move);
            if (!degenerate(vertices, a, b)) {
                quads.add(BakedQuadHelper.cloneWithCustomGeometry(quad, vertices));
            }
        }
    }

    /** Whether a cropped quad has no area left: the crop missed it. */
    private static boolean degenerate(int[] vertices, Direction.Axis a, Direction.Axis b) {
        double minA = Double.MAX_VALUE, maxA = -Double.MAX_VALUE, minB = Double.MAX_VALUE, maxB = -Double.MAX_VALUE;
        for (int vertex = 0; vertex < 4; vertex++) {
            Vec3 p = BakedQuadHelper.getXYZ(vertices, vertex);
            double pa = a.choose(p.x, p.y, p.z), pb = b.choose(p.x, p.y, p.z);
            minA = Math.min(minA, pa);
            maxA = Math.max(maxA, pa);
            minB = Math.min(minB, pb);
            maxB = Math.max(maxB, pb);
        }
        return maxA - minA < EPSILON || maxB - minB < EPSILON;
    }

    /** Whether all of {@code quad} lies in the plane of the block's {@code face}, i.e. it's that outer face. */
    private static boolean liesOn(BakedQuad quad, Direction face) {
        double plane = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
        int[] vertices = quad.getVertices();
        for (int vertex = 0; vertex < 4; vertex++) {
            Vec3 p = BakedQuadHelper.getXYZ(vertices, vertex);
            if (Math.abs(face.getAxis().choose(p.x, p.y, p.z) - plane) > EPSILON) {
                return false;
            }
        }
        return true;
    }

    private static BlockState materialOf(ModelData data) {
        BlockState material = data.get(MATERIAL);
        return material == null ? EmbeddedCasing.defaultMaterial() : material;
    }

    private static ModelData materialDataOf(ModelData data) {
        ModelData materialData = data.get(MATERIAL_DATA);
        return materialData == null ? ModelData.EMPTY : materialData;
    }

    private static BakedModel modelOf(BlockState state) {
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
    }
}
