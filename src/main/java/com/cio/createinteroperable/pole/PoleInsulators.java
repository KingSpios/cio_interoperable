package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.mixin.BlockDynamicShapeAccessor;
import com.cio.createinteroperable.mixin.BlockStateOffsetAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * Electro Energetics' own Connector (its glass insulator, any style) hung on
 * the side of a Utility Pole MID. Placed against a pole it would stand on the
 * edge of its own space, 6&nbsp;px off the 4&nbsp;px post; here it is pushed
 * in until it sits on the post:
 * <ul>
 *   <li>the model, by a block offset on CEE's Connector states ({@link #install},
 *   the same mechanism flowers use, so every chunk mesher applies it);</li>
 *   <li>its outline and wire node, by {@code mixin/cee/ConnectorPoleOffsetMixin}.
 *   The node moves with it but never past the edge of the connector's own space
 *   (CEE picks nodes by the block they belong to), so on the shortest styles it
 *   sits a pixel above the insulator's base.</li>
 * </ul>
 * Only on a MID side carrying no connector rack of the pole's own; the BASE and
 * TOP are left as they were. Placement: sneak-click the pole's side with the
 * connector (a plain click adds a rack pin as before). Grid-neutral: CEE's block
 * is found by id.
 */
public final class PoleInsulators {
    /** CEE's single Connector. */
    public static final ResourceLocation CEE_CONNECTOR = ResourceLocation.fromNamespaceAndPath("electroenergetics", "connector");
    /** From the edge of the space to the post's face (post x/z 6..10). */
    public static final double SHIFT = 6 / 16.0;

    private PoleInsulators() {
    }

    /**
     * Gives every state of CEE's Connector the pole offset. Once, after registration; a no-op
     * without CEE. The block is also marked dynamic-shaped: vanilla's shape cache refuses an
     * offset block with collision otherwise (a real dedicated-server crash at world load), and
     * its outline now depends on the neighbouring pole anyway.
     */
    public static void install() {
        Block connector = BuiltInRegistries.BLOCK.get(CEE_CONNECTOR);
        if (connector == Blocks.AIR) {
            return;
        }
        ((BlockDynamicShapeAccessor) connector).cio$setDynamicShape(true);
        for (BlockState state : connector.getStateDefinition().getPossibleStates()) {
            BlockStateOffsetAccessor accessor = (BlockStateOffsetAccessor) state;
            BlockBehaviour.OffsetFunction own = accessor.cio$getOffsetFunction();
            accessor.cio$setOffsetFunction(own == null ? PoleInsulators::offset
                    : (s, level, pos) -> own.evaluate(s, level, pos).add(offset(s, level, pos)));
        }
    }

    public static boolean isCeeConnector(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(CEE_CONNECTOR);
    }

    /** The side of the pole the connector at {@code pos} hangs on, or null when it doesn't hang on a MID. */
    private static Direction poleSide(BlockState connector, BlockGetter level, BlockPos pos) {
        if (!connector.hasProperty(BlockStateProperties.FACING)) {
            return null;
        }
        Direction side = connector.getValue(BlockStateProperties.FACING); // points away from what it stands on
        if (!side.getAxis().isHorizontal()) {
            return null;
        }
        BlockPos polePos = pos.relative(side.getOpposite());
        BlockState pole = level.getBlockState(polePos);
        if (!(pole.getBlock() instanceof UtilityPoleBlock<?>) || pole.getValue(UtilityPoleBlock.SEGMENT) != UtilityPoleSegment.MID
                || UtilityPoleBlock.layoutAt(level, polePos).hasConnectorMount(side)) {
            return null;
        }
        return side;
    }

    /** The model offset (block units) for CEE's Connector: onto the post, or none. */
    public static Vec3 offset(BlockState connector, BlockGetter level, BlockPos pos) {
        Direction side = poleSide(connector, level, pos);
        return side == null ? Vec3.ZERO : Vec3.atLowerCornerOf(side.getOpposite().getNormal()).scale(SHIFT);
    }

    /** A wire node of the connector at {@code pos} (block-relative), moved with the model as far as its own space allows. */
    public static Vec3 node(BlockState connector, BlockGetter level, BlockPos pos, Vec3 node) {
        Direction side = node == null ? null : poleSide(connector, level, pos);
        if (side == null) {
            return node;
        }
        double along = node.get(side.getAxis());
        double depth = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? along : 1 - along;
        double moved = Math.max(0, Math.min(SHIFT, depth));
        return node.add(Vec3.atLowerCornerOf(side.getOpposite().getNormal()).scale(moved));
    }

    /** Whether CEE's Connector hangs on {@code side} of the pole at {@code polePos} (so that side takes no rack). */
    public static boolean hangsOn(BlockGetter level, BlockPos polePos, Direction side) {
        BlockState there = level.getBlockState(polePos.relative(side));
        return isCeeConnector(there) && there.hasProperty(BlockStateProperties.FACING)
                && there.getValue(BlockStateProperties.FACING) == side;
    }
}
