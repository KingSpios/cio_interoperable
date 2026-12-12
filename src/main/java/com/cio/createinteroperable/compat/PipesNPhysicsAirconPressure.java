package com.cio.createinteroperable.compat;

import com.cio.createinteroperable.thermal.aircon.AirconIntakeBlockEntity;
import com.cio.createinteroperable.thermal.aircon.AirconMotorBottomInfo;
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;
import com.cio.createinteroperable.thermal.aircon.AirconPortLink;
import com.cio.createinteroperable.thermal.aircon.AirconVenterBlockEntity;
import com.cio.createinteroperable.CIOConfig;
import de.devin.pipesnphysics.PipesNPhysicsConfig;
import de.devin.pipesnphysics.engine.boundary.BoundaryColumn;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * What the Aircon Motor tells Pipes n Physics' solver so that it behaves as its own pump.
 * <p>
 * Pipes n Physics only knows pumps as inline pipe blocks, and its only pressure source is a
 * pump's head between its two flanks. The motor is a tank-style machine with two separate ports
 * (cold_air out, hot_air in), so it cannot be declared a pump: the engine would carry the hot air
 * straight through to the cold line. Instead, {@code mixin.pnpengine.FluidPassAirconMixin} adds
 * the motor's head to the branches touching those two ports, using the pump scale PnP already
 * uses (RPM * {@code pumpHeadPerRpm}): the cold port pushes out, the hot port pulls in.
 * <p>
 * Called only from mixins that are gated on Pipes n Physics being present, so this class never
 * loads without it.
 */
public final class PipesNPhysicsAirconPressure {
    private PipesNPhysicsAirconPressure() {
    }

    /**
     * Signed head this column adds to the branch leaving it: positive pushes fluid out of the
     * column (the line's supply port), negative pulls fluid into it (its return port), 0 for
     * anything else. Any block of an HVAC line may be a port: a motor, lead or follower, or the
     * Heating Inverter ending the line; {@code AirconPortLink} says which face is which.
     */
    public static double signedHead(Level level, BoundaryColumn column) {
        Direction face = column.accessFace();
        if (face == null || !column.isFiniteReservoir()) {
            return 0;
        }
        double rpm = CIOConfig.AIRCON_PUMP_RPM.get();
        if (rpm <= 0) {
            return 0;
        }
        BlockEntity be = level.getBlockEntity(column.accessPos());
        AirconPortLink link = be instanceof AirconMotorBottomInfo motor ? motor.unit().link()
                : be instanceof AirconIntakeBlockEntity inverter ? inverter.link() : null;
        if (link == null) {
            return 0;
        }
        int sign = link.portSign(face);
        AirconMotorUnit lead = link.lead();
        if (sign == 0 || lead == null || lead.getCondition() == AirconMotorUnit.Condition.PIPES_JOINED) {
            return 0;
        }
        if (sign > 0 && lead.isPurging()) {
            sign = -1; // purging, the supply port drains its pipes instead of pushing
        }
        double drive = lead.getSmoothedPerformance();
        return drive <= 0.01 ? 0 : sign * rpm * drive * PipesNPhysicsConfig.PUMP_HEAD_PER_RPM.get();
    }

    /**
     * Whether a port on this block is a machine port that should give at any fill level: the motor,
     * the inverters and the venters are plumbed connections, and their pressure is meant to move air
     * regardless of how full a one-block tank is.
     */
    public static boolean givesFromAnyLevel(Level level, BlockPos pos, Direction face) {
        if (face == null) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof AirconMotorBottomInfo || be instanceof AirconVenterBlockEntity
                || be instanceof AirconIntakeBlockEntity;
    }
}
