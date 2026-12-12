package com.cio.createinteroperable.fairylights.cpg;

import com.cio.createinteroperable.fairylights.FairyLightsKnots;
import com.cio.createinteroperable.fairylights.FairyLightsPower;
import com.cio.createinteroperable.pole.cpg.CpgUtilityPoleBlock;
import com.cio.createinteroperable.pole.cpg.CpgUtilityPoleBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.patryk3211.powergrid.electricity.base.IDecoratedTerminal;
import org.patryk3211.powergrid.electricity.base.ITerminalPlacement;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;
import org.patryk3211.powergrid.electricity.wire.powercord.AutoCordEndpoint;
import org.patryk3211.powergrid.electricity.wire.powercord.ICordEndpoint;
import org.patryk3211.powergrid.electricity.wire.powercord.ICordPlacementHandler;

/**
 * A Power Grid cord plugs into a Fairy Lights knot tied to a CPG Utility Pole with one click on the
 * knot: both its conductors land on the pole's knot terminals (A live, B neutral), as a cord lands
 * on any of Power Grid's own sockets. Added to Power Grid's public {@code CordItem.PLACEMENT_HANDLERS};
 * Power Grid asks it only when no pole pin is under the cursor.
 */
public final class FairyLightsPgCordHandler implements ICordPlacementHandler {
    /** The knot, a 6 px cube in the middle of the block, in pixels. */
    private static final TerminalBoundingBox KNOT = new TerminalBoundingBox(IDecoratedTerminal.CORD, 5, 5, 5, 11, 11, 11);

    private static boolean onKnot(BlockState state, Level level, BlockPos pos, Vec3 hit) {
        return FairyLightsPower.requirePower() && state.getBlock() instanceof CpgUtilityPoleBlock
                && hit.distanceTo(pos.getCenter()) <= 0.45 && FairyLightsKnots.hasKnot(level, pos);
    }

    @NotNull
    @Override
    public InteractionResultHolder<ICordEndpoint> place(BlockState state, UseOnContext context) {
        BlockPos pos = context.getClickedPos();
        if (!onKnot(state, context.getLevel(), pos, context.getClickLocation())) {
            return InteractionResultHolder.pass(null);
        }
        return InteractionResultHolder.success(new AutoCordEndpoint(pos, CpgUtilityPoleBlockEntity.FAIRY_LIGHTS_A,
                CpgUtilityPoleBlockEntity.FAIRY_LIGHTS_B, pos.getCenter(), null));
    }

    @Nullable
    @Override
    public ITerminalPlacement terminal(BlockState state, Level level, BlockHitResult hit) {
        return onKnot(state, level, hit.getBlockPos(), hit.getLocation()) ? KNOT : null;
    }
}
