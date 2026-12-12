package com.cio.createinteroperable.thermal.steam.client;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Makes a working steam heater's tubes glow at full brightness, like an instrument's lit visor: only the quads drawn
 * with a tube texture, so the Steam Hearth's brass and basin stay lit by the world. Done on the baked model because the
 * Urban Decor radiator's elements live in that mod's own model, and a heat level's model only swaps a texture.
 */
public final class HeatGlowModel extends BakedModelWrapper<BakedModel> {
    private static final IQuadTransformer FULL_BRIGHT = QuadTransformers.applyingLightmap(15, 15);

    /** Glowing quads by {@link Direction#ordinal()}, the last slot for quads with no cull face. Baked models never change. */
    @SuppressWarnings("unchecked")
    private final List<BakedQuad>[] glowing = new List[Direction.values().length + 1];

    private HeatGlowModel(BakedModel original) {
        super(original);
    }

    /** Wraps every WARM, HOT and BLAZING radiator model in {@code models}. */
    public static void wrap(Map<ModelResourceLocation, BakedModel> models) {
        models.replaceAll((key, model) -> glows(key) ? new HeatGlowModel(model) : model);
    }

    private static boolean glows(ModelResourceLocation key) {
        String variant = key.variant();
        if (!variant.contains("heat_level=warm") && !variant.contains("heat_level=hot") && !variant.contains("heat_level=blazing")) {
            return false;
        }
        ResourceLocation id = key.id();
        return (id.getNamespace().equals("createinteroperable") && id.getPath().startsWith("multi_radiator_"))
                || (id.getNamespace().equals("urban_decor") && id.getPath().equals("radiator"));
    }

    private static boolean isTube(BakedQuad quad) {
        String texture = quad.getSprite().contents().name().getPath();
        return texture.startsWith("block/radiator_tube/") || texture.startsWith("block/urban_radiator/");
    }

    private List<BakedQuad> glow(@Nullable Direction side, List<BakedQuad> quads) {
        int slot = side == null ? glowing.length - 1 : side.ordinal();
        List<BakedQuad> known = glowing[slot];
        if (known != null) {
            return known;
        }
        List<BakedQuad> made = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            if (isTube(quad)) {
                BakedQuad lit = FULL_BRIGHT.process(quad);
                made.add(new BakedQuad(lit.getVertices(), lit.getTintIndex(), lit.getDirection(), lit.getSprite(), false, false));
            } else {
                made.add(quad);
            }
        }
        glowing[slot] = made;
        return made;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
        return glow(side, super.getQuads(state, side, rand));
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData extraData,
                                    @Nullable RenderType renderType) {
        return glow(side, super.getQuads(state, side, rand, extraData, renderType));
    }
}
