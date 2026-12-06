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
 * <p><b>Photocell.</b> No local light reading: {@link Mode#AUTO} follows the world's
 * {@link NightClock} (evening, night, thunder, a sky-less dimension), each lamp
 * a few ticks apart. A lamp under a roof follows the same clock as one in the open.</p>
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
    /** Set when the ground under the lamp changed; the next lazy tick re-projects. */
    private boolean reprojectPending;
    /** True while this lamp is placing or clearing its own light blocks. */
    private boolean projecting;
    /** The goggle numbers last sent to clients. */
    private long sentVoltage = Long.MIN_VALUE;
    private long sentPower = Long.MIN_VALUE;

    /** The block entity should tick lazily every 20 ticks (reads the shared {@link NightClock}, sends changed goggle numbers). */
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
        if (reprojectPending) {
            reprojectPending = false;
            project(projectedLevel, projectedReach);
        }
        // The goggle readout is the only thing the client gets: resend it when the shown numbers move.
        long shownVoltage = Math.round(voltage);
        long shownPower = Math.round(power);
        if (shownVoltage != sentVoltage || shownPower != sentPower) {
            sentVoltage = shownVoltage;
            sentPower = shownPower;
            be.sendData();
        }
    }

    private void updateSwitch() {
        Level level = be.getLevel();
        if (level == null || level.isClientSide || mode == null) {
            return;
        }
        switchedOn = switch (mode.get()) {
            case ALWAYS_ON -> true;
            case ALWAYS_OFF -> false;
            case AUTO -> NightClock.dark(level, be.getBlockPos());
            case INVERTED -> !NightClock.dark(level, be.getBlockPos());
        };
    }

    /**
     * Something under the lamp changed (a light block was replaced, a neighbour of the column
     * changed): re-project at the next {@link #lazyTick}. Calls made while this lamp is itself
     * placing or clearing light blocks are its own echo and are ignored.
     */
    public void requestReproject() {
        if (!projecting) {
            reprojectPending = true;
        }
    }

    /** Asks the Streetlight at {@code lamp} (either grid), if there is one, to re-project. */
    public static void requestReproject(Level level, BlockPos lamp) {
        if (!level.isClientSide && level.getBlockEntity(lamp) instanceof ProjectingLamp projecting) {
            projecting.requestReproject();
        }
    }

    /** From a Streetlight block's neighbour update: a change directly under the lamp. */
    public static void onNeighborChanged(Level level, BlockPos lamp, BlockPos from) {
        if (from.getY() < lamp.getY()) {
            requestReproject(level, lamp);
        }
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
        projecting = true;
        try {
            projectColumn(light, reach);
        } finally {
            projecting = false;
        }
    }

    private void projectColumn(int light, int reach) {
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
