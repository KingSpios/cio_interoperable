package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.CIOFluids;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.compat.PipesNPhysicsPipeContent;
import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.PipeConnection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * What a pipe next to an Aircon port is carrying, so a port never feeds a gas into a pipe that already holds another
 * fluid. Create's pipes break when two different fluids meet in them ({@code FluidReactions.handlePipeFlowCollision},
 * which Pipes n Physics uses too); the motor and the venters ask here before they give any air, and
 * {@link GasCollisions} catches whatever still slips through.
 * <p>
 * Plain Create pipes hold their fluid as flows on each connection; with Pipes n Physics the pipe block itself stores
 * it (read through {@link PipesNPhysicsPipeContent}, guarded).
 */
public final class PipeContents {
    private PipeContents() {
    }

    /** The CIO gases: steam, hot air and cold air. */
    public static boolean isCioGas(Fluid fluid) {
        Fluid still = still(fluid);
        return still == CIOFluids.STEAM_STILL.get() || still == CIOFluids.HOT_AIR_STILL.get() || still == CIOFluids.COLD_AIR_STILL.get();
    }

    /** The air fluids the AC moves (not steam). */
    public static boolean isAir(Fluid fluid) {
        Fluid still = still(fluid);
        return still == CIOFluids.HOT_AIR_STILL.get() || still == CIOFluids.COLD_AIR_STILL.get();
    }

    private static Fluid still(Fluid fluid) {
        if (fluid == CIOFluids.STEAM_FLOWING.get()) {
            return CIOFluids.STEAM_STILL.get();
        }
        if (fluid == CIOFluids.HOT_AIR_FLOWING.get()) {
            return CIOFluids.HOT_AIR_STILL.get();
        }
        if (fluid == CIOFluids.COLD_AIR_FLOWING.get()) {
            return CIOFluids.COLD_AIR_STILL.get();
        }
        return fluid;
    }

    /** Whether two fluids count as the same for a pipe (a still fluid and its flowing form are one). */
    public static boolean same(Fluid a, Fluid b) {
        return still(a) == still(b);
    }

    /**
     * Whether the pipe on {@code port}'s face {@code side} carries any fluid other than {@code fluid} right now (its
     * flows on plain Create pipes, its stored content with Pipes n Physics). False when there is no pipe there.
     */
    public static boolean carriesOther(Level level, BlockPos port, Direction side, Fluid fluid) {
        BlockPos pipePos = port.relative(side);
        if (!level.isLoaded(pipePos)) {
            return false;
        }
        FluidTransportBehaviour pipe = FluidPropagator.getPipe(level, pipePos);
        if (pipe == null) {
            return false;
        }
        if (Mods.PIPES_N_PHYSICS.present()) {
            FluidStack content = PipesNPhysicsPipeContent.contentOf(pipe);
            if (!content.isEmpty() && !same(content.getFluid(), fluid)) {
                return true;
            }
        }
        for (Direction d : Direction.values()) {
            PipeConnection.Flow flow = pipe.getFlow(d);
            if (flow != null && flow.fluid != null && !flow.fluid.isEmpty() && !same(flow.fluid.getFluid(), fluid)) {
                return true;
            }
        }
        return false;
    }
}
