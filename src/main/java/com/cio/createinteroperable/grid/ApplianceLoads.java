package com.cio.createinteroperable.grid;

import com.cio.createinteroperable.mts.MtsAaPowerNodeBlockEntity;
import com.mrcrayfish.furniture.refurbished.blockentity.IHomeControlDevice;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;

import java.util.HashMap;
import java.util.Map;

/**
 * The rated electrical load of every Crayfish Refurbished Furniture appliance,
 * for the DEB.
 *
 * <p>Keyed by {@link net.minecraft.world.level.block.entity.BlockEntityType}
 * <em>registry id</em> (e.g. {@code refurbished_furniture:microwave}) rather
 * than the type object itself — Crayfish's {@code ModBlockEntities} fields are
 * typed as {@code com.mrcrayfish.framework.api.registry.RegistryEntry}, which
 * lives in MrCrayfish's separate Framework library and isn't on this addon's
 * classpath. Every cosmetic variant of a family (16 lamp colours, 20 ceiling
 * fans, light/dark pairs) shares one BE type, so this is ~13 rows, not ~78.</p>
 *
 * <p>Wattages are anchored to Power Grid's own light bulbs (from the 0.6.0.1
 * jar): the standard {@code LIGHT_BULB} is 30&nbsp;W&nbsp;@&nbsp;120&nbsp;V,
 * the {@code LV_LIGHT_BULB} is 3&nbsp;W&nbsp;@&nbsp;12&nbsp;V. A Crayfish room
 * light is one LV bulb; everything else scales from there by real-world
 * appliance ratios.</p>
 *
 * <p>The DEB sums the rated watts of every <em>linked</em> appliance on a rail,
 * but an appliance with a manual power switch (fridge, stove, microwave,
 * everything implementing Crayfish's {@link IHomeControlDevice})
 * only counts while it is switched <em>on</em> (see {@link #isDrawingPower}).
 * Everything without a switch draws its rated load whenever it is linked. The
 * on/off test reads the appliance's own manual switch, never its
 * {@code isNodePowered()} state — the latter is what the DEB itself drives, so
 * reading it back would close a feedback loop.</p>
 */
public final class ApplianceLoads {
    private ApplianceLoads() {}

    private static final String CRAYFISH = "refurbished_furniture";

    /** Rail assignment plus rated power draw (W at the pool's nominal voltage). */
    public record Spec(Pool pool, double watts) {}

    private static final Map<ResourceLocation, Spec> SPECS = new HashMap<>();

    static {
        // --- 12 V rail: lighting + low-power electronics ---
        put("ceiling_light", Pool.LV, 3);     // one BE type behind ceiling light + all 16 lamp colours (1 CPG LV bulb)
        put("television",    Pool.LV, 8);
        put("computer",      Pool.LV, 15);
        put("doorbell",      Pool.LV, 2);
        put("lightswitch",   Pool.LV, 0.5);   // a relay, effectively free

        // --- 120 V rail: motors + heating ---
        put("ceiling_fan",   Pool.MV, 40);
        put("range_hood",    Pool.MV, 75);
        put("workbench",     Pool.MV, 100);
        put("freezer",       Pool.MV, 150);
        put("toaster",       Pool.MV, 900);
        put("microwave",     Pool.MV, 1000);
        put("stove",         Pool.MV, 1500);
        // recycle_bin is deliberately absent too: it needs no power (CrayfishRecycleBinUnpoweredMixin).
        // electricity_generator is deliberately absent — its recipe is
        // data-pack'd out and generation is 100% CPG and CEE via the DEB.

        // --- other mods (soft; a no-op unless installed) ---
        // Let's Do Furniture gramophone — a powered speaker. Made a Crayfish
        // consumer by com.cio.createinteroperable.mixin.letsdo.GramophoneBlockEntityMixin
        // (implements MeteredAppliance), so it is billed only while a disc plays.
        put("furniture", "gramophone", Pool.LV, 10);
        // Let's Do Furniture + Candlelight lamps / street lanterns + Alpine
        // Whispers fairy lights — one CIO BE type
        // (com.cio.createinteroperable.letsdo.LetsDoLampBlockEntity) rides on
        // every one; 3 W each, mirroring a Crayfish lamp, billed only while lit.
        put("createinteroperable", "letsdo_lamp", Pool.LV, 3);
        // Let's Do Furniture 1.1.7+ street lantern (IronStreetLanternBlock) keeps
        // its own block entity for its flower pots; the node rides on that
        // (com.cio.createinteroperable.mixin.letsdo.FurnitureStreetLanternNodeMixin).
        put("furniture", "street_lantern", Pool.LV, 3);
        // Let's Do Beachparty — radio (a powered speaker, billed only while a
        // track plays via MeteredAppliance) and mini-fridge (a compressor: draws
        // its rated load whenever linked, and won't ferment while unpowered).
        // Made Crayfish consumers by com.cio.createinteroperable.mixin.letsdo
        // Radio*/MiniFridge* mixins.
        put("beachparty", "radio", Pool.LV, 10);
        put("beachparty", "mini_fridge", Pool.MV, 85);
        // Bibliocraft Fancy Crafter — an auto-crafter whose own ticker already
        // refuses to run without a vanilla POWERED blockstate; CIO drives that
        // from the grid instead of redstone (see FancyCrafterNodeMixin). One BE
        // type behind every wood variant. Billed only while it has a recipe
        // staged (MeteredAppliance), like a real workbench (100 W, 120 V).
        put("bibliocraft", "fancy_crafter", Pool.MV, 100);
        // Create Train Navigator Advanced Display — a lit information panel. One
        // BE type behind every display shape and any board size; drawn like a
        // television (8 W, 12 V) whenever a block of it is wired. A freestanding
        // display renders its texts only while powered (see
        // com.cio.createinteroperable.mixin.crn.CrnDisplayNodeMixin); contraption
        // displays are left alone.
        put("createrailwaysnavigator", "advanced_display_block_entity", Pool.LV, 8);

        // Vista (cameramod)'s TV, keyed by a base per-tile rating (one TVBlock
        // implements ScalableAppliance so a connected wall bills one unit per
        // screen tile, see com.cio.createinteroperable.mixin.vista). Vista 5.5.x
        // registers the block entity type as "television" (read from its
        // VistaMod bytecode); older builds used "tv". Without a matching row a
        // Power Kit skips the TV entirely, so it never receives power.
        put("vista", "television", Pool.LV, 8);
        put("vista", "tv", Pool.LV, 8);

        // Iden's Decor lights — Iden's Decor itself makes its LightBlockEntity a
        // Crayfish IModuleNode (its own CompatRefurbishedFurnitureMixin), so it
        // can already be wrench-linked, but ships no load figure. One BE type
        // behind all 16 light blocks (LED lamps in every colour, light bulb,
        // industrial red lamp, fluorescent light, ceiling lamp); 3 W each,
        // mirroring a Crayfish lamp. Billed whenever linked: a light only
        // accepts links in its "refurbished_energy" pliers mode (0 max
        // connections otherwise, and a mode change drops them), where it has
        // no switch of its own — its POWERED state is driven by the node.
        put("iden_decor", "light_be", Pool.LV, 3);
        // Iden's Decor Computer — made a node by mixin.letsdo.IdenComputerNodeMixin
        // (+ IdenComputerBlockEntityMixin under Crayfish); shows its floppy disk's
        // text only while powered. Rated like the Crayfish computer (15 W, 12 V),
        // billed only while a disk is in (MeteredAppliance).
        put("iden_decor", "computer_be", Pool.LV, 15);
        // Iden's Decor telephone — CIO's swapped-in block (iden/IdenTelephones)
        // with its own BE (PG-installed or CEE-only type). A doorbell-class load
        // (2 W, 12 V), billed only while ringing or on a call (MeteredAppliance).
        put("createinteroperable", "iden_telephone", Pool.LV, 2);
        put("createinteroperable", "iden_cee_telephone", Pool.LV, 2);
        // CIO's Electric twins of Iden's buttons / switches / control panels
        // (com.cio.createinteroperable.iden) — one BE type. A relay, like the
        // Crayfish lightswitch above; billed only while closed (MeteredAppliance).
        put("createinteroperable", "electric_switch", Pool.LV, 0.5);
        // Urban Decor washing machine (com.cio.createinteroperable.urbandecor) - a
        // domestic drum motor + pump, 500 W on the 120 V rail, billed only while a
        // wash cycle runs (MeteredAppliance).
        put("createinteroperable", "urban_washer", Pool.MV, 500);
        // Urban Decor dryer: the washing machine's drum without the pump, rated the same.
        put("createinteroperable", "urban_dryer", Pool.MV, 500);
        // Urban Decor dishwasher: the washing machine's drum and pump again, rated the same.
        put("createinteroperable", "urban_dishwasher", Pool.MV, 500);
        // Urban Decor stainless steel lanterns (UrbanLanternBlockEntity): twice a Crayfish
        // ceiling light (3 W), billed only while lit (MeteredAppliance).
        put("createinteroperable", "urban_lantern", Pool.LV, 6);
        // Urban Decor floor lamp (UrbanFloorLampBlockEntity, upper half): the same 6 W, billed only while lit.
        put("createinteroperable", "urban_floor_lamp", Pool.LV, 6);
        // Urban Decor desk fan (UrbanFanBlockEntity): a small motor, billed only while it blows.
        put("createinteroperable", "urban_fan", Pool.MV, 30);
        // Bling Radio (RadioBlingBlockEntity) on a Power Kit network: billed while switched on.
        put("createinteroperable", "radio_bling", Pool.LV, 10);
        // Urban Decor oven: Refurbished Furniture's stove (1500 W on the 120 V rail), billed only
        // while it cooks. It rides on Urban Decor's own smoker block entity, shared with the
        // microwave, which is never a node (UrbanOvenNodeMixin.applianceValid).
        put("urban_decor", "smoker_decor", Pool.MV, 1500);
        // Urban Decor microwave (750 W, half the oven's) and stove (1500 W, scaled up from this row
        // by UrbanFurnaceNodeMixin): one furnace-decor block entity type behind both.
        put("urban_decor", "furnace_decor", Pool.MV, 750);
        // Urban Decor fridge and freezer (UrbanColdNodeMixin, on the storage block entity its
        // cupboards share, which are never nodes): compressors, drawing whenever linked. This
        // 100 W row is scaled (ScalableAppliance) to 85 W for the fridge (Beachparty's mini fridge)
        // and 150 W for the freezer (Refurbished Furniture's).
        put("urban_decor", "storage_decor", Pool.MV, 100);
        // Urban Decor speaker (com.cio.createinteroperable.mixin.urbandecor.UrbanSpeakerNodeMixin):
        // plays a Beachparty radio wired to it; billed only while it plays, like the radio.
        put("urban_decor", "speaker", Pool.LV, 10);
        // Immersive Vehicles (MTS Official Content Pack) — the AA Base Plate's
        // power terminal (com.cio.createinteroperable.mts). The Spotlight on it
        // is a searchlight arc lamp: 6 kW on the 120 V rail while the beam is
        // lit, plus a 5 % traverse-servo share while auto-rotating
        // (MeteredAppliance + ScalableAppliance). Far past a Tier 1/2 kit's
        // 120 V budget on purpose: a searchlight wants its own heavy supply.
        put("createinteroperable", "mts_aa_power_node", Pool.MV, MtsAaPowerNodeBlockEntity.BEAM_WATTS);
        // Immersive Vehicles pole blocks + Signal Controller — one IV block entity
        // type (mts:builder_base) behind every IV tile, made a node only for poles
        // and controllers by com.cio.createinteroperable.mixin.mts.IvTileNodeMixin.
        // Billed per instance: this 1 W base is scaled (ScalableAppliance) to the
        // pole's real lamp load — 100 W per street light, 25 W per traffic signal
        // (IvPoleLights) — and a bare pole or a controller bills nothing.
        put("mts", "builder_base", Pool.MV, 1.0);

        // WaterFrames displays — STOP-GAP integration, only meaningful when the
        // third-party `waterframes_refurbished_compat` jar is installed. That jar
        // makes WaterFrames' DisplayTile a Crayfish IElectricityNode (so it can
        // be wrench-linked to the DEB) but ships no load figures, so the board
        // never recognised or energised it. These rows are exactly that missing
        // table: rail + rated watts, keyed by WaterFrames' five BE type ids
        // (each display block registers its own type). Billed whenever linked
        // (a display has no "off" switch and isn't a MeteredAppliance from a
        // foreign jar). Gated on the compat jar so a future first-party
        // WaterFrames integration can't double-count; harmless dead rows
        // otherwise since nothing else makes those BEs nodes. Wattages are
        // alpha guesses anchored to the Crayfish television (8 W, 12 V).
        if (ModList.get() != null && ModList.get().isLoaded("waterframes_refurbished_compat")) {
            put("waterframes", "frame",     Pool.LV, 6);
            put("waterframes", "tv",        Pool.LV, 8);
            put("waterframes", "tv_box",    Pool.LV, 8);
            put("waterframes", "projector", Pool.LV, 10);
            put("waterframes", "big_tv",    Pool.LV, 12);
        }
    }

    private static void put(String beTypePath, Pool pool, double watts) {
        put(CRAYFISH, beTypePath, pool, watts);
    }

    private static void put(String namespace, String beTypePath, Pool pool, double watts) {
        SPECS.put(ResourceLocation.fromNamespaceAndPath(namespace, beTypePath), new Spec(pool, watts));
    }

    /** @return the appliance's rail + rated watts, or {@code null} if this BE is not a DEB-known appliance. */
    public static Spec lookup(BlockEntity be) {
        if (be == null) {
            return null;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
        return id == null ? null : SPECS.get(id);
    }

    /**
     * {@code spec}'s base watts, scaled by {@link ScalableAppliance#cio$loadScale()}
     * when {@code be} implements it (e.g. a Vista TV wall billing n&sup2; times
     * its per-tile rating). Every appliance that doesn't implement it bills the
     * flat {@code spec.watts()}, unchanged.
     */
    public static double effectiveWatts(BlockEntity be, Spec spec) {
        double scale = be instanceof ScalableAppliance scalable ? scalable.cio$loadScale() : 1.0;
        return spec.watts() * scale;
    }

    /**
     * Whether a linked appliance is actually drawing its rated load right now.
     *
     * <p>A {@link MeteredAppliance} reports its own live state (e.g. the
     * gramophone bills only while a disc plays). Otherwise: appliances with a
     * manual power switch — everything implementing Crayfish's
     * {@link IHomeControlDevice} (fridge, stove, microwave) — only
     * draw when switched on; everything else draws whenever it is linked. Keyed
     * on the manual switch ({@code isDeviceEnabled()}), never on
     * {@code isNodePowered()}: the DEB drives the latter, so reading it back
     * here would close a feedback loop.</p>
     */
    public static boolean isDrawingPower(BlockEntity be) {
        if (be instanceof MeteredAppliance metered) {
            return metered.cio$isConsuming();
        }
        return !(be instanceof IHomeControlDevice device) || device.isDeviceEnabled();
    }
}
