package com.cio.createinteroperable.powerkit.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.powerkit.PowerKitPaint;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A dyeable Power Kit's block models, wrapped so a painted kit
 * ({@link PowerKitPaint#COLOR}) draws its body box from the dye's sheet: every
 * quad on the kit's body sheet is moved, at the same place, onto the sheet
 * generated for that dye from the kit's white panel
 * ({@code generateDyedTextures}, {@code src/main/dyeable/}). The generated
 * sheets differ from the body sheet only inside the painted panel, so the
 * other parts drawn from it (switches, rails) look the same. Unpainted kits
 * ({@link PowerKitPaint.Color#FACTORY}) and items are left alone.
 */
public final class PowerKitPaintModel extends BakedModelWrapper<BakedModel> {
    private final TextureAtlasSprite body;
    private final Map<PowerKitPaint.Color, TextureAtlasSprite> painted;

    private PowerKitPaintModel(BakedModel model, TextureAtlasSprite body, Map<PowerKitPaint.Color, TextureAtlasSprite> painted) {
        super(model);
        this.body = body;
        this.painted = painted;
    }

    /**
     * Wraps every state's model of {@code block}, whose body box is drawn from
     * {@code bodyTexture} and whose painted sheets are
     * {@code textures/block/power_kit/<family>_<dye>.png}; from
     * {@code ModelEvent.ModifyBakingResult}.
     */
    public static void wrap(Map<ModelResourceLocation, BakedModel> models, Function<Material, TextureAtlasSprite> sprites,
                            Block block, ResourceLocation bodyTexture, String family) {
        TextureAtlasSprite body = sprites.apply(new Material(InventoryMenu.BLOCK_ATLAS, bodyTexture));
        Map<PowerKitPaint.Color, TextureAtlasSprite> painted = new EnumMap<>(PowerKitPaint.Color.class);
        for (PowerKitPaint.Color color : PowerKitPaint.Color.values()) {
            if (color.dye != null) {
                painted.put(color, sprites.apply(new Material(InventoryMenu.BLOCK_ATLAS,
                        CreateInteroperable.rl("block/power_kit/" + family + "_" + color.getSerializedName()))));
            }
        }
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            models.computeIfPresent(BlockModelShaper.stateToModelLocation(state), (location, model) -> new PowerKitPaintModel(model, body, painted));
        }
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand,
                                    @NotNull ModelData data, @Nullable RenderType renderType) {
        List<BakedQuad> quads = super.getQuads(state, side, rand, data, renderType);
        TextureAtlasSprite target = state != null && state.hasProperty(PowerKitPaint.COLOR) ? painted.get(state.getValue(PowerKitPaint.COLOR)) : null;
        if (target == null) {
            return quads;
        }
        List<BakedQuad> out = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            out.add(quad.getSprite() == body ? repaint(quad, target) : quad);
        }
        return out;
    }

    /** {@code quad} moved from the body sheet onto {@code target}, at the same place within it. */
    private BakedQuad repaint(BakedQuad quad, TextureAtlasSprite target) {
        int[] vertices = quad.getVertices().clone();
        for (int i = 0; i < 4; i++) {
            int at = i * IQuadTransformer.STRIDE + IQuadTransformer.UV0;
            float u = Float.intBitsToFloat(vertices[at]);
            float v = Float.intBitsToFloat(vertices[at + 1]);
            vertices[at] = Float.floatToRawIntBits(target.getU(body.getUOffset(u)));
            vertices[at + 1] = Float.floatToRawIntBits(target.getV(body.getVOffset(v)));
        }
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), target, quad.isShade(), quad.hasAmbientOcclusion());
    }
}
