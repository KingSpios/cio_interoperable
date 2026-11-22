package com.cio.createinteroperable.streetlight;

import com.cio.createinteroperable.CIOValueBox;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.pole.UtilityPoleMounts;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import com.simibubi.create.foundation.gui.AllIcons;
import net.createmod.catnip.lang.LangNumberFormat;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.function.Supplier;

/**
 * The block-entity half every Streetlight shares, whichever grid feeds it:
 * the photocell mode slider, the switch decision the lamp reads, the light
 * projected below and the goggle readout. Each grid's block entity holds one
 * and forwards to it.
 *
 * <p><b>Photocell.</b> Uses the vanilla Daylight Detector's own sky reading
 * ({@code sky light - sky darken}); its inverted form is the "night light"
 * signal. {@link Mode#AUTO} closes the switch once that night signal reaches
 * {@link #NIGHT_THRESHOLD} &mdash; dusk under open sky, also a thunderstorm
 * (plain rain is not enough), and always under a roof, exactly where an
 * inverted Daylight Detector would also read high.</p>
 *
 * <p><b>Projection.</b> Every air block straight below becomes an invisible
 * {@link StreetlightLightBlock} carrying the lamp's light level, down to the first
 * real block ({@link #letsLightThrough}): plants, leaves, fences, walls and the
 * devices hung on a Utility Pole (save those on its transformer shelf) let it
 * past, the light going on in the air below them. Reach and
 * level both scale with the bulb's effectiveness: {@link #MAX_REACH} blocks at
 * light 15 from 115 V, half that (10 blocks, light 8) at the 98 V strike.</p>
 */
public final class StreetlightCore {
    public static final int MAX_REACH = 20;
    /** Inverted-Daylight-Detector signal at/above which AUTO turns on (and below which INVERTED does). */
    static final int NIGHT_THRESHOLD = 4;

    public enum Mode implements INamedIconOptions {
        AUTO(AllIcons.I_REFRESH),
        ALWAYS_ON(AllIcons.I_PLAY),
        INVERTED(AllIcons.I_FLIP),
        ALWAYS_OFF(AllIcons.I_STOP);

        private final AllIcons icon;

        Mode(AllIcons icon) {
            this.icon = icon;
        }

        @Override
        public AllIcons getIcon() {
            return icon;
        }

        @Override
        public String getTranslationKey() {
            return "createinteroperable.streetlight.mode." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private final SmartBlockEntity be;
    /** This grid's projected light block. */
    private final Supplier<? extends Block> lightBlock;
    private ScrollOptionBehaviour<Mode> mode;
    private boolean switchedOn;
    private int projectedLevel;
    private int projectedReach;
    private double voltage;
    private double power;
    /** Running off a Utility Pole's streetlighting pins rather than its own (synced: the renderer draws the feed arm). */
    private boolean poleFed;

    /** The block entity should tick lazily every 20 ticks (the photocell's poll). */
    public StreetlightCore(SmartBlockEntity be, Supplier<? extends Block> lightBlock) {
        this.be = be;
        this.lightBlock = lightBlock;
    }

    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        mode = new ScrollOptionBehaviour<>(Mode.class,
                Component.translatable("createinteroperable.streetlight.mode"), be,
                new CIOValueBox(Streetlight.PUCK_TOP, Direction.UP, 0.4f, Streetlight::orient));
        mode.withCallback(i -> updateSwitch());
        behaviours.add(mode);
    }

    /** Read by the lamp every tick. */
    public boolean isSwitchedOn() {
        return switchedOn;
    }

    public boolean isPoleFed() {
        return poleFed;
    }

    public void initialize() {
        updateSwitch();
    }

    public void lazyTick() {
        Level level = be.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        updateSwitch();
        project(projectedLevel, projectedReach);
        be.sendData();
    }

    private void updateSwitch() {
        Level level = be.getLevel();
        if (level == null || level.isClientSide || mode == null) {
            return;
        }
        switchedOn = switch (mode.get()) {
            case ALWAYS_ON -> true;
            case ALWAYS_OFF -> false;
            case AUTO -> nightSignal(level) >= NIGHT_THRESHOLD;
            case INVERTED -> nightSignal(level) < NIGHT_THRESHOLD;
        };
    }

    /** The inverted vanilla Daylight Detector's output at this block (0 at noon in the open, 15 in the dark). */
    private int nightSignal(Level level) {
        int daylight = level.getBrightness(LightLayer.SKY, be.getBlockPos()) - level.getSkyDarken();
        return 15 - Math.max(0, Math.min(15, daylight));
    }

    /**
     * After every solve: the bulb to show and how effective it is (0 when
     * dark, 0.5..1 when lit), and whether a Utility Pole fed it. Only touches the
     * world when something visible changed.
     */
    public void applyOutput(Streetlight.Bulb bulb, double effectiveness, double voltage, double power, boolean poleFed) {
        this.voltage = voltage;
        this.power = power;
        if (poleFed != this.poleFed) {
            this.poleFed = poleFed;
            be.sendData();
        }
        int light = bulb.lit() ? (int) Math.round(15 * effectiveness) : 0;
        int reach = bulb.lit() ? (int) Math.round(MAX_REACH * effectiveness) : 0;

        Level level = be.getLevel();
        BlockState state = be.getBlockState();
        if (state.getValue(Streetlight.BULB) != bulb || state.getValue(Streetlight.LIGHT) != light) {
            level.setBlock(be.getBlockPos(), state.setValue(Streetlight.BULB, bulb).setValue(Streetlight.LIGHT, light), Block.UPDATE_ALL);
        }
        if (light != projectedLevel || reach != projectedReach) {
            project(light, reach);
        }
    }

    /** Fills the air below with light blocks down to {@code reach}, and clears any of ours beyond it. */
    private void project(int light, int reach) {
        projectedLevel = light;
        projectedReach = reach;
        Level level = be.getLevel();
        for (int i = 1; i <= MAX_REACH; i++) {
            BlockPos pos = be.getBlockPos().below(i);
            if (!level.isLoaded(pos)) {
                return;
            }
            BlockState below = level.getBlockState(pos);
            boolean lit = light > 0 && i <= reach;
            if (below.getBlock() instanceof StreetlightLightBlock) {
                if (!lit) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                } else if (below.getValue(StreetlightLightBlock.LEVEL) != light) {
                    level.setBlock(pos, below.setValue(StreetlightLightBlock.LEVEL, light), Block.UPDATE_ALL);
                }
            } else if (below.isAir()) {
                if (lit) {
                    level.setBlock(pos, lightBlock.get().defaultBlockState().setValue(StreetlightLightBlock.LEVEL, light), Block.UPDATE_ALL);
                }
            } else if (!letsLightThrough(level, pos, below)) {
                return; // the ground: the light ends here
            }
        }
    }

    /**
     * Whether the projected light carries on past {@code state} (left as it is) to the air
     * below: anything that isn't a real block. Ends it: a block whose top or bottom face is
     * whole (ground, slabs, stairs, glass) and whatever stands on a Utility Pole's transformer
     * shelf. Lets it past: leaves, plants and grass, fences, walls, bars, and the devices hung
     * on a pole's other brackets (phones, Power Kits, fixtures, lights, circuit elements), whatever their shape.
     */
    public static boolean letsLightThrough(Level level, BlockPos pos, BlockState state) {
        if (state.is(UtilityPoleMounts.Kind.TRANSFORMER.tag)) {
            return false;
        }
        if (state.is(BlockTags.LEAVES) || state.is(UtilityPoleMounts.Kind.BLOCK.tag) || state.is(UtilityPoleMounts.Kind.FIXTURE.tag)
                || state.is(UtilityPoleMounts.Kind.FACTORY_LIGHT.tag) || state.is(UtilityPoleMounts.Kind.STREETLIGHT.tag)
                || state.is(UtilityPoleMounts.Kind.COMPONENT.tag)) {
            return true;
        }
        return !state.isFaceSturdy(level, pos, Direction.UP) && !state.isFaceSturdy(level, pos, Direction.DOWN);
    }

    /** Removes the column of light blocks under a streetlight that is going away. */
    public static void clearProjection(Level level, BlockPos lamp) {
        if (level.isClientSide) {
            return;
        }
        for (int i = 1; i <= MAX_REACH; i++) {
            BlockPos pos = lamp.below(i);
            if (!level.isLoaded(pos)) {
                return;
            }
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof StreetlightLightBlock) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            } else if (!state.isAir() && !letsLightThrough(level, pos, state)) {
                return;
            }
        }
    }

    public boolean addToGoggleTooltip(List<Component> tooltip) {
        Streetlight.Bulb bulb = be.getBlockState().getValue(Streetlight.BULB);
        Lang.translate("streetlight.goggles.title").forGoggles(tooltip);
        Lang.translate("streetlight.goggles.bulb." + bulb.getSerializedName())
                .style(bulb.lit() ? ChatFormatting.GOLD : ChatFormatting.GRAY)
                .forGoggles(tooltip, 1);
        if (poleFed) {
            Lang.translate("streetlight.goggles.pole_fed")
                    .style(ChatFormatting.GOLD)
                    .forGoggles(tooltip, 1);
        }
        Lang.translate("streetlight.goggles.mode")
                .add(Component.translatable(mode.get().getTranslationKey()))
                .style(ChatFormatting.GRAY)
                .forGoggles(tooltip, 1);
        Lang.translate("streetlight.goggles.voltage", LangNumberFormat.format(Math.round(voltage)))
                .style(voltage > Streetlight.MAX_VOLTAGE ? ChatFormatting.RED : ChatFormatting.AQUA)
                .forGoggles(tooltip, 1);
        Lang.translate("streetlight.goggles.power", LangNumberFormat.format(Math.round(power)))
                .style(ChatFormatting.AQUA)
                .forGoggles(tooltip, 1);
        return true;
    }

    /** The readout the client's goggles show. */
    public void write(CompoundTag tag, boolean clientPacket) {
        if (clientPacket) {
            tag.putDouble("Voltage", voltage);
            tag.putDouble("Power", power);
            tag.putBoolean("PoleFed", poleFed);
        }
    }

    public void read(CompoundTag tag, boolean clientPacket) {
        if (clientPacket) {
            voltage = tag.getDouble("Voltage");
            power = tag.getDouble("Power");
            poleFed = tag.getBoolean("PoleFed");
        }
    }
}
