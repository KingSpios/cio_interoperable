package com.cio.createinteroperable.cee;

import com.cio.createinteroperable.compat.CeeCanon;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.cee.display.CeeTransformerVoltages;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.google.common.collect.ImmutableList;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.createmod.catnip.lang.LangNumberFormat;
import net.createmod.catnip.math.VecHelper;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import com.cio.createinteroperable.cee.client.CeeTriPhaseTransformerClient;

/**
 * Three-Phase Pole Transformer block entity: CEE's "Primary to Secondary Ratio" slider (the
 * Compact Transformer's copy of CEE's table, here meaning line-to-line in : line-to-line out),
 * reachable from both side fins; the goggle readout (RMS volts, line-to-line and to neutral);
 * the hum.
 */
public class CeeTriPhaseTransformerBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation, CeeTransformerVoltages {
    protected ScrollValueBehaviour ratio;
    protected double power;
    protected double lastSentPower = -1.0;
    protected final double[] lineIn = new double[3];
    protected final double[] phaseOut = new double[3];
    protected final double[] lineOut = new double[3];
    protected float temp;
    private int syncTimer;
    /** Client-only hum handle, typed loosely so this common class never names a client class; see {@link CeeTriPhaseTransformerClient}. */
    public Object soundInstance;

    /** The 20 kV rating and what happens past it. */
    private final TransformerOvervoltage overvoltage = new TransformerOvervoltage();

    public CeeTriPhaseTransformerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        setLazyTickRate(20);
    }

    /** Called by {@link CeeTriPhaseTransformerDevice#postTick} with this tick's solved values. */
    void setReadings(double power, double[] lineIn, double[] phaseOut, double[] lineOut, float temp) {
        this.power = power;
        System.arraycopy(lineIn, 0, this.lineIn, 0, 3);
        System.arraycopy(phaseOut, 0, this.phaseOut, 0, 3);
        System.arraycopy(lineOut, 0, this.lineOut, 0, 3);
        this.temp = temp;
    }

    /** The block's rating, W. */
    double maxPower() {
        return getBlockState().getBlock() instanceof CeeTriPhaseTransformerBlock block
                ? block.size().maxPower : CeeTriPhaseTransformerBlock.Size.COMPACT.maxPower;
    }

    public double getPower() {
        return power;
    }

    int getRatioIndex() {
        return ratio.value;
    }

    private static double mean(double[] values) {
        return (values[0] + values[1] + values[2]) / 3.0;
    }

    /** Mean line-to-line voltage on the primary (top pins). */
    public double primaryLineVolts() {
        return mean(lineIn);
    }

    /** Mean line-to-neutral voltage on the secondary. */
    public double secondaryPhaseVolts() {
        return mean(phaseOut);
    }

    /** Mean line-to-line voltage on the secondary. */
    public double secondaryLineVolts() {
        return mean(lineOut);
    }

    @Override
    public double cio$primaryVoltage() {
        return primaryLineVolts();
    }

    @Override
    public double cio$secondaryVoltage() {
        return secondaryLineVolts();
    }

    @Override
    public double cio$power() {
        return power;
    }

    private static String volts(double v) {
        return LangNumberFormat.format(Math.round(Math.abs(v)));
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        Lang.translate("tri_transformer.goggles.title").forGoggles(tooltip);
        CeeCanon.addGoggleWarning(tooltip);

        Lang.translate("tri_transformer.goggles.primary").style(ChatFormatting.GRAY).forGoggles(tooltip);
        Lang.translate("tri_transformer.goggles.line", volts(primaryLineVolts()))
                .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);

        Lang.translate("tri_transformer.goggles.secondary").style(ChatFormatting.GRAY).forGoggles(tooltip);
        Lang.translate("tri_transformer.goggles.phase_line", volts(secondaryPhaseVolts()), volts(secondaryLineVolts()))
                .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
        if (isPlayerSneaking) {
            for (int k = 0; k < 3; k++) {
                Lang.translate("tri_transformer.goggles.phase_row", k + 1, volts(phaseOut[k]), volts(lineOut[k]))
                        .style(ChatFormatting.DARK_AQUA).forGoggles(tooltip, 2);
            }
        }

        Lang.translate("tri_transformer.goggles.power").style(ChatFormatting.GRAY).forGoggles(tooltip);
        Lang.translate("tri_transformer.goggles.watts", LangNumberFormat.format(Math.round(power)),
                        LangNumberFormat.format(Math.round(maxPower())))
                .style(ChatFormatting.AQUA).forGoggles(tooltip, 1);
        if (temp >= 62000.0F) {
            Lang.translate("tri_transformer.goggles.overheating").style(ChatFormatting.RED).forGoggles(tooltip, 1);
        }
        if (TransformerOvervoltage.isOver(Math.max(primaryLineVolts(), secondaryLineVolts()))) {
            Lang.translate("transformer.goggles.overvoltage").style(ChatFormatting.RED).forGoggles(tooltip, 1);
        }
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (level instanceof net.minecraft.server.level.ServerLevel server
                && overvoltage.tick(server, worldPosition, Math.max(primaryLineVolts(), secondaryLineVolts()))) {
            return;
        }
        if (!level.isClientSide) {
            // Voltages change without the power changing (no load), so resync every 10 ticks too.
            if (Math.abs(lastSentPower - power) > 100.0 || ++syncTimer >= 10) {
                syncTimer = 0;
                lastSentPower = power;
                sendData();
            }
        } else {
            CatnipServices.PLATFORM.executeOnClientOnly(() -> () -> CeeTriPhaseTransformerClient.tickAudio(this));
        }
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        ratio = new ScrollValueBehaviour(Component.translatable("electroenergetics.transformer.ratio"), this, new ValueBox()) {
            @Override
            public ValueSettingsBoard createBoard(Player player, BlockHitResult hitResult) {
                return new ValueSettingsBoard(label, max, CeeCompactTransformerBlockEntity.RATIOS.length / 11,
                        ImmutableList.of(Component.translatable("electroenergetics.transformer.ratio_symbol")),
                        new ValueSettingsFormatter(valueSettings -> Component.literal(
                                CeeCompactTransformerBlockEntity.indexToRatioString(valueSettings.value()))));
            }
        };
        ratio.between(0, CeeCompactTransformerBlockEntity.RATIOS.length * 2);
        ratio.value = CeeCompactTransformerBlockEntity.RATIOS.length;
        ratio.withFormatter(CeeCompactTransformerBlockEntity::indexToRatioString);
        ratio.withCallback(i -> updateRatio());
        behaviours.add(ratio);
    }

    static double indexToRatio(int i) {
        return CeeCompactTransformerBlockEntity.indexToRatio(i);
    }

    private void updateRatio() {
        if (level instanceof ServerLevel sl) {
            CeeTriPhaseTransformerDevice device = DevicesSavedData.load(sl).getDevice(worldPosition, CeeTriPhaseTransformerDevice.class);
            if (device != null) {
                device.ratio = indexToRatio(ratio.value);
            }
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (clientPacket) {
            tag.putDouble("Power", power);
            tag.putFloat("Temp", temp);
            for (int k = 0; k < 3; k++) {
                tag.putDouble("In" + k, lineIn[k]);
                tag.putDouble("Out" + k, phaseOut[k]);
                tag.putDouble("Line" + k, lineOut[k]);
            }
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (clientPacket) {
            power = tag.getDouble("Power");
            temp = tag.getFloat("Temp");
            for (int k = 0; k < 3; k++) {
                lineIn[k] = tag.getDouble("In" + k);
                phaseOut[k] = tag.getDouble("Out" + k);
                lineOut[k] = tag.getDouble("Line" + k);
            }
        }
    }

    /**
     * The slider sits on both side fins (the faces across the pole axis), as CEE's Transformer
     * puts it on its side fins. The fins reach 0.75 px past the block, so the box stands just
     * outside the face, centred on the fins' 0..12 height.
     */
    static class ValueBox extends ValueBoxTransform.Sided {
        @Override
        protected Vec3 getSouthLocation() {
            return VecHelper.voxelSpace(8.0, 6.0, 16.9);
        }

        /**
         * On the CEE case the fins are higher (y 2..14) and toward the back (z 10.8..14.8 in the model,
         * front north): the box moves 4.8 px back and 2 px up from the tank models' spot.
         */
        @Override
        public Vec3 getLocalOffset(net.minecraft.world.level.LevelAccessor level, net.minecraft.core.BlockPos pos, BlockState state) {
            Vec3 at = super.getLocalOffset(level, pos, state);
            if (state.getBlock() instanceof CeeTriPhaseTransformerBlock block && block.size().backToPole()) {
                Direction back = state.getValue(CeeTriPhaseTransformerBlock.FACING).getOpposite();
                at = at.add(back.getStepX() * 4.8 / 16, 2.0 / 16, back.getStepZ() * 4.8 / 16);
            }
            return at;
        }

        @Override
        protected boolean isSideActive(BlockState state, Direction direction) {
            return direction.getAxis().isHorizontal()
                    && direction.getAxis() != state.getValue(CeeTriPhaseTransformerBlock.FACING).getAxis();
        }
    }
}
