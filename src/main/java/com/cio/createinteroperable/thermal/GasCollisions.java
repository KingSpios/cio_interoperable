package com.cio.createinteroperable.thermal;

import com.cio.createinteroperable.mixin.PipeConnectionFlowAccessor;
import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.PipeConnection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import com.cio.createinteroperable.thermal.aircon.PipeContents;

/**
 * Two different fluids met in a pipe and one of them is a CIO gas (steam, hot air, cold air): instead of Create's
 * rule (the pipe block breaks), the gas is let out at that pipe with a hiss and the pipe stays. Called from
 * {@code mixin.FluidReactionsGasMixin}.
 * <p>
 * On plain Create pipes the gas's flows in that pipe are dropped, so the other fluid carries on and the gas keeps
 * venting there for as long as it keeps arriving. With Pipes n Physics the engine has already stopped the incoming
 * fluid where they met (it moves nothing on a collision), so leaving the pipe whole is all that is needed: the two
 * simply stand at the meeting point until one side drains, as with PnP's own "mixed pipes" option.
 */
public final class GasCollisions {
    /** At most this many hisses within {@link #HISS_AREA} blocks of each other per {@link #HISS_PERIOD} ticks. */
    private static final int MAX_HISSES = 4;
    private static final int HISS_PERIOD = 40;
    private static final double HISS_AREA = 32.0;

    private record Hiss(BlockPos pos, long time) {
    }

    private static final Map<ServerLevel, Deque<Hiss>> HISSES = new WeakHashMap<>();

    private GasCollisions() {
    }

    /** Caps venting sounds, so many venting pipes can never fill the players' sound slots. */
    private static boolean mayHiss(ServerLevel level, BlockPos pos) {
        long now = level.getGameTime();
        Deque<Hiss> recent = HISSES.computeIfAbsent(level, k -> new ArrayDeque<>());
        while (!recent.isEmpty() && now - recent.peekFirst().time() >= HISS_PERIOD) {
            recent.removeFirst();
        }
        int near = 0;
        for (Hiss hiss : recent) {
            if (hiss.pos().equals(pos) || hiss.pos().distSqr(pos) < HISS_AREA * HISS_AREA && ++near >= MAX_HISSES) {
                return false;
            }
        }
        recent.addLast(new Hiss(pos.immutable(), now));
        return true;
    }

    /** @return true when a CIO gas is involved, so Create must not break the pipe. */
    public static boolean handle(Level level, BlockPos pos, FluidStack first, FluidStack second) {
        boolean firstGas = !first.isEmpty() && PipeContents.isCioGas(first.getFluid());
        boolean secondGas = !second.isEmpty() && PipeContents.isCioGas(second.getFluid());
        if (!firstGas && !secondGas) {
            return false;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return true;
        }
        // The gas goes: the incoming one when both are gases, else whichever of the two is a gas.
        FluidStack vent = secondGas ? second : first;
        FluidTransportBehaviour pipe = FluidPropagator.getPipe(level, pos);
        if (pipe != null) {
            for (Direction d : Direction.values()) {
                PipeConnection.Flow flow = pipe.getFlow(d);
                PipeConnection connection = pipe.getConnection(d);
                if (flow != null && connection != null && flow.fluid != null
                        && PipeContents.same(flow.fluid.getFluid(), vent.getFluid())) {
                    ((PipeConnectionFlowAccessor) (Object) connection).cio$setFlow(Optional.empty());
                }
            }
        }
        if ((serverLevel.getGameTime() + pos.hashCode()) % 6 == 0) {
            serverLevel.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5,
                    3, 0.25, 0.15, 0.25, 0.01);
        }
        if ((serverLevel.getGameTime() + pos.hashCode()) % HISS_PERIOD == 0 && mayHiss(serverLevel, pos)) {
            serverLevel.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.15f, 1.6f);
        }
        return true;
    }
}
