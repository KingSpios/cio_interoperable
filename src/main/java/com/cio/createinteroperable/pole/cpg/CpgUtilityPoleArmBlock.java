package com.cio.createinteroperable.pole.cpg;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.modules.PowerGridModule;
import com.cio.createinteroperable.pole.UtilityPoleArmBlock;
import com.cio.createinteroperable.pole.UtilityPoleNodes;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.patryk3211.powergrid.collections.ModdedTags;
import org.patryk3211.powergrid.electricity.base.IElectric;
import org.patryk3211.powergrid.electricity.base.ITerminalPlacement;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;

import javax.annotation.Nullable;

/**
 * The Power Grid extended arm: terminals 0..2 of its own block, one per pin,
 * nearest the pole first. Its pin count is in the block state, so unlike the
 * pole the block itself can say which terminals exist; the block entity is
 * only there to hold Power Grid's wiring.
 */
public class CpgUtilityPoleArmBlock extends UtilityPoleArmBlock implements IElectric, IBE<CpgUtilityPoleArmBlockEntity> {
    /** [facing][pin] */
    private static final TerminalBoundingBox[][] BOXES = new TerminalBoundingBox[4][MAX_PINS];

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (int pin = 0; pin < MAX_PINS; pin++) {
                AABB box = UtilityPoleNodes.armBox(facing, MAX_PINS, pin);
                Vec3 node = UtilityPoleNodes.arm(facing, MAX_PINS, pin);
                BOXES[facing.get2DDataValue()][pin] = new TerminalBoundingBox(
                        Lang.component("utility_pole.node.extended_arm", pin + 2), box).withOrigin(node.scale(16));
            }
        }
    }

    public CpgUtilityPoleArmBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected boolean isConnector(ItemStack stack) {
        return CpgUtilityPoleBlock.isCpgConnector(stack);
    }

    @Override
    protected ItemStack connectorItem() {
        return CpgUtilityPoleBlock.cpgConnector();
    }

    @Override
    protected void syncNodes(ServerLevel level, BlockPos pos, BlockState state) {
        CpgUtilityPoleArmBlockEntity arm = getBlockEntity(level, pos);
        if (arm != null) {
            arm.dropLooseWires(state);
        }
    }

    // --- Power Grid ---------------------------------------------------

    @Override
    public int terminalCount() {
        return MAX_PINS;
    }

    @Nullable
    @Override
    public ITerminalPlacement terminal(BlockState state, int index) {
        if (!state.hasProperty(PINS) || index < 0 || index >= state.getValue(PINS)) {
            return null;
        }
        return BOXES[state.getValue(FACING).get2DDataValue()][index];
    }

    @Override
    public boolean accepts(ItemStack wireStack) {
        return wireStack.is(ModdedTags.Item.WIRES.tag);
    }

    // --- Create IBE ---------------------------------------------------

    @Override
    public Class<CpgUtilityPoleArmBlockEntity> getBlockEntityClass() {
        return CpgUtilityPoleArmBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CpgUtilityPoleArmBlockEntity> getBlockEntityType() {
        return PowerGridModule.CPG_UTILITY_POLE_ARM_BE.get();
    }
}
