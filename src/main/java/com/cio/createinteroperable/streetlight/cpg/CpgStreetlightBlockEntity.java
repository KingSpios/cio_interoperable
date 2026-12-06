package com.cio.createinteroperable.streetlight.cpg;

import com.cio.createinteroperable.modules.PowerGridModule;
import com.cio.createinteroperable.pole.PoleLighting;
import com.cio.createinteroperable.streetlight.PoleFed;
import com.cio.createinteroperable.streetlight.ProjectingLamp;
import com.cio.createinteroperable.streetlight.Streetlight;
import com.cio.createinteroperable.streetlight.StreetlightCore;
import com.cio.createinteroperable.streetlight.StreetlightLamp;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.base.IElectricEntity;
import org.patryk3211.powergrid.electricity.sim.SwitchedWire;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;

import java.util.List;

/**
 * The Power Grid Streetlight's block entity: the shared {@link StreetlightCore}
 * (photocell, projected light, goggles) and {@link StreetlightLamp}, the lamp a
 * {@link Streetlight#LAMP_RESISTANCE} load between the two pin terminals,
 * switched in while energised. Each tick it reads the voltage across the pins
 * (Power Grid's last solve) and runs the lamp on it, the way the CEE device
 * does after each CEE solve. A bulb burning out cracks like breaking glass,
 * with a puff of smoke. Hung on a Utility Pole whose BASE's streetlighting
 * pins are live ({@link PoleLighting}), the lamp runs on that voltage instead,
 * its load on the pole's grid, and its own load stays switched out.
 */
public class CpgStreetlightBlockEntity extends ElectricBlockEntity implements IHaveGoggleInformation, PoleFed, ProjectingLamp {
    /**
     * Made on first use, without initialisers: {@code addBehaviours} and
     * {@code buildCircuit} run inside the superclass constructor, before field
     * initialisers would, and they'd overwrite what those set.
     */
    private StreetlightCore core;
    private StreetlightLamp lamp;
    private IElectricNode left, right;
    private SwitchedWire load;

    public CpgStreetlightBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        setLazyTickRate(20);
    }

    private StreetlightCore core() {
        if (core == null) {
            core = new StreetlightCore(this, PowerGridModule.CPG_STREETLIGHT_LIGHT);
        }
        return core;
    }

    private StreetlightLamp lamp() {
        if (lamp == null) {
            lamp = new StreetlightLamp();
        }
        return lamp;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        core().addBehaviours(behaviours);
    }

    @Override
    public void buildCircuit(IElectricEntity.CircuitBuilder builder) {
        builder.setTerminalCount(2);
        left = builder.terminalNode(0);
        right = builder.terminalNode(1);
        load = builder.connectSwitch((float) Streetlight.LAMP_RESISTANCE, left, right, lamp().energised());
    }

    @Override
    public boolean isNoisy() {
        return false;
    }

    @Override
    public void electricalTick() {
        super.electricalTick();
        if (!(level instanceof ServerLevel server) || left == null || right == null) {
            return;
        }
        StreetlightLamp lamp = lamp();
        lamp.setSwitchedOn(core().isSwitchedOn());
        BlockPos base = PoleLighting.baseFor(server, worldPosition, getBlockState().getValue(Streetlight.FACING));
        double feed = PoleLighting.feedVolts(server, base);
        boolean poleFed = base != null && PoleLighting.live(feed);
        if (poleFed && lamp.energised()) {
            PoleLighting.demand(server, base, worldPosition);
        }
        double voltage = poleFed ? feed : Math.abs(left.getVoltage() - right.getVoltage());
        if (!Double.isFinite(voltage)) {
            voltage = 0;
        }
        double power = lamp.power(voltage);
        if (lamp.update(voltage)) {
            burnOutEffects(server);
            setChanged();
        }
        if (load != null) {
            load.setState(lamp.energised() && !poleFed);
        }
        core().applyOutput(lamp.bulb(), lamp.effectiveness(voltage), voltage, lamp.broken() ? 0.0 : power, poleFed);
    }

    @Override
    public void requestReproject() {
        core().requestReproject();
    }

    @Override
    public boolean isPoleFed() {
        return core().isPoleFed();
    }

    /** A fresh bulb (see {@link CpgStreetlightBlock#useItemOn}): back to dark, re-strikes normally. */
    void repair() {
        lamp().repair();
        setChanged();
    }

    private void burnOutEffects(ServerLevel server) {
        Vec3 at = Streetlight.orient(getBlockState(), Streetlight.BULB_CENTER).add(Vec3.atLowerCornerOf(worldPosition));
        server.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.8F, 1.3F);
        server.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 12, 0.1, 0.05, 0.1, 0.2);
        server.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 4, 0.08, 0.04, 0.08, 0.01);
    }

    @Override
    public void initialize() {
        super.initialize();
        core().initialize();
    }

    @Override
    public void lazyTick() {
        super.lazyTick();
        core().lazyTick();
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        return core().addToGoggleTooltip(tooltip);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        lamp().write(tag);
        core().write(tag, clientPacket);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (!clientPacket) {
            lamp().read(tag);
        }
        core().read(tag, clientPacket);
    }
}
