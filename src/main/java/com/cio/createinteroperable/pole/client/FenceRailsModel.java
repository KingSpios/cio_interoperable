package com.cio.createinteroperable.pole.client;

import com.cio.createinteroperable.pole.UtilityPoleBlock;
import com.mojang.math.Transformation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The BASE's fence rails ({@link UtilityPoleBlock#hasFenceRails}): vanilla's
 * {@code block/fence_side} arm, cut where it meets the post and drawn in the texture of the
 * fence beside it.
 *
 * <p><b>Geometry, from vanilla 1.21.1's fence_side.json</b> (drawn reaching north): top bar
 * x 7-9, y 12-15 (its top 1 px below the block's), a 3 px gap (y 9-12), lower bar x 7-9,
 * y 6-9. The fence's own arm runs z 0-9 to its post's middle. Here it stops at the BASE's
 * post face, z 6 (the BASE is 4 px across, 6-10), so the rails stay in the pole's space.
 * The two ends aren't drawn: one is against the post, the other against the fence's own
 * arm, which reaches the shared face.</p>
 *
 * <p><b>Pixel for pixel</b>: the faces take vanilla's own UVs cut to the same 6 px, and turn
 * to each side the way the fence's blockstate turns its arms (north 0, east 90, south 180,
 * west 270), with uvlock, through vanilla's {@link FaceBakery}. Each rail is therefore exactly
 * the fence's arm in that direction, minus the part inside the post.</p>
 */
final class FenceRailsModel {
    /** The fence texture of each side's rails, null where there are none; indexed by {@link Direction#get2DDataValue}. */
    record Sprites(@Nullable TextureAtlasSprite south, @Nullable TextureAtlasSprite west,
                   @Nullable TextureAtlasSprite north, @Nullable TextureAtlasSprite east) {
        @Nullable
        TextureAtlasSprite at(Direction side) {
            return switch (side) {
                case SOUTH -> south;
                case WEST -> west;
                case NORTH -> north;
                case EAST -> east;
                default -> null;
            };
        }
    }

    /** Where the post's face is, the rails' inner end, in pixels from the block's edge. */
    static final float POST_FACE = 6;
    /** The bars, drawn reaching north (from, to), in pixels: vanilla fence_side.json's, cut at {@link #POST_FACE}. */
    private static final float[][] BARS = {
            {7, 12, 0, 9, 15, POST_FACE},
            {7, 6, 0, 9, 9, POST_FACE},
    };
    /** Vanilla's face UVs for each bar (u0, v0, u1, v1), cut to the same length: up/down, then west/east. */
    private static final float[][][] UVS = {
            {{7, 0, 9, POST_FACE}, {0, 1, POST_FACE, 4}},
            {{7, 0, 9, POST_FACE}, {0, 7, POST_FACE, 10}},
    };
    private static final Direction[] FACES = {Direction.DOWN, Direction.UP, Direction.WEST, Direction.EAST};
    private static final FaceBakery BAKERY = new FaceBakery();

    private FenceRailsModel() {
    }

    /** The fences' textures for this BASE's rails; null when it has none. */
    @Nullable
    static Sprites of(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        TextureAtlasSprite[] sprites = new TextureAtlasSprite[4];
        boolean any = false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (UtilityPoleBlock.hasFenceRails(state, side)) {
                sprites[side.get2DDataValue()] = spriteOf(level.getBlockState(pos.relative(side)), side.getOpposite());
                any = true;
            }
        }
        return any ? new Sprites(sprites[0], sprites[1], sprites[2], sprites[3]) : null;
    }

    /**
     * The texture of the fence's arm reaching {@code towardPole}: the sprite of one of its
     * model's quads lying in that arm (past its post, at bar height), else its particle.
     */
    private static TextureAtlasSprite spriteOf(BlockState fence, Direction towardPole) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(fence);
        List<BakedQuad> quads = new ArrayList<>(model.getQuads(fence, null, RandomSource.create(42), ModelData.EMPTY, null));
        quads.addAll(model.getQuads(fence, towardPole, RandomSource.create(42), ModelData.EMPTY, null));
        for (BakedQuad quad : quads) {
            float[] centre = centre(quad);
            double along = towardPole.getAxis().choose(centre[0], centre[1], centre[2]);
            boolean inArm = towardPole.getAxisDirection() == Direction.AxisDirection.POSITIVE ? along > 10 / 16f : along < 6 / 16f;
            if (inArm && centre[1] > 5 / 16f && centre[1] < 16 / 16f) {
                return quad.getSprite();
            }
        }
        return model.getParticleIcon(ModelData.EMPTY);
    }

    private static float[] centre(BakedQuad quad) {
        int[] data = quad.getVertices();
        int stride = data.length / 4;
        float[] centre = new float[3];
        for (int v = 0; v < 4; v++) {
            for (int axis = 0; axis < 3; axis++) {
                centre[axis] += Float.intBitsToFloat(data[v * stride + axis]) / 4;
            }
        }
        return centre;
    }

    /** Every side's rails, baked. */
    static List<BakedQuad> quads(Sprites sprites) {
        List<BakedQuad> quads = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            TextureAtlasSprite sprite = sprites.at(side);
            if (sprite != null) {
                ModelState turn = uvLocked(BlockModelRotation.by(0, yRotation(side)).getRotation());
                for (int bar = 0; bar < BARS.length; bar++) {
                    float[] box = BARS[bar];
                    Vector3f from = new Vector3f(box[0], box[1], box[2]), to = new Vector3f(box[3], box[4], box[5]);
                    for (Direction face : FACES) {
                        float[] uv = UVS[bar][face.getAxis() == Direction.Axis.Y ? 0 : 1].clone();
                        BlockElementFace element = new BlockElementFace(null, -1, "#texture", new BlockFaceUV(uv, 0));
                        quads.add(BAKERY.bakeQuad(from, to, element, sprite, face, turn, null, true));
                    }
                }
            }
        }
        return quads;
    }

    /** How the fence's blockstate turns its north arm to {@code side}. */
    private static int yRotation(Direction side) {
        return switch (side) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    private static ModelState uvLocked(Transformation rotation) {
        return new ModelState() {
            @Override
            public Transformation getRotation() {
                return rotation;
            }

            @Override
            public boolean isUvLocked() {
                return true;
            }
        };
    }
}
