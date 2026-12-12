package com.cio.createinteroperable.appliance;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.urbandecor.UrbanCleansing;
import com.cio.createinteroperable.urbandecor.UrbanToiletBlockEntity;
import com.mrcrayfish.furniture.refurbished.block.BathBlock;
import com.mrcrayfish.furniture.refurbished.block.ToiletBlock;
import com.mrcrayfish.furniture.refurbished.blockentity.BathBlockEntity;
import com.mrcrayfish.furniture.refurbished.blockentity.fluid.FluidContainer;
import com.mrcrayfish.furniture.refurbished.entity.Seat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Sitting on a Refurbished Furniture toilet cleanses like Urban Decor's does:
 * Poison and the Hunger of food poisoning go, once a second while seated (the
 * first second after sitting down counts). Refurbished Furniture seats the player
 * in a {@link Seat} entity over the toilet. Registered only with Refurbished
 * Furniture installed (see {@code RefurbishedFurnitureModule}).
 */
public final class CrayfishToilets {
    private CrayfishToilets() {
    }

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || player.tickCount % 20 != 0 || !(player.getVehicle() instanceof Seat seat)) {
            return;
        }
        BlockPos at = seat.blockPosition();
        if (isToilet(player.level().getBlockState(at)) || isToilet(player.level().getBlockState(at.below()))) {
            UrbanToiletBlockEntity.cure(player);
        } else {
            washInBath(player, at);
        }
    }

    private static boolean isToilet(BlockState state) {
        return state.getBlock() instanceof ToiletBlock;
    }

    // --- baths ------------------------------------------------------------------------------

    /** Seat height inside the tub, blocks above the clicked half's floor (my pick, not playtested; the toilet uses 10 px). */
    private static final double BATH_SEAT_HEIGHT = 6.0 / 16.0;
    /** As Urban Decor's and Alpine Whispers' tubs: this full or more counts as a bath. */
    private static final float BATH_LEVEL = 0.4F;

    /**
     * An empty-handed click on a Refurbished Furniture bath sits the player in it
     * (Refurbished Furniture's bath has no seat of its own). Items on the bath keep
     * their own handling (buckets, bottles), and so does sneaking.
     */
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        Level level = event.getLevel();
        BlockState state = level.getBlockState(event.getPos());
        if (event.getHand() != InteractionHand.MAIN_HAND || !(state.getBlock() instanceof BathBlock)
                || player.isSecondaryUseActive() || !player.getMainHandItem().isEmpty() || player.isPassenger()) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (level.isClientSide) {
            return;
        }
        BlockPos headPos = event.getPos();
        Direction toFoot = null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState other = level.getBlockState(event.getPos().relative(d));
            if (other.getBlock() == state.getBlock() && other.getValue(BathBlock.TYPE) != state.getValue(BathBlock.TYPE)) {
                // The player faces from the head end towards the foot end.
                boolean clickedHead = state.getValue(BathBlock.TYPE) == BathBlock.Type.HEAD;
                toFoot = clickedHead ? d : d.getOpposite();
                headPos = clickedHead ? event.getPos() : event.getPos().relative(d);
                break;
            }
        }
        if (toFoot == null) {
            toFoot = Direction.NORTH;
        }
        Seat.sit(player, headPos, BATH_SEAT_HEIGHT, toFoot);
    }

    /** While seated in a bath at least {@link #BATH_LEVEL} full of water, harmful effects wash off once a second. */
    private static void washInBath(Player player, BlockPos seat) {
        if (!CIOConfig.UD_BATH_CLEANSES.get()) {
            return;
        }
        Level level = player.level();
        for (BlockPos pos : new BlockPos[]{seat, seat.below()}) {
            if (level.getBlockState(pos).getBlock() instanceof BathBlock && level.getBlockEntity(pos) instanceof BathBlockEntity bath) {
                FluidContainer tank = bath.getFluidContainer();
                if (tank != null && !tank.isEmpty() && tank.getStoredFluid() == Fluids.WATER
                        && tank.getCapacity() > 0 && (float) tank.getStoredAmount() / tank.getCapacity() >= BATH_LEVEL) {
                    UrbanCleansing.removeHarmful(player);
                }
                return;
            }
        }
    }
}
