package com.cio.createinteroperable.copycat.client;

import com.cio.createinteroperable.CIOBlocks;
import com.cio.createinteroperable.copycat.EmbeddedFluidValveBlock;
import com.cio.createinteroperable.copycat.PipeCasing;
import com.cio.createinteroperable.copycat.CopycatPipeBlocks;
import com.cio.createinteroperable.pipe.PipeKind;
import com.cio.createinteroperable.urbandecor.FixtureRing;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.fluids.FluidTransportBehaviour.AttachmentTypes.ComponentPartials;
import com.simibubi.create.content.fluids.pipes.EncasedPipeBlock;
import com.simibubi.create.content.fluids.pipes.valve.FluidValveBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.crank.ValveHandleBlock;
import com.simibubi.create.foundation.model.BakedModelHelper;
import com.simibubi.create.foundation.model.BakedQuadHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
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
 * The Copycat Encased Pipe's look, wrapped round its blockstate model, which
 * holds only the pipe openings: one {@code copycat_encased_pipe/opening} per
 * connected side, the open end of a bare Create pipe ({@code create:block/pipes}
 * UV 11&ndash;16: the hole and its two rings, block pixels 3&ndash;13). Around
 * them it draws the casing's block, each connected side's face cut into four
 * strips framing the opening with Create's {@link BakedModelHelper#cropAndMove};
 * when the block can be seen through, the bare pipe core and Create's
 * connection pieces are drawn inside.
 *
 * <p>Always built from Create's copper pipe geometry; for the other
 * {@link PipeKind}s each pipe quad just has its sprite swapped for the same
 * place on Create: Encased's pipe sheet ({@link #retexture}), so no extra model
 * is ever looked up. See-through casings with three or more connections also
 * draw Create's junction cube.</p>
 *
 * <p><b>Urban Decor fixtures:</b> where one whose model has a pipe running out of
 * its back (bare sink, commercial toilet, shower, faucet) backs onto the casing,
 * that face shows no opening: its face is cut by a 4 x 4 hole exactly where the
 * fixture's pipe meets it instead, filled by a copper collar
 * ({@link FixtureRing}, one texture per fixture). The neighbours are read in
 * {@link #getModelData}; the collar is a quad built here from the ring sprite,
 * never a model lookup (see below).</p>
 *
 * <p><b>Embedded Fluid Valve:</b> the same model serves {@link EmbeddedFluidValveBlock}
 * (its openings come from its blockstate file, its connections from the valve's pipe
 * axis). On each end of its shaft that carries a Valve Handle, the casing's face is
 * cut for a copper ring round the handle's 6 x 6 footprint ({@link #HANDLE_OUTER_MIN}
 * to {@link #HANDLE_INNER_MIN}); the casing's block fills the ring's middle as before.</p>
 *
 * <p><b>Keep this shape</b> (static blockstate openings, pipe parts from
 * Create's {@link AllPartialModels}). The 0.1.154 rewrite &mdash; pipe parts
 * looked up from the {@code ModelManager} as standalone models while chunks
 * were meshed, per-kind Create: Encased models, the Steam Engine pipe drawn
 * through this wrapper &mdash; hard-crashed the Testing instance (JVM heap
 * corruption caught by G1) on world join and on pipe edits; going back to this
 * model (0.1.155) made it stable.</p>
 */
public final class CopycatEncasedPipeModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<BlockState> MATERIAL = new ModelProperty<>();
    private static final ModelProperty<PipeKind> KIND = new ModelProperty<>();
    private static final ModelProperty<ModelData> MATERIAL_DATA = new ModelProperty<>();
    /** Per face ({@link Direction#get3DDataValue()}), the fixture collar it shows, or null. */
    private static final ModelProperty<FixtureRing[]> RINGS = new ModelProperty<>();
    /** Per face ({@link Direction#get3DDataValue()}), whether a Valve Handle sits on it. */
    private static final ModelProperty<boolean[]> HANDLES = new ModelProperty<>();
    /** The copper of a handle's ring. */
    private static final ResourceLocation HANDLE_RING = ResourceLocation.fromNamespaceAndPath("create", "block/copper_casing");
    /** A handle's ring spans this much of the face (block units), one pixel round its 6 x 6 base. */
    private static final double HANDLE_OUTER_MIN = 4 / 16.0, HANDLE_OUTER_MAX = 12 / 16.0;
    private static final double HANDLE_INNER_MIN = 5 / 16.0, HANDLE_INNER_MAX = 11 / 16.0;
    private static final ChunkRenderTypeSet OPENINGS = ChunkRenderTypeSet.of(RenderType.solid());
    private static final ChunkRenderTypeSet PIPE = ChunkRenderTypeSet.of(RenderType.cutoutMipped());
    /** Where the opening's ring starts and ends on a face, in block units. */
    private static final double OPEN_MIN = 3 / 16.0, OPEN_MAX = 13 / 16.0;
    private static final double EPSILON = 1e-4;

    private CopycatEncasedPipeModel(BakedModel openings) {
        super(openings);
    }

    /** Wraps every state's model of the block; from {@code ModelEvent.ModifyBakingResult}. */
    public static void wrap(Map<ModelResourceLocation, BakedModel> models) {
        for (Block block : List.of(CIOBlocks.COPYCAT_ENCASED_PIPE.get(), CIOBlocks.EMBEDDED_FLUID_VALVE.get())) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                models.computeIfPresent(BlockModelShaper.stateToModelLocation(state), (location, model) -> new CopycatEncasedPipeModel(model));
            }
        }
    }

    /** Tints the casing like the block it copies (grass, leaves); from {@code RegisterColorHandlersEvent.Block}. */
    public static int color(BlockState state, @Nullable BlockAndTintGetter level, @Nullable BlockPos pos, int tintIndex) {
        if (level == null || pos == null || !(level.getBlockEntity(pos) instanceof PipeCasing casing)) {
            return -1;
        }
        return Minecraft.getInstance().getBlockColors().getColor(casing.material(), level, pos, tintIndex);
    }

    @Override
    public @NotNull ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        PipeCasing casing = level.getBlockEntity(pos) instanceof PipeCasing be ? be : null;
        BlockState material = casing != null ? casing.material() : CopycatPipeBlocks.copycatBase();
        ModelData materialData = modelOf(material).getModelData(level, pos, material, ModelData.EMPTY);
        FixtureRing[] rings = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            FixtureRing ring = FixtureRing.of(level.getBlockState(pos.relative(side)), side.getOpposite());
            if (ring != null) {
                if (rings == null) {
                    rings = new FixtureRing[6];
                }
                rings[side.get3DDataValue()] = ring;
            }
        }
        boolean[] handles = null;
        if (state.getBlock() instanceof EmbeddedFluidValveBlock valve) {
            Direction.Axis shaft = valve.getRotationAxis(state);
            for (Direction.AxisDirection sign : Direction.AxisDirection.values()) {
                Direction end = Direction.fromAxisAndDirection(shaft, sign);
                BlockState neighbour = level.getBlockState(pos.relative(end));
                // A handle's FACING points away from what it sits on.
                if (neighbour.getBlock() instanceof ValveHandleBlock && neighbour.getValue(DirectionalKineticBlock.FACING) == end) {
                    if (handles == null) {
                        handles = new boolean[6];
                    }
                    handles[end.get3DDataValue()] = true;
                }
            }
        }
        return modelData.derive().with(MATERIAL, material).with(HANDLES, handles).with(MATERIAL_DATA, materialData).with(RINGS, rings)
                .with(KIND, casing != null ? casing.pipe() : PipeKind.COPPER).build();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(@NotNull BlockState state, @NotNull RandomSource rand, @NotNull ModelData data) {
        BlockState material = materialOf(data);
        ChunkRenderTypeSet materialTypes = modelOf(material).getRenderTypes(material, rand, materialDataOf(data));
        return seeThrough(materialTypes)
                ? ChunkRenderTypeSet.union(OPENINGS, materialTypes, PIPE)
                : ChunkRenderTypeSet.union(OPENINGS, materialTypes);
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
        ChunkRenderTypeSet materialTypes = materialModel.getRenderTypes(material, rand, materialData);

        FixtureRing[] rings = data.get(RINGS);
        boolean[] handles = data.get(HANDLES);
        PipeKind kind = data.get(KIND) == null ? PipeKind.COPPER : data.get(KIND);
        List<BakedQuad> quads = new ArrayList<>();
        if (renderType == null || OPENINGS.contains(renderType)) {
            for (BakedQuad opening : super.getQuads(state, side, rand, ModelData.EMPTY, null)) {
                if (ringOn(rings, opening.getDirection()) == null) {
                    quads.add(retexture(opening, kind));
                }
            }
            if (side == null && rings != null) {
                for (Direction face : Direction.Plane.HORIZONTAL) {
                    FixtureRing ring = ringOn(rings, face);
                    if (ring != null) {
                        quads.add(collar(face, ring));
                    }
                }
            }
            if (side == null && handles != null) {
                for (Direction face : Direction.values()) {
                    if (handles[face.get3DDataValue()]) {
                        handleRing(face, quads);
                    }
                }
            }
        }
        if (renderType == null || materialTypes.contains(renderType)) {
            for (BakedQuad quad : materialModel.getQuads(material, side, rand, materialData, renderType)) {
                Direction face = quad.getDirection();
                FixtureRing ring = ringOn(rings, face);
                if (ring != null && liesOn(quad, face)) {
                    double[] hole = ringHole(face, ring);
                    cutHole(quad, face, hole[0], hole[1], hole[2], hole[3], quads);
                } else if (handles != null && handles[face.get3DDataValue()] && liesOn(quad, face)) {
                    // Cut the ring's square out, then put the casing's block back in the middle of it.
                    cutHole(quad, face, HANDLE_OUTER_MIN, HANDLE_OUTER_MAX, HANDLE_OUTER_MIN, HANDLE_OUTER_MAX, quads);
                    cropTo(quad, face, HANDLE_INNER_MIN, HANDLE_INNER_MAX, HANDLE_INNER_MIN, HANDLE_INNER_MAX, quads);
                } else if (isOpen(state, face) && liesOn(quad, face)) {
                    cutHole(quad, face, OPEN_MIN, OPEN_MAX, OPEN_MIN, OPEN_MAX, quads);
                } else {
                    quads.add(quad);
                }
            }
        }
        if (side == null && seeThrough(materialTypes) && (renderType == null || PIPE.contains(renderType))) {
            addPipe(state, kind, rand, quads);
        }
        return quads;
    }

    @Override
    public TextureAtlasSprite getParticleIcon(@NotNull ModelData data) {
        BlockState material = materialOf(data);
        return modelOf(material).getParticleIcon(materialDataOf(data));
    }

    /**
     * The bare pipe inside, in {@code kind}'s textures: the Fluid Pipe's core for the
     * same connections, a straight piece to each one, and from three connections up
     * the junction cube that joins them.
     */
    private static void addPipe(BlockState state, PipeKind kind, RandomSource rand, List<BakedQuad> quads) {
        List<BakedQuad> pipe = new ArrayList<>();
        BlockState bare = PipeKind.COPPER.pipe().defaultBlockState();
        for (Direction side : Direction.values()) {
            bare = bare.setValue(EncasedPipeBlock.FACING_TO_PROPERTY_MAP.get(side), isOpen(state, side));
        }
        pipe.addAll(modelOf(bare).getQuads(bare, null, rand, ModelData.EMPTY, null));
        int open = 0;
        for (Direction side : Direction.values()) {
            if (isOpen(state, side)) {
                open++;
                pipe.addAll(AllPartialModels.PIPE_ATTACHMENTS.get(ComponentPartials.CONNECTION).get(side).get()
                        .getQuads(null, null, rand, ModelData.EMPTY, null));
            }
        }
        if (open >= 3) {
            pipe.addAll(AllPartialModels.FLUID_PIPE_CASING.get().getQuads(null, null, rand, ModelData.EMPTY, null));
        }
        for (BakedQuad quad : pipe) {
            quads.add(retexture(quad, kind));
        }
    }

    /**
     * {@code quad} with its sprite swapped for {@code kind}'s version of the same
     * Create pipe texture, UVs kept in place; unchanged for copper or any other texture.
     */
    private static BakedQuad retexture(BakedQuad quad, PipeKind kind) {
        if (kind == PipeKind.COPPER) {
            return quad;
        }
        TextureAtlasSprite from = quad.getSprite();
        ResourceLocation target = kind.retexture(from.contents().name());
        if (target == null) {
            return quad;
        }
        TextureAtlasSprite to = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(target);
        if (to.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
            return quad;
        }
        int[] vertices = quad.getVertices().clone();
        for (int vertex = 0; vertex < 4; vertex++) {
            float u = (BakedQuadHelper.getU(vertices, vertex) - from.getU0()) / (from.getU1() - from.getU0());
            float v = (BakedQuadHelper.getV(vertices, vertex) - from.getV0()) / (from.getV1() - from.getV0());
            BakedQuadHelper.setU(vertices, vertex, to.getU0() + u * (to.getU1() - to.getU0()));
            BakedQuadHelper.setV(vertices, vertex, to.getV0() + v * (to.getV1() - to.getV0()));
        }
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), to, quad.isShade());
    }

    @Nullable
    private static FixtureRing ringOn(@Nullable FixtureRing[] rings, Direction face) {
        return rings == null ? null : rings[face.get3DDataValue()];
    }

    /**
     * The ring's square on a horizontal {@code face}, in block units along that
     * face's two in-plane axes ({@link #cutHole}'s {@code a} then {@code b}):
     * {aMin, aMax, bMin, bMax}. Face texture u runs from the viewer's left
     * (north: x = 1 - u, south: x = u, west: z = u, east: z = 1 - u), v from the top (y = 1 - v).
     */
    private static double[] ringHole(Direction face, FixtureRing ring) {
        double u0 = ring.u() / 16.0, u1 = (ring.u() + FixtureRing.SIZE) / 16.0;
        double y0 = 1 - (ring.v() + FixtureRing.SIZE) / 16.0, y1 = 1 - ring.v() / 16.0;
        boolean mirrored = face == Direction.NORTH || face == Direction.EAST;
        double h0 = mirrored ? 1 - u1 : u0, h1 = mirrored ? 1 - u0 : u1;
        // Z faces cut along (x, y); X faces along (y, z).
        return face.getAxis() == Direction.Axis.Z ? new double[]{h0, h1, y0, y1} : new double[]{y0, y1, h0, h1};
    }

    /**
     * The fixture's copper collar: a quad on {@code face} covering the ring's
     * square, its UVs the same square of the ring's own face texture, untinted.
     */
    private static BakedQuad collar(Direction face, FixtureRing ring) {
        return flat(face, ringHole(face, ring), blockSprite(ring.texture()));
    }

    private static TextureAtlasSprite blockSprite(ResourceLocation texture) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(texture);
    }

    /** The copper ring round a Valve Handle's base on {@code face}: four strips between the outer and inner squares. */
    private static void handleRing(Direction face, List<BakedQuad> quads) {
        TextureAtlasSprite sprite = blockSprite(HANDLE_RING);
        double o0 = HANDLE_OUTER_MIN, o1 = HANDLE_OUTER_MAX, i0 = HANDLE_INNER_MIN, i1 = HANDLE_INNER_MAX;
        quads.add(flat(face, new double[]{o0, i0, o0, o1}, sprite));
        quads.add(flat(face, new double[]{i1, o1, o0, o1}, sprite));
        quads.add(flat(face, new double[]{i0, i1, o0, i0}, sprite));
        quads.add(flat(face, new double[]{i0, i1, i1, o1}, sprite));
    }

    /**
     * A quad on {@code face} covering {@code hole} ({aMin, aMax, bMin, bMax}, as for
     * {@link #cutHole}), its UVs the same square of {@code sprite}, untinted.
     */
    private static BakedQuad flat(Direction face, double[] hole, TextureAtlasSprite sprite) {
        Direction.Axis normal = face.getAxis();
        Direction.Axis a = normal == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
        Direction.Axis b = normal == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
        double plane = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
        double[][] corners = {{hole[0], hole[2]}, {hole[0], hole[3]}, {hole[1], hole[3]}, {hole[1], hole[2]}};
        Vec3[] points = new Vec3[4];
        for (int i = 0; i < 4; i++) {
            double[] xyz = new double[3];
            xyz[normal.ordinal()] = plane;
            xyz[a.ordinal()] = corners[i][0];
            xyz[b.ordinal()] = corners[i][1];
            points[i] = new Vec3(xyz[0], xyz[1], xyz[2]);
        }
        // Wind the quad so it faces out of the block.
        Vec3 n = points[1].subtract(points[0]).cross(points[2].subtract(points[0]));
        Vec3 out = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        if (n.dot(out) < 0) {
            Vec3 swap = points[1];
            points[1] = points[3];
            points[3] = swap;
        }
        int[] vertices = new int[BakedQuadHelper.VERTEX_STRIDE * 4];
        for (int i = 0; i < 4; i++) {
            Vec3 p = points[i];
            BakedQuadHelper.setXYZ(vertices, i, p);
            vertices[i * BakedQuadHelper.VERTEX_STRIDE + BakedQuadHelper.COLOR_OFFSET] = -1;
            double[] uv = faceUv(face, p);
            BakedQuadHelper.setU(vertices, i, sprite.getU((float) uv[0]));
            BakedQuadHelper.setV(vertices, i, sprite.getV((float) uv[1]));
            BakedQuadHelper.setNormalXYZ(vertices, i, out);
        }
        return new BakedQuad(vertices, -1, face, sprite, true);
    }

    /** A point on a horizontal face to that face's texture coordinates, 0..1 (u from the viewer's left, v from the top). */
    private static double[] faceUv(Direction face, Vec3 p) {
        double u = switch (face) {
            case NORTH -> 1 - p.x;
            case SOUTH -> p.x;
            case WEST -> p.z;
            case EAST -> 1 - p.z;
            default -> p.x;
        };
        double v = switch (face) {
            case UP -> p.z;
            case DOWN -> 1 - p.z;
            default -> 1 - p.y;
        };
        return new double[]{u, v};
    }

    /**
     * {@code quad} (lying on {@code face}) with the square {@code [a0, a1] x [b0, b1]}
     * cut out (block units along the face's in-plane axes: X faces y then z, Y faces
     * x then z, Z faces x then y): what's left of it in the four strips round the hole.
     */
    private static void cutHole(BakedQuad quad, Direction face, double a0, double a1, double b0, double b1,
                                List<BakedQuad> quads) {
        Direction.Axis normal = face.getAxis();
        Direction.Axis a = normal == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
        Direction.Axis b = normal == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
        double[][] strips = {
                {0, a0, 0, 1},
                {a1, 1, 0, 1},
                {a0, a1, 0, b0},
                {a0, a1, b1, 1}};
        for (double[] strip : strips) {
            double[] min = new double[3], max = new double[3];
            min[normal.ordinal()] = -1;
            max[normal.ordinal()] = 2;
            min[a.ordinal()] = strip[0];
            max[a.ordinal()] = strip[1];
            min[b.ordinal()] = strip[2];
            max[b.ordinal()] = strip[3];
            AABB box = new AABB(min[0], min[1], min[2], max[0], max[1], max[2]);
            int[] vertices = BakedModelHelper.cropAndMove(quad.getVertices(), quad.getSprite(), box, Vec3.ZERO);
            if (!degenerate(vertices, a, b)) {
                quads.add(BakedQuadHelper.cloneWithCustomGeometry(quad, vertices));
            }
        }
    }

    /** {@code quad} (lying on {@code face}) cropped to the square {@code [a0, a1] x [b0, b1]}, same axes as {@link #cutHole}. */
    private static void cropTo(BakedQuad quad, Direction face, double a0, double a1, double b0, double b1,
                               List<BakedQuad> quads) {
        Direction.Axis normal = face.getAxis();
        Direction.Axis a = normal == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
        Direction.Axis b = normal == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
        double[] min = new double[3], max = new double[3];
        min[normal.ordinal()] = -1;
        max[normal.ordinal()] = 2;
        min[a.ordinal()] = a0;
        max[a.ordinal()] = a1;
        min[b.ordinal()] = b0;
        max[b.ordinal()] = b1;
        AABB box = new AABB(min[0], min[1], min[2], max[0], max[1], max[2]);
        int[] vertices = BakedModelHelper.cropAndMove(quad.getVertices(), quad.getSprite(), box, Vec3.ZERO);
        if (!degenerate(vertices, a, b)) {
            quads.add(BakedQuadHelper.cloneWithCustomGeometry(quad, vertices));
        }
    }

    /** Whether a cropped quad has no area left: the strip missed it. */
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

    private static boolean isOpen(BlockState state, Direction side) {
        if (state.getBlock() instanceof EmbeddedFluidValveBlock) {
            return FluidValveBlock.isOpenAt(state, side);
        }
        return state.hasProperty(EncasedPipeBlock.FACING_TO_PROPERTY_MAP.get(side))
                && state.getValue(EncasedPipeBlock.FACING_TO_PROPERTY_MAP.get(side));
    }

    /** Whether the pipe could show through the block: it draws in any layer besides solid. */
    private static boolean seeThrough(ChunkRenderTypeSet types) {
        for (RenderType type : types) {
            if (type != RenderType.solid()) {
                return true;
            }
        }
        return false;
    }

    private static BlockState materialOf(ModelData data) {
        BlockState material = data.get(MATERIAL);
        return material == null ? CopycatPipeBlocks.copycatBase() : material;
    }

    private static ModelData materialDataOf(ModelData data) {
        ModelData materialData = data.get(MATERIAL_DATA);
        return materialData == null ? ModelData.EMPTY : materialData;
    }

    private static BakedModel modelOf(BlockState state) {
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
    }
}
