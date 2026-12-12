package com.cio.createinteroperable.cpg.spectral.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.cpg.spectral.SpectralBulbWard;
import com.cio.createinteroperable.cpg.spectral.SpectralKind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightBlock;
import org.patryk3211.powergrid.electricity.light.fixture.AbstractLightFixtureBlockEntity;
import org.patryk3211.powergrid.general.ceilingtile.lamp.CeilingTileLampBlock;

/**
 * Power Grid's Factory Light and Ceiling Tile Lamp block models, wrapped so a
 * fixture holding a spectral bulb shows a lens in the bulb's colour: the
 * lens's own downward face (the faces drawn from PG's {@code factorylight}
 * sheet) is re-pointed at a dark copy of that sheet in the bulb's colour, and
 * while the bulb is lit at a bright one, drawn full-bright and unshaded so it
 * reads as glowing. No extra layer over PG's lens: it is the same quad,
 * retextured.
 *
 * <p>Which bulb the fixture holds comes from its block entity when the chunk
 * is meshed; whether it is lit, from its blockstate ({@code POWER} /
 * {@code STATE}). A bulb swap re-meshes the block ({@link SpectralBulbWard#fixtureChanged}).</p>
 */
public final class SpectralFixtureModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<SpectralKind> KIND = new ModelProperty<>();
    private static final ResourceLocation PG_LENS = ResourceLocation.fromNamespaceAndPath("powergrid", "block/factory_light/factorylight");

    /** A kind's lens sheets. */
    private record Lens(TextureAtlasSprite off, TextureAtlasSprite on) {
    }

    private final Predicate<BlockState> lit;
    private final TextureAtlasSprite pgLens;
    private final Map<SpectralKind, Lens> lenses = new EnumMap<>(SpectralKind.class);

    private SpectralFixtureModel(BakedModel model, Predicate<BlockState> lit, Function<Material, TextureAtlasSprite> sprites) {
        super(model);
        this.lit = lit;
        this.pgLens = sprites.apply(new Material(InventoryMenu.BLOCK_ATLAS, PG_LENS));
        for (SpectralKind kind : SpectralKind.values()) {
            String folder = "block/" + kind.id + "_bulb/";
            lenses.put(kind, new Lens(
                    sprites.apply(new Material(InventoryMenu.BLOCK_ATLAS, CreateInteroperable.rl(folder + "factory_light_lens"))),
                    sprites.apply(new Material(InventoryMenu.BLOCK_ATLAS, CreateInteroperable.rl(folder + "factory_light_lens_on")))));
        }
    }

    /** Wraps the Factory Light's and Ceiling Tile Lamp's models; from {@code ModelEvent.ModifyBakingResult}. */
    public static void wrap(Map<ModelResourceLocation, BakedModel> models, Function<Material, TextureAtlasSprite> sprites) {
        wrap(models, sprites, pgBlock("factory_light"), state -> state.getValue(FactoryLightBlock.POWER) >= 2);
        wrap(models, sprites, pgBlock("ceiling_tile_lamp"), state -> {
            CeilingTileLampBlock.State lamp = state.getValue(CeilingTileLampBlock.STATE);
            return lamp == CeilingTileLampBlock.State.LAMP_LOW_POWER || lamp == CeilingTileLampBlock.State.LAMP_ON;
        });
    }

    /** By id: PG's own block entries need Registrate on the compile classpath. */
    private static Block pgBlock(String name) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("powergrid", name));
    }

    private static void wrap(Map<ModelResourceLocation, BakedModel> models, Function<Material, TextureAtlasSprite> sprites,
                             Block block, Predicate<BlockState> lit) {
        if (block == Blocks.AIR) {
            return;
        }
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            models.computeIfPresent(BlockModelShaper.stateToModelLocation(state), (location, model) -> new SpectralFixtureModel(model, lit, sprites));
        }
    }

    @Override
    public @NotNull ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        ModelData data = super.getModelData(level, pos, state, modelData);
        SpectralKind kind = level.getBlockEntity(pos) instanceof AbstractLightFixtureBlockEntity fixture
                ? SpectralBulbWard.kindOf(fixture.getBulbState()) : null;
        return kind != null ? data.derive().with(KIND, kind).build() : data;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand,
                                    @NotNull ModelData data, @Nullable RenderType renderType) {
        List<BakedQuad> quads = super.getQuads(state, side, rand, data, renderType);
        SpectralKind kind = data.get(KIND);
        if (state == null || kind == null) {
            return quads;
        }
        boolean on = lit.test(state);
        Lens lens = lenses.get(kind);
        List<BakedQuad> out = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            out.add(quad.getDirection() == Direction.DOWN && quad.getSprite() == pgLens ? lens(quad, on ? lens.on() : lens.off(), on) : quad);
        }
        return out;
    }

    /** {@code quad} on {@code target}; lit: full-bright and unshaded. */
    private BakedQuad lens(BakedQuad quad, TextureAtlasSprite target, boolean on) {
        int[] vertices = quad.getVertices().clone();
        for (int i = 0; i < 4; i++) {
            int at = i * IQuadTransformer.STRIDE;
            float u = Float.intBitsToFloat(vertices[at + IQuadTransformer.UV0]);
            float v = Float.intBitsToFloat(vertices[at + IQuadTransformer.UV0 + 1]);
            vertices[at + IQuadTransformer.UV0] = Float.floatToRawIntBits(target.getU(pgLens.getUOffset(u)));
            vertices[at + IQuadTransformer.UV0 + 1] = Float.floatToRawIntBits(target.getV(pgLens.getVOffset(v)));
            if (on) {
                vertices[at + IQuadTransformer.UV2] = LightTexture.FULL_BRIGHT;
            }
        }
        return on
                ? new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), target, false, false)
                : new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), target, quad.isShade(), quad.hasAmbientOcclusion());
    }
}
