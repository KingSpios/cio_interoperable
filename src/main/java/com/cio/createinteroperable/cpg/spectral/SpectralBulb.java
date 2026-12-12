package com.cio.createinteroperable.cpg.spectral;

import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.client.CIOClientUtil;
import com.cio.createinteroperable.Lang;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import java.util.List;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;
import org.patryk3211.powergrid.electricity.light.bulb.IFixtureEntity;
import org.patryk3211.powergrid.electricity.light.bulb.ILightBulb;
import org.patryk3211.powergrid.electricity.light.bulb.LightBulb;
import org.patryk3211.powergrid.electricity.light.bulb.LightBulbState;

/**
 * A spectral bulb, UV or IR ({@link SpectralKind}): a Power Grid light bulb
 * (fits every PG fixture that takes one) with the Growth Lamp's electrical
 * stats &mdash; 240 V, 120 W, 120 &Omega; cold, same thermal mass &mdash; that
 * gives almost no light (see {@link SpectralBulbWard#lightEmission}) but wards
 * off hostile mobs; what it does is in {@link SpectralBulbEffects}.
 *
 * <p>PG sets a bulb's numbers through Registrate builder transforms, which
 * need Registrate on the compile classpath; the protected fields are set here
 * directly instead, to the values {@code LightBulb.setProperties(120, 240, 120,
 * 0.01)} produces for the Growth Lamp. The fixture models come from
 * {@link SpectralBulbRenderer#init} on the client.</p>
 */
public class SpectralBulb extends LightBulb {
    private static final float RATED_POWER = 120f;
    private static final float RATED_VOLTAGE = 240f;

    private final SpectralKind kind;
    /** The translucent glass drawn tinted over the lit bulb (client only, set by {@link SpectralBulbRenderer}). */
    @Nullable
    private PartialModel glass;

    public SpectralBulb(SpectralKind kind, Item.Properties properties) {
        super(properties);
        this.kind = kind;
        R_min = 120f;
        R_max = RATED_VOLTAGE * RATED_VOLTAGE / RATED_POWER;
        T_max = 1450f;
        thermalProperties = new ILightBulb.Properties(RATED_POWER / 1428f, 0.01f, 1850f);
        power = RATED_POWER;
        voltage = RATED_VOLTAGE;
    }

    public SpectralKind kind() {
        return kind;
    }

    /** Client: the fixture models for each bulb state, and the glass the lit bulb is tinted through. */
    public void setModels(Function<LightBulb.State, PartialModel> models, PartialModel glass) {
        this.modelSupplier = () -> models;
        this.glass = glass;
    }

    @Override
    public <F extends SmartBlockEntity & IFixtureEntity> LightBulbState createState(F fixture) {
        return new State(this, fixture);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.summary(tooltip, kind == SpectralKind.UV ? Lang.component("uv_bulb.tooltip") : Lang.component("ir_bulb.tooltip"));
        switch (kind) {
            case UV -> CIOTooltips.details(tooltip, Lang.component("uv_bulb.tooltip.spawns"), Lang.component("uv_bulb.tooltip.hurts"),
                    Lang.component("uv_bulb.tooltip.burns"), Lang.component("uv_bulb.tooltip.factory_light"));
            case IR -> CIOTooltips.details(tooltip, Lang.component("ir_bulb.tooltip.spawns"), Lang.component("ir_bulb.tooltip.glows"),
                    Lang.component("ir_bulb.tooltip.factory_light"));
        }
    }

    /**
     * A spectral bulb in a fixture. While lit it reports itself dyed (purple /
     * red), so PG's own fixture renderer tints the glass and glow with no
     * renderer change; players still can't dye it ({@link #canBeDyed()} stays
     * false).
     */
    public static class State extends LightBulb.SimpleState {
        final SpectralBulbEffects effects = new SpectralBulbEffects();

        <F extends SmartBlockEntity & IFixtureEntity> State(SpectralBulb bulb, F fixture) {
            super(bulb, fixture, bulb.modelSupplier, null);
        }

        public SpectralKind kind() {
            return ((SpectralBulb) item).kind;
        }

        public boolean lit() {
            return !burned && getPowerLevel() > 0;
        }

        @Override
        public DyeColor getColor() {
            return lit() ? kind().dye : null;
        }

        @Override
        public PartialModel getDyedBulb() {
            return ((SpectralBulb) item).glass;
        }

        @Override
        protected void specialEffects(BlockPos origin, @Nullable Direction facing) {
            effects.tick(this, fixtureBE);
        }
    }
}
