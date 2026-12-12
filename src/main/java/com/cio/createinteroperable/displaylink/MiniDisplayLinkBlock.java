package com.cio.createinteroperable.displaylink;

import com.cio.createinteroperable.CIOBlockEntities;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

import java.util.EnumMap;
import java.util.Map;

/**
 * A small Display Link: Create's own Display Link, placed, wrenched, linked and configured
 * the same way, in a 6x2x6 px body with an antenna that is drawn only while the link is wired to a
 * display (see {@link MiniDisplayLinkRenderer}). Only the block entity type, the shape and the
 * codec differ.
 *
 * <p>Create's redstone-source shortcut ({@code DisplayLinkBlock#notifyGatherers}) looks for its own
 * block, so a Redstone Power source read through this link refreshes on the passive timer rather
 * than instantly.</p>
 */
public class MiniDisplayLinkBlock extends DisplayLinkBlock {
    public static final MapCodec<MiniDisplayLinkBlock> CODEC = simpleCodec(MiniDisplayLinkBlock::new);

    /** The body, modelled sitting on the floor (facing up); turned to every face like the blockstate. */
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction facing : Direction.values()) {
            SHAPES.put(facing, shapeFor(facing));
        }
    }

    public MiniDisplayLinkBlock(Properties properties) {
        super(properties);
    }

    private static VoxelShape shapeFor(Direction facing) {
        // body [5,0,5]-[11,2,11] in px, base on the opposite side to the face it points out of
        double lo = 5 / 16.0, hi = 11 / 16.0, depth = 2 / 16.0;
        return switch (facing) {
            case UP -> Shapes.box(lo, 0, lo, hi, depth, hi);
            case DOWN -> Shapes.box(lo, 1 - depth, lo, hi, 1, hi);
            case NORTH -> Shapes.box(lo, lo, 1 - depth, hi, hi, 1);
            case SOUTH -> Shapes.box(lo, lo, 0, hi, hi, depth);
            case EAST -> Shapes.box(0, lo, lo, depth, hi, hi);
            case WEST -> Shapes.box(1 - depth, lo, lo, 1, hi, hi);
        };
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @SuppressWarnings("unchecked")
    @Override
    public Class<DisplayLinkBlockEntity> getBlockEntityClass() {
        return (Class<DisplayLinkBlockEntity>) (Class<?>) MiniDisplayLinkBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends DisplayLinkBlockEntity> getBlockEntityType() {
        return CIOBlockEntities.MINI_DISPLAY_LINK.get();
    }

    @Override
    protected @NotNull MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }
}
