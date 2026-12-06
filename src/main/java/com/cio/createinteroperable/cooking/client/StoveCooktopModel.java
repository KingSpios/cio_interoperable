package com.cio.createinteroperable.cooking.client;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Refurbished Furniture's stove without its cooktop plate when someone else's cookware sits on it.
 *
 * <p>The stove models ({@code stove_closed} / {@code stove_open}, RF 1.0.22) carry a 10x10 cooktop
 * plate that rises about 1 px into the block above (y 16 to 16.99 closed, 15.75 to 16.7 open), so a
 * Let's Do pot or pan standing on it clips through. That plate is the only tinted element in both
 * models (five faces, {@code tintindex 0}: the burner colour), so its quads are the ones with
 * tint index 0. When the chunk is meshed, {@link #getModelData} looks at the block above: anything
 * that is not air and not Refurbished Furniture's own (its frying pan sits on the plate by design)
 * hides the plate. Placing or removing the block above re-meshes the stove's section too, so it
 * follows without a block entity. Items and other renders with no model data keep the plate.</p>
 */
public final class StoveCooktopModel extends BakedModelWrapper<BakedModel> {
    private static final String REFURBISHED = "refurbished_furniture";
    private static final ModelProperty<Boolean> HIDE_COOKTOP = new ModelProperty<>();

    private StoveCooktopModel(BakedModel original) {
        super(original);
    }

    /** Wraps every blockstate variant of the light and dark stove; a no-op without Refurbished Furniture. */
    public static void wrap(Map<ModelResourceLocation, BakedModel> models) {
        models.replaceAll((key, model) -> isStove(key) ? new StoveCooktopModel(model) : model);
    }

    private static boolean isStove(ModelResourceLocation key) {
        ResourceLocation id = key.id();
        return id.getNamespace().equals(REFURBISHED)
                && (id.getPath().equals("light_stove") || id.getPath().equals("dark_stove"))
                && !key.variant().equals("inventory");
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        ModelData data = super.getModelData(level, pos, state, modelData);
        BlockState above = level.getBlockState(pos.above());
        if (above.isAir() || BuiltInRegistries.BLOCK.getKey(above.getBlock()).getNamespace().equals(REFURBISHED)) {
            return data;
        }
        return data.derive().with(HIDE_COOKTOP, Boolean.TRUE).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData extraData,
                                    @Nullable RenderType renderType) {
        List<BakedQuad> quads = super.getQuads(state, side, rand, extraData, renderType);
        if (!Boolean.TRUE.equals(extraData.get(HIDE_COOKTOP))) {
            return quads;
        }
        List<BakedQuad> kept = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            if (quad.getTintIndex() != 0) {
                kept.add(quad);
            }
        }
        return kept;
    }
}
