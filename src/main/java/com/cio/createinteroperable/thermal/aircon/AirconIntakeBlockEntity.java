package com.cio.createinteroperable.thermal.aircon;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import com.cio.createinteroperable.thermal.ThermalTooltip;

/**
 * The AC Heating Inverter's block entity: no tank and no logic of its own. The line's lead motor counts it as a
 * heating element ({@link AirconMotorUnit}) and, when it ends the line, routes the line's port through its east face
 * ({@link AirconPortLink}).
 */
public class AirconIntakeBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
    private final AirconPortLink link = new AirconPortLink(this);

    public AirconIntakeBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public AirconPortLink link() {
        return link;
    }

    /** Its duct faces (model west and east); the line decides at call time whether one is a port. */
    @Nullable
    public IFluidHandler getFluidHandler(@Nullable Direction side) {
        BlockState state = getBlockState();
        if (side == null || !(state.getBlock() instanceof AirconIntakeBlock) || AirconLine.stacked(state)) {
            return null; // an upper stack layer has no pipe ports
        }
        Direction east = AirconMotorUnit.rotate(Direction.EAST, state.getValue(AirconIntakeBlock.FACING));
        return side == east || side == east.getOpposite() ? link.port(side) : null;
    }

    @Nullable
    private AirconMotorUnit lead() {
        BlockPos lead = link.leadPos();
        if (level == null || lead == null || !level.isLoaded(lead)) {
            return null;
        }
        return level.getBlockEntity(lead) instanceof AirconMotorBottomInfo info ? info.unit() : null;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean assembled = getBlockState().hasProperty(AirconIntakeBlock.ASSEMBLED) && getBlockState().getValue(AirconIntakeBlock.ASSEMBLED);
        AirconMotorUnit lead = assembled ? lead() : null;
        ThermalTooltip.title(tooltip, "aircon.valve.title");
        if (lead == null) {
            ThermalTooltip.problem(tooltip, "thermal.tip.valve.loose");
            return true;
        }
        ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermal.tip.part_of", lead.title().getString());
        if (lead.isDefrosting()) {
            ThermalTooltip.line(tooltip, ThermalTooltip.COLD, "thermal.tip.valve.defrost");
        } else if (lead.getAir() == AirconMotorUnit.Air.HEAT) {
            ThermalTooltip.line(tooltip, ThermalTooltip.WARM, "thermal.tip.valve.reversed");
        } else {
            ThermalTooltip.line(tooltip, ThermalTooltip.COLD, "thermal.tip.valve.normal");
        }
        if (isPlayerSneaking) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermal.tip.valve.explain");
        }
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        link.write(tag);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        link.read(tag);
    }
}
