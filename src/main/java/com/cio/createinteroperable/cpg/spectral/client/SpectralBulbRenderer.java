package com.cio.createinteroperable.cpg.spectral.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.modules.PowerGridModule;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import java.util.EnumMap;
import java.util.Map;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.state.BlockState;
import org.patryk3211.powergrid.collections.ModdedRenderLayers;
import org.patryk3211.powergrid.electricity.light.bulb.LightBulb;
import org.patryk3211.powergrid.electricity.light.bulb.LightBulbState;
import org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightBlock;
import org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightBlockEntity;
import org.patryk3211.powergrid.general.ceilingtile.lamp.CeilingTileLampBlockEntity;
import com.cio.createinteroperable.cpg.spectral.SpectralBulb;
import com.cio.createinteroperable.cpg.spectral.SpectralBulbWard;
import com.cio.createinteroperable.cpg.spectral.SpectralKind;

/**
 * Client side of the spectral bulbs.
 * <ul>
 *   <li>The bulb in a PG fixture: {@link #init} hands each bulb its models (a
 *   1x6 px pin standing on the socket, dark when off, near white when lit)
 *   and the glass PG's own fixture renderer tints while lit.</li>
 *   <li>Factory Light and Ceiling Tile Lamp: the lens itself takes the bulb's
 *   colour in the block model ({@link SpectralFixtureModel}). On top of that
 *   PG's renderer draws a warm glow plane under the lens and, for the Factory
 *   Light, warm rays; {@link #renderFactoryLight} / {@link #renderCeilingLamp}
 *   (from mixins on those renderers) replace them: no glow plane (it z-fought
 *   the lens), and while lit a dark translucent haze under additive rays in
 *   the bulb's colours, same rotation per part as PG.</li>
 * </ul>
 */
public final class SpectralBulbRenderer {
    private static final float HAZE_ALPHA = 0.85f;
    private static final Map<SpectralKind, Models> MODELS = new EnumMap<>(SpectralKind.class);

    /** One kind's PartialModels. */
    private record Models(EnumMap<LightBulb.State, PartialModel> bulb, PartialModel glass, PartialModel[] rays) {
        static Models of(SpectralKind kind) {
            EnumMap<LightBulb.State, PartialModel> bulb = new EnumMap<>(LightBulb.State.class);
            PartialModel on = model(kind, kind.id + "_light_bulb_on");
            bulb.put(LightBulb.State.OFF, model(kind, kind.id + "_light_bulb"));
            bulb.put(LightBulb.State.LOW_POWER, on);
            bulb.put(LightBulb.State.ON, on);
            bulb.put(LightBulb.State.BROKEN, model(kind, kind.id + "_light_bulb_broken"));
            bulb.put(LightBulb.State.LIGHT, model(kind, kind.id + "_light_bulb_light"));
            // indexed like the Factory Light's parts: 0 single, 1 front, 2 center, 3 back
            PartialModel[] rays = {model(kind, "factory_light/rays_single"), model(kind, "factory_light/rays_front"),
                    model(kind, "factory_light/rays_center"), model(kind, "factory_light/rays_back")};
            return new Models(bulb, model(kind, kind.id + "_light_bulb_glass"), rays);
        }
    }

    static {
        for (SpectralKind kind : SpectralKind.values()) {
            MODELS.put(kind, Models.of(kind));
        }
    }

    private SpectralBulbRenderer() {
    }

    private static PartialModel model(SpectralKind kind, String name) {
        return PartialModel.of(CreateInteroperable.rl("block/" + kind.id + "_bulb/" + name));
    }

    /** Registers the PartialModels (before Flywheel bakes its set) and gives each bulb item its models. */
    public static void init() {
        for (SpectralBulb bulb : new SpectralBulb[] {PowerGridModule.UV_LIGHT_BULB.get(), PowerGridModule.IR_LIGHT_BULB.get()}) {
            Models models = MODELS.get(bulb.kind());
            bulb.setModels(models.bulb()::get, models.glass());
        }
    }

    /** A Ceiling Tile Lamp holding a spectral bulb: nothing over its (coloured, glowing) lens; false (PG draws it) for any other bulb. */
    public static boolean renderCeilingLamp(CeilingTileLampBlockEntity be) {
        return SpectralBulbWard.kindOf(be.getBulbState()) != null;
    }

    /** Draws a Factory Light holding a spectral bulb; false (PG draws it) for any other bulb. */
    public static boolean renderFactoryLight(FactoryLightBlockEntity be, PoseStack ms, MultiBufferSource buffer, int light) {
        LightBulbState bulb = be.getBulbState();
        SpectralKind kind = SpectralBulbWard.kindOf(bulb);
        if (kind == null) {
            return false;
        }
        float alpha = bulb.isBurned() ? 0 : bulb.getAlpha();
        if (alpha <= 0) {
            return true;
        }
        BlockState state = be.getBlockState();
        int part = state.getValue(FactoryLightBlock.PART);
        // PG's FactoryLightRenderer: the X-axis parts (4..6) are the Z-axis rays turned 90 degrees.
        int rotation = part >= 4 ? 90 : 0;
        PartialModel rays = MODELS.get(kind).rays()[part == 0 ? 0 : (part - 1) % 3 + 1];
        CachedBuffers.partial(rays, state)
                .rotateYCenteredDegrees(rotation)
                .light(light)
                .color(kind.haze[0], kind.haze[1], kind.haze[2], (int) (255 * HAZE_ALPHA * alpha))
                .renderInto(ms, buffer.getBuffer(RenderType.translucent()));
        int a = (int) (alpha * 255);
        CachedBuffers.partial(rays, state)
                .rotateYCenteredDegrees(rotation)
                .light(light)
                .color(a, a, a, 255)
                .renderInto(ms, buffer.getBuffer(ModdedRenderLayers.getAdditive()));
        return true;
    }
}
