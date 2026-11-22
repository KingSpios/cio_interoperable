package com.cio.createinteroperable.powerkit.cpg;

import com.cio.createinteroperable.modules.PowerGridModule;
import com.cio.createinteroperable.powerkit.PowerKitGeometry;
import com.cio.createinteroperable.powerkit.PowerKitSignalNub;
import com.cio.createinteroperable.powerkit.PowerKitSwitch;
import com.cio.createinteroperable.powerkit.PowerKitLabels;
import com.cio.createinteroperable.powerkit.PowerKitPanel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.patryk3211.powergrid.electricity.base.IDecoratedTerminal;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;

/**
 * Tier-4 ("Industrial") Power Kit &mdash; the {@code deb_rectifier_tier_4}
 * model. A full substation: a three-tap intake (120&nbsp;V / 240&nbsp;V /
 * 1&nbsp;kV, Create slider), a regulated Line Outlet (120&nbsp;V / 240&nbsp;V /
 * 1&nbsp;kV, picked on the control panel), a regulated
 * 120&nbsp;V feed and the 12&nbsp;V feed, five viewer plates and heat-sink
 * plating. Eight terminals; the intake and Line Outlet nubs are double-wide
 * (2&times;2&nbsp;px) &mdash; heavier connectors. All the behaviour lives in
 * {@link PowerKitTier4BlockEntity} / {@link PowerKitTier3BlockEntity}.
 */
public class PowerKitTier4Block extends DebRectifierBlock {

    private static final double NUB_EXPAND = 0.02;

    // 8 terminals — order MUST match PowerKitTier3BlockEntity.buildCircuit.
    // Model is internally consistent (higher-X nub = positive within each pair).
    //   0/1 intake +/-     (highv_positive_intake / highv_negative_intake, bottom, 2x2)
    //   2/3 Line Outlet +/- (highv_positive_outlet / highv_negative_outlet, top, 2x2, bleeds y17-18)
    //   4/5 120 V Feed +/- (lv_positive_120v_out / lv_negative_120v_out, top corners z4-5)
    //   6/7 12 V Feed +/-  (lv_positive_12v_out / lv_negative_12v_out, top corners z1-2)
    private static final TerminalBoundingBox[] TIER4_TERMINALS = {
            new TerminalBoundingBox(PowerKitLabels.intake(null, true), 9, 0, 2, 11, 1, 4, NUB_EXPAND)
                    .withColor(IDecoratedTerminal.RED),
            new TerminalBoundingBox(PowerKitLabels.intake(null, false), 5, 0, 2, 7, 1, 4, NUB_EXPAND)
                    .withColor(IDecoratedTerminal.BLUE),
            new TerminalBoundingBox(PowerKitLabels.line(null, true), 9, 17, 2, 11, 18, 4, NUB_EXPAND)
                    .withColor(IDecoratedTerminal.RED),
            new TerminalBoundingBox(PowerKitLabels.line(null, false), 5, 17, 2, 7, 18, 4, NUB_EXPAND)
                    .withColor(IDecoratedTerminal.BLUE),
            new TerminalBoundingBox(PowerKitLabels.outlet("120V", true), 14, 17, 4, 15, 18, 5, NUB_EXPAND)
                    .withColor(IDecoratedTerminal.RED),
            new TerminalBoundingBox(PowerKitLabels.outlet("120V", false), 1, 17, 4, 2, 18, 5, NUB_EXPAND)
                    .withColor(IDecoratedTerminal.BLUE),
            new TerminalBoundingBox(PowerKitLabels.outlet("12V", true), 14, 17, 1, 15, 18, 2, NUB_EXPAND)
                    .withColor(IDecoratedTerminal.RED),
            new TerminalBoundingBox(PowerKitLabels.outlet("12V", false), 1, 17, 1, 2, 18, 2, NUB_EXPAND)
                    .withColor(IDecoratedTerminal.BLUE),
    };

    /**
     * Outline / collision, NORTH-authored. The {@code top_plate} (y16&ndash;17)
     * and the top feed nubs (y17&ndash;18) bleed above the cell, so the shape
     * clamps the top plate to y15&ndash;16 and gives the nubs no box of their
     * own &mdash; that clamped top edge plus {@code NUB_EXPAND} on the terminal
     * {@code check()} covers clicks near the nubs.
     */
    // The real shape lives in the protocol-neutral PowerKitGeometry — see the
    // comment on DebRectifierBlock.SHAPE for why the CEE-wired twin must never
    // touch a static member of this (PG-rooted) class directly.
    static final VoxelShape TIER4_SHAPE = PowerKitGeometry.TIER4_SHAPE;

    public PowerKitTier4Block(Properties properties) {
        super(properties);
        // Overwrite the tier-2 terminal collection the super constructor set.
        setKitTerminals(TIER4_TERMINALS, TIER4_SHAPE);
    }

    /** Right-click with an empty hand opens the control panel ({@link PowerKitPanel}). */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        InteractionResult result = PowerKitPanel.tryOpen(level, pos, player);
        return result != InteractionResult.PASS ? result : super.useWithoutItem(state, level, pos, player, hit);
    }

    /** The tier-4 model has no master switch; its main lever is on the control panel. */
    @Override
    public PowerKitSwitch.Kind masterSwitch() {
        return PowerKitSwitch.Kind.NONE;
    }

    /** The Industrial kit keeps its own look: no paint. */
    @Override
    public boolean dyeable() {
        return false;
    }

    @Override
    public double[] signalNubBox() {
        return PowerKitSignalNub.TIER4_BOX;
    }

    @Override
    public BlockEntityType<? extends DebRectifierBlockEntity> getBlockEntityType() {
        return PowerGridModule.DEB_RECTIFIER_TIER4_BE.get();
    }

    /** Comparator: the busiest pool's load (15 at its soft cap), 0 while off or tripped. */
    @Override
    protected boolean hasAnalogOutputSignal(net.minecraft.world.level.block.state.BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(net.minecraft.world.level.block.state.BlockState state,
                                        net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        return level.getBlockEntity(pos) instanceof com.cio.createinteroperable.powerkit.PowerKitPanel panel
                ? panel.comparatorSignal() : 0;
    }
}
