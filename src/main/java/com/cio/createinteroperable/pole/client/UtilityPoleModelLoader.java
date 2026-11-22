package com.cio.createinteroperable.pole.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * The {@code createinteroperable:utility_pole} model loader: bakes every
 * Utility Pole part model ({@link UtilityPoleModel.Part}) at each of the four
 * quarter turns, the same way a blockstate {@code "y"} rotation would, and
 * hands them to the {@link UtilityPoleModel} that puts a pole together.
 *
 * <p>An optional {@code "retexture"} object maps part textures to the ones
 * this model wears instead (the Power Grid pole's dark insulators). They're
 * swapped on the baked quads rather than by baking the parts with other
 * sprites, since the baker may hand back a part it already baked for the
 * other pole under the same name and rotation.</p>
 */
public final class UtilityPoleModelLoader implements IGeometryLoader<UtilityPoleModelLoader.Geometry> {
    public static final ResourceLocation ID = CreateInteroperable.rl("utility_pole");
    public static final UtilityPoleModelLoader INSTANCE = new UtilityPoleModelLoader();

    private UtilityPoleModelLoader() {
    }

    @Override
    public Geometry read(JsonObject json, JsonDeserializationContext context) {
        Map<ResourceLocation, ResourceLocation> retexture = new HashMap<>();
        if (json.has("retexture")) {
            for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("retexture").entrySet()) {
                retexture.put(ResourceLocation.parse(entry.getKey()), ResourceLocation.parse(entry.getValue().getAsString()));
            }
        }
        return new Geometry(Map.copyOf(retexture));
    }

    public static final class Geometry implements IUnbakedGeometry<Geometry> {
        private final Map<ResourceLocation, ResourceLocation> retexture;

        Geometry(Map<ResourceLocation, ResourceLocation> retexture) {
            this.retexture = retexture;
        }

        @Override
        public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites,
                               ModelState modelState, ItemOverrides overrides) {
            UtilityPoleModel.Part[] parts = UtilityPoleModel.Part.values();
            BakedModel[][] baked = new BakedModel[parts.length][4];
            for (UtilityPoleModel.Part part : parts) {
                for (int turn = 0; turn < 4; turn++) {
                    baked[part.ordinal()][turn] = baker.bake(part.location, BlockModelRotation.by(0, turn * 90), sprites);
                }
            }
            Map<ResourceLocation, TextureAtlasSprite> swaps = new HashMap<>();
            retexture.forEach((from, to) -> swaps.put(from, sprites.apply(new Material(InventoryMenu.BLOCK_ATLAS, to))));
            return new UtilityPoleModel(baked, sprites.apply(context.getMaterial("particle")), Map.copyOf(swaps));
        }

        @Override
        public void resolveParents(Function<ResourceLocation, UnbakedModel> modelGetter, IGeometryBakingContext context) {
            for (UtilityPoleModel.Part part : UtilityPoleModel.Part.values()) {
                modelGetter.apply(part.location).resolveParents(modelGetter);
            }
        }
    }
}
