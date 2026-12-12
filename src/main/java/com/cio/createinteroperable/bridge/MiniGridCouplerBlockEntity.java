package com.cio.createinteroperable.bridge;

import com.cio.createinteroperable.CIOGlyphs;
import com.cio.createinteroperable.CIOValueBox;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.powerkit.PowerKitGeometry;
import com.cio.createinteroperable.powerkit.PowerKitSwitch;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.utility.CreateLang;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.sim.node.ProvidedVoltageSourceCoupling;
import org.patryk3211.powergrid.utility.sound.SoundScapes;

import java.util.List;

/**
 * Functional half of {@link MiniGridCouplerBlock}. The bridge itself is the
 * {@link InteroperableDoubleCouplerBlockEntity}'s, line for line: the source side
 * senses, the sink side delivers, and the source presents the sink's load reflected
 * back ({@code V_sensed / I_delivered}). On top of that:
 *
 * <ul>
 *   <li><b>Flow slider</b> ({@code mode}) on the indicator pin: {@code CEE -> CPG} /
 *       <b>NEUTER</b> (the default) / {@code CPG -> CEE}. The indicator lever turns
 *       about the pin to +45&deg; (up) for CPG&rarr;CEE, -45&deg; (down) for
 *       CEE&rarr;CPG, level for neuter, at the Grid Coupler's 1.5&deg;/tick; transfer
 *       is cut until it settles.</li>
 *   <li><b>Flip switch</b> ({@link PowerKitSwitch#ENABLED}): off cuts transfer.</li>
 *   <li><b>Load gauge</b>: the needle shows the power crossing as a share of
 *       {@value #RATED_WATTS}&nbsp;W, swept like the Improvised Power Kit's.</li>
 *   <li><b>Overload</b>: from {@value #SMOKE_WATTS}&nbsp;W it warms up and smokes,
 *       thicker towards {@value #POP_WATTS}&nbsp;W; held over that for
 *       {@value #POP_GRACE_TICKS} ticks it pops ({@link MiniGridCouplerBlock#BURNT})
 *       and never transfers again.</li>
 * </ul>
 */
public class MiniGridCouplerBlockEntity extends ElectricBlockEntity implements IHaveGoggleInformation {

    /** Nameplate rating: the gauge's full scale. */
    public static final float RATED_WATTS = 10_000f;
    /** It starts to warm up and smoke from here. */
    public static final float SMOKE_WATTS = 10_500f;
    /** Held above this it pops. */
    public static final float POP_WATTS = 12_000f;
    /** Ticks above {@link #POP_WATTS} before it pops, so a one-tick co-simulation spike can't kill it. */
    public static final int POP_GRACE_TICKS = 10;

    /** Needle sweep at {@link #RATED_WATTS}, as the Improvised Power Kit's at its soft cap. */
    public static final float GAUGE_FULL_SCALE_DEGREES = 370f;

    private static final float SETTLE_EPS = 0.5f;
    private static final float REFLECT_SMOOTHING = 0.5f;

    public static final int MODE_CEE_TO_CPG = 0;
    public static final int MODE_NEUTER = 1;
    public static final int MODE_CPG_TO_CEE = 2;

    /** The three flow options; ordinals == MODE_*, popup column order as on the Grid Coupler. */
    public enum MiniFlowMode implements INamedIconOptions {
        CEE_TO_CPG(AllIcons.I_MTD_RIGHT, "coupler.mode.cee_cpg"),
        NEUTER(AllIcons.I_STOP, "coupler.mode.neuter"),
        CPG_TO_CEE(AllIcons.I_MTD_LEFT, "coupler.mode.cpg_cee");

        private final AllIcons icon;
        private final String key;

        MiniFlowMode(AllIcons icon, String key) {
            this.icon = icon;
            this.key = "createinteroperable." + key;
        }

        @Override
        public AllIcons getIcon() {
            return icon;
        }

        @Override
        public String getTranslationKey() {
            return key;
        }
    }

    private ProvidedVoltageSourceCoupling coupling;
    private InteroperableDevice ceeDevice;
    private ScrollValueBehaviour mode;

    /** Flow indicator angle (deg): +45 up = CPG->CEE, -45 down = CEE->CPG, 0 = neuter. */
    private float indicatorAngle = 0f;
    private float indicatorAnglePrev = 0f;
    /** Eased load fraction the needle shows (1 = {@link #RATED_WATTS}). Client-smoothed. */
    private float gauge = 0f;
    private float gaugePrev = 0f;

    private float lastTransferCurrent = 0f;
    private float lastTransferVoltage = 0f;
    /** Server: consecutive ticks above {@link #POP_WATTS}. */
    private int overloadTicks = 0;
    private float reflectedSourceResistance = InteroperableDevice.SENSE_RESISTANCE;

    public MiniGridCouplerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        mode = new FlowModeBehaviour(Lang.component("coupler.direction"), this, indicatorSlot());
        mode.value = MODE_NEUTER;
        behaviours.add(mode);
    }

    /** As the Grid Coupler's: keeps NEUTER on a fresh placement and snaps out-of-range NBT back to it. */
    private static class FlowModeBehaviour extends ScrollOptionBehaviour<MiniFlowMode> {
        FlowModeBehaviour(Component label, SmartBlockEntity be, ValueBoxTransform slot) {
            super(MiniFlowMode.class, label, be, slot);
        }

        @Override
        public void read(CompoundTag nbt, HolderLookup.Provider registries, boolean clientPacket) {
            int fallback = value;
            super.read(nbt, registries, clientPacket);
            if (!nbt.contains("ScrollValue")) {
                value = fallback;
            } else if (value < MODE_CEE_TO_CPG || value > MODE_CPG_TO_CEE) {
                value = MODE_NEUTER;
            }
        }
    }

    // --- value box: the west face of the indicator pin (x 3..5, y 6..8, z 1..3) ---

    private static final Vec3 SLOT_BASE = VecHelper.voxelSpace(2.9, 7.0, 2.0);

    /** Tiny pin, so it answers from any side; carried through the 6-way facing like the kits' boxes. */
    private static CIOValueBox indicatorSlot() {
        return new CIOValueBox(SLOT_BASE, Direction.WEST, 4 / 16f, PowerKitGeometry::orient).fromAnySide();
    }

    // --- state ----------------------------------------------------------

    private int getMode() {
        return mode == null ? MODE_NEUTER : mode.getValue();
    }

    private float targetAngle() {
        return switch (getMode()) {
            case MODE_CPG_TO_CEE -> 45f;
            case MODE_CEE_TO_CPG -> -45f;
            default -> 0f;
        };
    }

    private boolean settled() {
        return Math.abs(indicatorAngle - targetAngle()) <= SETTLE_EPS;
    }

    public boolean isBurnt() {
        return getBlockState().getValue(MiniGridCouplerBlock.BURNT);
    }

    public boolean isSwitchedOff() {
        return PowerKitSwitch.isOff(getBlockState());
    }

    private boolean transferEnabled() {
        return getMode() != MODE_NEUTER && settled() && !isSwitchedOff() && !isBurnt();
    }

    private boolean pgIsSource() {
        return getMode() == MODE_CPG_TO_CEE;
    }

    /** Watts crossing right now (synced). */
    public float getTransferWatts() {
        return lastTransferVoltage * lastTransferCurrent;
    }

    private static float approach(float cur, float target, float step) {
        if (cur < target) return Math.min(cur + step, target);
        if (cur > target) return Math.max(cur - step, target);
        return target;
    }

    @Override
    public void tick() {
        super.tick();
        indicatorAnglePrev = indicatorAngle;
        indicatorAngle = approach(indicatorAngle, targetAngle(), InteroperableCouplerBlockEntity.STEP_DEG_PER_TICK);
        gaugePrev = gauge;
        gauge += (getTransferWatts() / RATED_WATTS - gauge) * 0.15f;
    }

    @Override
    public void buildCircuit(CircuitBuilder builder) {
        builder.setTerminalCount(2);
        coupling = builder.addInternalNode(ProvidedVoltageSourceCoupling.class,
                builder.terminalNode(0), builder.terminalNode(1), InteroperableDevice.SENSE_RESISTANCE);
        coupling.setVoltageProvider(() ->
                transferEnabled() && !pgIsSource() && ceeDevice != null ? ceeDevice.getLastVoltage() : 0.0);
        // Same safety as the Grid Coupler: no CEE device yet -> the safe SENSE branch.
        coupling.setResistanceProvider(() ->
                !transferEnabled() || ceeDevice == null ? InteroperableDevice.SENSE_RESISTANCE
                        : pgIsSource() ? reflectedSourceResistance
                        : InteroperableDevice.DELIVERY_RESISTANCE);
    }

    @Override
    public void electricalTick() {
        super.electricalTick();
        if (!(level instanceof ServerLevel serverLevel) || coupling == null)
            return;

        if (ceeDevice == null || !ceeDevice.isValid())
            ceeDevice = DevicesSavedData.load(serverLevel).getDevice(worldPosition, InteroperableDevice.class);
        if (ceeDevice == null)
            return;

        boolean enabled = transferEnabled();
        boolean pgSource = pgIsSource();
        ceeDevice.setPgIsSource(pgSource);
        ceeDevice.setTransferEnabled(enabled);

        double pgVolts = coupling.getPositive().getVoltage() - coupling.getNegative().getVoltage();
        if (enabled && pgSource)
            ceeDevice.setPowerGridVoltage(pgVolts);

        // Reflected impedance, exactly as InteroperableDoubleCouplerBlockEntity#electricalTick.
        float target = InteroperableDevice.SENSE_RESISTANCE;
        if (enabled) {
            double vSensed = pgSource ? Math.abs(pgVolts) : Math.abs(ceeDevice.getLastVoltage());
            double iSink = pgSource ? ceeDevice.getLastCurrent() : Math.abs(coupling.getCurrent());
            if (iSink > 1.0e-4) {
                double r = vSensed / iSink;
                target = (float) Math.max(InteroperableDevice.DELIVERY_RESISTANCE,
                        Math.min(InteroperableDevice.SENSE_RESISTANCE, r));
            }
        }
        reflectedSourceResistance += (target - reflectedSourceResistance) * REFLECT_SMOOTHING;
        ceeDevice.setSourceResistance(reflectedSourceResistance);

        lastTransferCurrent = !enabled ? 0f
                : pgSource ? (float) ceeDevice.getLastCurrent()
                : (float) Math.abs(coupling.getCurrent());
        lastTransferVoltage = !enabled ? 0f
                : pgSource ? (float) Math.abs(pgVolts)
                : (float) Math.abs(ceeDevice.getLastVoltage());

        overloadTicks = getTransferWatts() > POP_WATTS ? overloadTicks + 1 : 0;
        if (overloadTicks >= POP_GRACE_TICKS) {
            pop(serverLevel);
            return;
        }
        if ((level.getGameTime() & 3) == 0)
            notifyUpdate();
    }

    /** Overloaded too long: a bang, a burst of smoke, and the burnt look for good. */
    private void pop(ServerLevel server) {
        overloadTicks = 0;
        lastTransferCurrent = 0f;
        lastTransferVoltage = 0f;
        ceeDevice.setTransferEnabled(false);
        server.setBlock(worldPosition, getBlockState().setValue(MiniGridCouplerBlock.BURNT, true), Block.UPDATE_ALL);
        Vec3 c = Vec3.atCenterOf(worldPosition);
        server.playSound(null, worldPosition, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.6f, 1.8f);
        server.playSound(null, worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 0.8f);
        server.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        server.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 16, 0.2, 0.2, 0.2, 0.03);
        server.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 12, 0.25, 0.25, 0.25, 0.4);
        notifyUpdate();
    }

    /**
     * Client: the Grid Coupler's hum while power crosses; from {@link #SMOKE_WATTS} smoke
     * that thickens towards {@link #POP_WATTS} (large smoke past it), puffing up out of the
     * body.
     */
    @Override
    public void tickAudio() {
        if (level == null || !level.isClientSide || isBurnt()) {
            return;
        }
        if (lastTransferCurrent > 0.001f)
            SoundScapes.play(SoundScapes.AmbienceGroup.HUM, worldPosition, 1f, lastTransferCurrent / 20f);

        float watts = getTransferWatts();
        if (watts < SMOKE_WATTS) {
            return;
        }
        float heat = Mth.clamp((watts - SMOKE_WATTS) / (POP_WATTS - SMOKE_WATTS), 0f, 1f);
        boolean critical = watts > POP_WATTS;
        RandomSource rand = level.random;
        int puffs = critical ? 2 + rand.nextInt(3) : (rand.nextFloat() < 0.15f + 0.85f * heat ? 1 : 0);
        for (int p = 0; p < puffs; p++) {
            double x = worldPosition.getX() + 0.35 + rand.nextDouble() * 0.30;
            double y = worldPosition.getY() + 0.55 + rand.nextDouble() * 0.30;
            double z = worldPosition.getZ() + 0.35 + rand.nextDouble() * 0.30;
            level.addParticle(critical || heat > 0.6f ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                    x, y, z, (rand.nextDouble() - 0.5) * 0.01, 0.02 + 0.04 * heat, (rand.nextDouble() - 0.5) * 0.01);
        }
    }

    // --- renderer hooks ---

    public float getIndicatorAngle(float partialTicks) {
        return Mth.lerp(partialTicks, indicatorAnglePrev, indicatorAngle);
    }

    /** Load gauge needle, 0 (up) to {@link #GAUGE_FULL_SCALE_DEGREES} at rated power; clamped at twice that. */
    public float getGaugeDegrees(float partialTicks) {
        return Mth.clamp(Mth.lerp(partialTicks, gaugePrev, gauge), 0f, 2f) * GAUGE_FULL_SCALE_DEGREES;
    }

    // --- NBT ---

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        lastTransferCurrent = tag.getFloat("LastTransferCurrent");
        lastTransferVoltage = tag.getFloat("LastTransferVoltage");
        // reflectedSourceResistance is never restored, as on the Grid Coupler.
        if (tag.contains("IndicatorAngle")) {
            indicatorAngle = tag.getFloat("IndicatorAngle");
            if (!clientPacket) {
                indicatorAnglePrev = indicatorAngle;
            }
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putFloat("LastTransferCurrent", lastTransferCurrent);
        tag.putFloat("LastTransferVoltage", lastTransferVoltage);
        tag.putFloat("IndicatorAngle", indicatorAngle);
    }

    // --- goggles ---

    private static String num(float v) {
        return Float.toString(Math.round(v * 100f) / 100f);
    }

    private static String modeLabel(int m) {
        return switch (m) {
            case MODE_NEUTER -> CIOGlyphs.off("mini_coupler.mode_neuter");
            case MODE_CEE_TO_CPG -> CIOGlyphs.ceeToCpg();
            default -> CIOGlyphs.cpgToCee();
        };
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        CreateLang.builder()
                .add(getBlockState().getBlock().getName().withStyle(ChatFormatting.WHITE))
                .forGoggles(tooltip);

        int m = getMode();
        CreateLang.builder()
                .add(Lang.component("goggle.coupler.flow",
                        Component.literal(modeLabel(m)).withStyle(ChatFormatting.AQUA)))
                .style(ChatFormatting.GRAY)
                .forGoggles(tooltip, 1);

        float watts = getTransferWatts();
        String status = isBurnt() ? "goggle.mini_coupler.status.burnt"
                : isSwitchedOff() ? "goggle.mini_coupler.status.switched_off"
                : m == MODE_NEUTER ? "goggle.mini_coupler.status.neuter"
                : !settled() ? "goggle.coupler.status.reversing"
                : watts >= SMOKE_WATTS ? "goggle.mini_coupler.status.hot"
                : lastTransferCurrent > 0.001f ? "goggle.coupler.status.transferring"
                : "goggle.coupler.status.idle";
        ChatFormatting statusColor = isBurnt() || watts >= SMOKE_WATTS ? ChatFormatting.RED : ChatFormatting.GRAY;
        CreateLang.builder()
                .add(Lang.component(status).withStyle(statusColor, ChatFormatting.ITALIC))
                .forGoggles(tooltip, 1);

        if (!isBurnt() && lastTransferCurrent > 0.001f) {
            CreateLang.builder()
                    .add(Lang.component("goggle.coupler.readout",
                            num(lastTransferVoltage), num(lastTransferCurrent), num(watts)))
                    .style(ChatFormatting.GRAY)
                    .forGoggles(tooltip, 1);
        }
        if (!isBurnt()) {
            CreateLang.builder()
                    .add(Lang.component("goggle.mini_coupler.load", Math.round(watts), Math.round(RATED_WATTS),
                            Math.round(watts / RATED_WATTS * 100f)))
                    .style(watts >= SMOKE_WATTS ? ChatFormatting.RED : ChatFormatting.GRAY)
                    .forGoggles(tooltip, 1);
        }
        return true;
    }
}
