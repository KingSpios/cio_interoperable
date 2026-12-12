package com.cio.createinteroperable.copycat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The Create blocks the Copycat Pipe Casing needs, looked up by id (Create's
 * {@code AllBlocks} entries are Registrate types, which CIO doesn't compile
 * against), and Create's own rule for which blocks a copycat may take on.
 */
public final class CopycatPipeBlocks {
    private static final ResourceLocation GLASS_FLUID_PIPE = ResourceLocation.fromNamespaceAndPath("create", "glass_fluid_pipe");
    private static final ResourceLocation COPYCAT_BASE = ResourceLocation.fromNamespaceAndPath("create", "copycat_base");
    private static final TagKey<Block> COPYCAT_ALLOW =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("create", "copycat_allow"));
    private static final TagKey<Block> COPYCAT_DENY =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("create", "copycat_deny"));

    private CopycatPipeBlocks() {
    }

    public static boolean isGlassPipe(BlockState state) {
        return state.is(BuiltInRegistries.BLOCK.get(GLASS_FLUID_PIPE));
    }

    /** Create's blank copycat look: what a casing wears before it is given a block. */
    public static BlockState copycatBase() {
        return BuiltInRegistries.BLOCK.get(COPYCAT_BASE).defaultBlockState();
    }

    public static boolean isCopycatBase(BlockState state) {
        return state.is(BuiltInRegistries.BLOCK.get(COPYCAT_BASE));
    }

    /**
     * The block {@code item} would dress a casing in, turned to the clicked
     * {@code face} (logs and the like), or null if a copycat can't take it on:
     * the same rule as Create's {@code CopycatBlock#getAcceptedBlockState} &mdash;
     * a full, solid cube that isn't a block entity or stairs, unless Create's
     * {@code copycat_allow} / {@code copycat_deny} tags say otherwise.
     */
    @Nullable
    public static BlockState acceptedMaterial(@Nullable Level level, BlockPos pos, ItemStack item, @Nullable Direction face) {
        if (!(item.getItem() instanceof BlockItem blockItem)) {
            return null;
        }
        Block block = blockItem.getBlock();
        BlockState material = block.defaultBlockState();
        if (!material.is(COPYCAT_ALLOW)) {
            if (material.is(COPYCAT_DENY) || block instanceof EntityBlock || block instanceof StairBlock) {
                return null;
            }
            if (level != null) {
                VoxelShape shape = material.getShape(level, pos);
                if (shape.isEmpty() || !shape.bounds().equals(Shapes.block().bounds())
                        || material.getCollisionShape(level, pos).isEmpty()) {
                    return null;
                }
            }
        }
        if (face != null) {
            Direction.Axis axis = face.getAxis();
            if (material.hasProperty(BlockStateProperties.FACING)) {
                material = material.setValue(BlockStateProperties.FACING, face);
            }
            if (material.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && axis != Direction.Axis.Y) {
                material = material.setValue(BlockStateProperties.HORIZONTAL_FACING, face);
            }
            if (material.hasProperty(BlockStateProperties.AXIS)) {
                material = material.setValue(BlockStateProperties.AXIS, axis);
            }
            if (material.hasProperty(BlockStateProperties.HORIZONTAL_AXIS) && axis != Direction.Axis.Y) {
                material = material.setValue(BlockStateProperties.HORIZONTAL_AXIS, axis);
            }
        }
        return material;
    }
}
