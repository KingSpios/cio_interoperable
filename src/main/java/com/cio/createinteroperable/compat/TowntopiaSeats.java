package com.cio.createinteroperable.compat;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import com.cio.createinteroperable.urbandecor.UrbanFixtures;
import com.mrcrayfish.furniture.refurbished.block.ChairBlock;
import com.mrcrayfish.furniture.refurbished.block.FurnitureHorizontalBlock;
import com.mrcrayfish.furniture.refurbished.block.SofaBlock;
import com.mrcrayfish.furniture.refurbished.block.ToiletBlock;
import com.mrcrayfish.furniture.refurbished.entity.Seat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Lets TownTopia villagers sit on Refurbished Furniture chairs and sofas (special integration, see
 * {@link TowntopiaDoors#active()}).
 *
 * <p>TownTopia seats a villager on its own {@code WoodenChairBlock} only: it finds chairs, mounts the villager on a
 * {@code ChairSeatEntity} it places there, and positions the rider from the block's seat height. The hooks
 * ({@code mixin.towntopialights.TowntopiaSeat*}) let the same machinery accept a Refurbished seat and use these numbers.
 *
 * <p>Numbers, in pixels (1/16 block), read from the models and collision shapes: TownTopia's standard chair has its seat
 * top at 9 and puts the rider's origin at 3.5 (seat top - 5.5; a child at 5.3 = seat top - 3.7). A Refurbished chair or
 * sofa has its seat top at 10, so the origin lands 1 px higher than on a TownTopia chair, not lower. The sofa's backrest
 * is 4 px deep and the chair's is 2, which puts the middle of the seat 2 and 0 px toward the front. {@link #LOWER_PX}
 * moves the rider down if it looks high in the game (the feet then sink into the floor).
 *
 * <p>A Refurbished block's DIRECTION is the way the player faced when placing it; the sitter faces the opposite way
 * (the rule {@code Seat.sit} uses). A chair tucked under a table is not used.
 *
 * <p>Refurbished classes are touched only after the block id's namespace matched, which implies the mod is present.
 */
public final class TowntopiaSeats {
    private static final ResourceLocation SEAT_ENTITY = ResourceLocation.fromNamespaceAndPath("towntopia", "chair_seat");
    private static final double SEAT_TOP = 10.0 / 16.0;
    /** Urban Decor toilet seat top: 8 px, both variants. */
    private static final double URBAN_TOILET_TOP = 8.0 / 16.0;
    private static final double ADULT_DROP = 5.5 / 16.0;
    private static final double CHILD_DROP = 3.7 / 16.0;
    /** Extra drop in pixels for the rider (0 = as measured). */
    private static final double LOWER_PX = 0.0;

    private TowntopiaSeats() {
    }

    private static boolean refurbished(BlockState state) {
        return TowntopiaDoors.active()
            && "refurbished_furniture".equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace());
    }

    /** A Refurbished chair or sofa at all, tucked or not (for floors and furniture counts). */
    public static boolean isSeat(BlockState state) {
        return refurbished(state) && (state.getBlock() instanceof ChairBlock || state.getBlock() instanceof SofaBlock);
    }

    /** A Refurbished chair or sofa the villagers may sit on right now. */
    public static boolean usable(BlockState state) {
        if (!refurbished(state)) {
            return false;
        }
        if (state.getBlock() instanceof ChairBlock) {
            return !state.getValue(ChairBlock.TUCKED);
        }
        return state.getBlock() instanceof SofaBlock;
    }

    /** An Urban Decor toilet (either variant). */
    public static boolean isUrbanToilet(BlockState state) {
        return TowntopiaDoors.active() && UrbanFixtures.kindOf(state) == UrbanFixtures.Kind.TOILET;
    }

    /**
     * The Urban Decor Commercial variant (alt = false): a wall-hung bowl with the cistern against the wall. The
     * villager stands right up to it instead of sitting. The Tank variant (alt = true) is sat on.
     */
    public static boolean isStandingToilet(BlockState state) {
        return isUrbanToilet(state) && !altOf(state);
    }

    private static boolean altOf(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if ("alt".equals(property.getName()) && property.getValueClass() == Boolean.class) {
                return (Boolean) state.getValue(property);
            }
        }
        return false;
    }

    /** A toilet a villager may visit: Refurbished or Urban Decor. Not a chair for the chair search. */
    public static boolean isToilet(BlockState state) {
        return refurbished(state) && state.getBlock() instanceof ToiletBlock || isUrbanToilet(state);
    }

    /** Where the seat entity may sit a villager: a usable chair or sofa, or a toilet. */
    public static boolean seatable(BlockState state) {
        return usable(state) || isToilet(state) && !isStandingToilet(state);
    }

    /** The way the sitter looks. */
    public static Direction front(BlockState state) {
        if (isUrbanToilet(state)) {
            // Urban Decor: FACING is the open front (the cistern is on the far side).
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        return state.getValue(FurnitureHorizontalBlock.DIRECTION).getOpposite();
    }

    /** Where the rider's origin goes, before the seat entity's own attachment offset. */
    public static Vec3 riderPos(BlockPos pos, BlockState state, boolean child) {
        Direction front = front(state);
        boolean urban = isUrbanToilet(state);
        double forward = urban ? (altOf(state) ? 3.0 : 1.0) / 16.0
            : state.getBlock() instanceof SofaBlock ? 2.0 / 16.0 : 0.0;
        return new Vec3(pos.getX() + 0.5 + front.getStepX() * forward,
            pos.getY() + (urban ? URBAN_TOILET_TOP : SEAT_TOP) - (child ? CHILD_DROP : ADULT_DROP) - LOWER_PX / 16.0,
            pos.getZ() + 0.5 + front.getStepZ() * forward);
    }

    public static boolean isChild(Entity passenger) {
        return passenger instanceof NpcEntity npc && npc.getProfession() == Profession.CHILD;
    }

    /** A player is sitting here through Refurbished's own seat entity. */
    public static boolean playerSeated(ServerLevel level, BlockPos pos) {
        return seatable(level.getBlockState(pos)) && !level.getEntitiesOfClass(Seat.class, new AABB(pos)).isEmpty();
    }

    /** {@code NpcEntity.sitOnChair} for a Refurbished seat: the same steps, with a {@code ChairSeatEntity} placed here. */
    public static boolean sit(NpcEntity npc, BlockPos pos) {
        if (!seatable(npc.level().getBlockState(pos))) {
            return false;
        }
        if (!(npc.level() instanceof ServerLevel level) || !npc.isAlive()) {
            return false;
        }
        if (pos.equals(npc.seatedChairPos())) {
            return true;
        }
        BlockState state = level.getBlockState(pos);
        if (npc.isPassenger()) {
            npc.stopRiding();
        }
        for (Entity existing : level.getEntitiesOfClass(Entity.class, new AABB(pos).inflate(0.15),
            e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).equals(SEAT_ENTITY))) {
            if (existing.isVehicle()) {
                return false;
            }
            existing.discard();
        }
        if (playerSeated(level, pos) || level.getEntitiesOfClass(Seat.class, new AABB(pos)).size() > 0) {
            return false;
        }
        Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(SEAT_ENTITY);
        Entity seat = type.isPresent() ? type.get().create(level) : null;
        if (seat == null) {
            return false;
        }
        float yaw = front(state).toYRot();
        seat.moveTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, yaw, 0.0F);
        if (!level.addFreshEntity(seat)) {
            return false;
        }
        npc.getNavigation().stop();
        npc.setSpeed(0.0F);
        npc.xxa = 0.0F;
        npc.zza = 0.0F;
        npc.setDeltaMovement(Vec3.ZERO);
        if (!npc.startRiding(seat, true)) {
            seat.discard();
            return false;
        }
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        npc.setAnimation(VillagerAnimationState.CHAIR_SIT);
        return true;
    }
}
