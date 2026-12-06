package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.CIOBlockEntities;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Aircon Venter: a duct segment with a vent grille. {@link #VENT} is the face the grille blows out of: down (on a
 * ceiling, the original layout), up (in a floor) or any side (on a wall). The ducts always run horizontally: the
 * model's EAST face (relative to {@link #FACING}) takes cold air or steam in and gives hot air back, the WEST face is
 * where a further venter in the chain is fed — {@link #rotate} maps those for every orientation, because the
 * blockstate only ever tilts the model about its own east-west axis.
 * <p>
 * Blockstate ({@code aircon_venter.json}, model authored grille-down at FACING=NORTH): vent down {@code x=0}, vent up
 * {@code x=180}, a wall vent {@code x=270} when it faces the same way as {@link #FACING} or {@code x=90} when it faces
 * the opposite way, always {@code y = FACING}. So a wall vent's FACING is always the vent's axis ({@link #normalize}).
 * <p>
 * Placing: the grille faces the face you click (a ceiling gives a down vent, a floor an up vent, a wall a side vent).
 * Wrench a face to move the grille there; wrench the grille's own face to turn the ducts. Up to
 * {@link AirconVenterAssembly#MAX_CHAIN} venters in a straight row with the same orientation chain by placement.
 */
public class AirconVenterBlock extends Block implements IBE<AirconVenterBlockEntity>, IWrenchable {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** The face the vent grille blows out of. */
    public static final DirectionProperty VENT = DirectionProperty.create("vent");
    public static final BooleanProperty ASSEMBLED = BooleanProperty.create("assembled");
    /** Shut by hand (empty-hand click): takes and blows nothing, grille drawn closed. */
    public static final BooleanProperty CLOSED = com.cio.createinteroperable.CIOProperties.VENTER_CLOSED;

    /** The model is 14 px deep along its own north-south axis; tilted onto a wall that axis becomes vertical. */
    private static final VoxelShape THIN_Z = Block.box(0, 0, 1, 16, 16, 15);
    private static final VoxelShape THIN_X = Block.box(1, 0, 0, 15, 16, 16);
    private static final VoxelShape THIN_Y = Block.box(0, 1, 0, 16, 15, 16);

    public AirconVenterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(VENT, Direction.DOWN).setValue(ASSEMBLED, false).setValue(CLOSED, false));
    }

    /** NORTH=0, EAST=1, SOUTH=2, WEST=3 clockwise steps. */
    private static int clockwiseSteps(Direction facing) {
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    /**
     * @return the world direction of the model's horizontal {@code base} face (EAST / WEST, the ducts) at the given
     * FACING. Holds for every vent orientation: the blockstate's x tilt turns about the model's east-west axis.
     */
    static Direction rotate(Direction base, Direction facing) {
        Direction d = base;
        for (int i = 0, steps = clockwiseSteps(facing); i < steps; i++) {
            d = d.getClockWise();
        }
        return d;
    }

    /** A wall vent's FACING must lie on the vent's own axis (the only tilts the blockstate has); anything else is set to it. */
    public static BlockState normalize(BlockState state) {
        Direction vent = state.getValue(VENT);
        Direction facing = state.getValue(FACING);
        if (vent.getAxis().isHorizontal() && facing.getAxis() != vent.getAxis()) {
            return state.setValue(FACING, vent);
        }
        return state;
    }

    public static Direction ventOf(BlockState state) {
        return state.hasProperty(VENT) ? state.getValue(VENT) : Direction.DOWN;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, VENT, ASSEMBLED, CLOSED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction vent = context.getClickedFace();
        Direction facing = vent.getAxis().isVertical() ? context.getHorizontalDirection() : vent;
        return normalize(defaultBlockState().setValue(VENT, vent).setValue(FACING, facing));
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return normalize(state.setValue(FACING, rot.rotate(state.getValue(FACING))).setValue(VENT, rot.rotate(state.getValue(VENT))));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirrorIn) {
        return normalize(state.setValue(FACING, mirrorIn.mirror(state.getValue(FACING))).setValue(VENT, mirrorIn.mirror(state.getValue(VENT))));
    }

    /**
     * Wrench a face to put the grille there; wrench the grille itself to turn the ducts (a ceiling or floor vent
     * steps its ducts a quarter turn, a wall vent swaps which end is the intake). Chains re-form by themselves.
     */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction clicked = context.getClickedFace();
        Direction vent = state.getValue(VENT);
        BlockState next;
        if (clicked != vent) {
            // Keep the ducts where they are when the new orientation allows it (the intake is FACING's clockwise side).
            Direction intake = state.getValue(FACING).getClockWise();
            Direction facing;
            if (clicked.getAxis().isVertical()) {
                facing = state.getValue(FACING);
            } else if (clicked.getOpposite().getClockWise() == intake) {
                facing = clicked.getOpposite();
            } else {
                facing = clicked;
            }
            next = state.setValue(VENT, clicked).setValue(FACING, facing);
        } else if (vent.getAxis().isVertical()) {
            next = state.setValue(FACING, state.getValue(FACING).getClockWise());
        } else {
            next = state.setValue(FACING, state.getValue(FACING).getOpposite());
        }
        if (!level.isClientSide) {
            level.setBlockAndUpdate(pos, normalize(next));
        }
        IWrenchable.playRotateSound(level, pos);
        return InteractionResult.SUCCESS;
    }

    /**
     * An empty hand shuts the venter or opens it again (the slider box on the grille is Create's and takes its own
     * clicks first).
     */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                                  net.minecraft.world.entity.player.Player player,
                                                                  net.minecraft.world.phys.BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            boolean closed = !state.getValue(CLOSED);
            level.setBlockAndUpdate(pos, state.setValue(CLOSED, closed));
            level.playSound(null, pos, closed ? net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE : net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_OPEN,
                    net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 1.3f);
            player.displayClientMessage(com.cio.createinteroperable.Lang.component(closed ? "venter.closed" : "venter.opened"), true);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static VoxelShape shapeOf(BlockState state) {
        if (state.getValue(VENT).getAxis().isHorizontal()) {
            return THIN_Y;
        }
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? THIN_Z : THIN_X;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapeOf(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapeOf(state);
    }

    /**
     * The venter's back, as a 1-pixel plate on the block face behind the grille (indexed by that face). It is what
     * stops light: a venter in a ceiling or wall is as dark as the wall around it. Light still comes in through the
     * grille side, so the grille is lit by the room it faces and never renders black.
     */
    private static final VoxelShape[] BACK_PLATE = new VoxelShape[6];

    static {
        for (Direction d : Direction.values()) {
            double x0 = d == Direction.EAST ? 15 : 0, x1 = d == Direction.WEST ? 1 : 16;
            double y0 = d == Direction.UP ? 15 : 0, y1 = d == Direction.DOWN ? 1 : 16;
            double z0 = d == Direction.SOUTH ? 15 : 0, z1 = d == Direction.NORTH ? 1 : 16;
            BACK_PLATE[d.get3DDataValue()] = Block.box(x0, y0, z0, x1, y1, z1);
        }
    }

    /** Light is stopped by the plate behind the grille ({@link #getOcclusionShape}), not by the thin body. */
    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    /** Sky light does not fall through a venter (it would, as a thin block, straight down a ceiling one). */
    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    /**
     * The back plate only: light from behind the venter (the sky over a ceiling one, the far side of a wall) stays
     * out, and it hides only the neighbour's face pressed against its back.
     * <p>
     * Trimmed to the body's own footprint ({@link #shapeOf}): the model is 14 px deep, so a full 16x16 plate claimed
     * the two 1 px strips the model leaves open, the neighbour behind culled its face there, and you could see
     * through the world down the slot beside the fins.
     */
    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.join(BACK_PLATE[ventOf(state).getOpposite().get3DDataValue()], shapeOf(state), BooleanOp.AND);
    }

    @Override
    public Class<AirconVenterBlockEntity> getBlockEntityClass() {
        return AirconVenterBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends AirconVenterBlockEntity> getBlockEntityType() {
        return CIOBlockEntities.AIRCON_VENTER.get();
    }
}
