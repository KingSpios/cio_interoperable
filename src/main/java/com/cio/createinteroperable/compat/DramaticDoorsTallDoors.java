package com.cio.createinteroperable.compat;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.AbstractMap;
import java.util.Map;
import java.util.Set;

/**
 * Keeps Dramatic Doors' 3-tall Create sliding doors (tall andesite / brass / copper / framed glass / train door)
 * in one piece while they ride a contraption.
 *
 * <p>The bug (Dramatic Doors 3.3.2, {@code TallSlidingDoorMovementBehaviour}): the behaviour is registered per
 * block, so all three parts of a tall door are actors and all three run {@code tickOpen}. Its {@code toggleDoor}
 * <em>cycles</em> OPEN on the ticking part, and only when that part is LOWER does it also cycle the two parts
 * above. Actors tick in assembly (BFS) order; an elevator is assembled from the pulley downwards, so the upper
 * and middle parts tick first, each flips itself open, then the lower part flips itself open and flips the other
 * two back closed. The block entity (and so the sliding animation) lives only on the lower part, so the door
 * looks open, but the middle and upper parts keep their closed collision box and stop the player. Create's own
 * two-tall sliding door does not have this problem because either half toggles the other.</p>
 *
 * <p>Fix (applied by {@code mixin.dramaticdoors.TallSlidingDoorMovementMixin}): only the lower part drives the
 * door, a toggle <em>sets</em> all three parts to the lower part's new state instead of cycling them, and every
 * server tick the lower part pulls stray parts back into line, which also repairs doors already out of sync in
 * saved contraptions. References only Create and vanilla types, so it is safe whether or not Dramatic Doors is
 * installed (its only caller is a mixin that applies when it is).</p>
 */
public final class DramaticDoorsTallDoors {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String THIRD = "third";
    private static final String VISIBLE = "visible";
    private static final String LOWER = "lower";
    private static final String MIDDLE = "middle";
    private static final String UPPER = "upper";

    private DramaticDoorsTallDoors() {
    }

    /**
     * Stand-in for {@code Contraption.presentBlockEntities}, a field Dramatic Doors 3.3.2 reads in
     * {@code TallSlidingDoorMovementBehaviour.tick} but which Create 6.0.10 no longer has (block entities on a
     * contraption now live in the client-only {@code ClientContraption}). The missing field threw
     * {@code NoSuchFieldError} on the first tick of any contraption carrying a tall sliding door, crashing the
     * world on load. Dramatic Doors only calls {@code get(localPos)} on it, which this view answers with
     * {@link Contraption#getBlockEntityClientSide}, the lookup Create's own sliding door uses (null on the
     * server, so the animation runs on the client only, as in Create).
     */
    public static Map<BlockPos, BlockEntity> presentBlockEntities(Contraption contraption) {
        return new AbstractMap<>() {
            @Override
            public BlockEntity get(Object key) {
                return key instanceof BlockPos pos ? contraption.getBlockEntityClientSide(pos) : null;
            }

            @Override
            public Set<Entry<BlockPos, BlockEntity>> entrySet() {
                return Set.of();
            }
        };
    }

    /**
     * Server side, at the start of each part's {@code tickOpen}. Returns true when this part must not run the
     * door logic itself (it is the middle or upper part and its lower part is on the same contraption). For the
     * lower part it re-syncs the parts above to the lower part's OPEN state and returns false.
     */
    public static boolean skipPartTick(MovementContext context) {
        Contraption contraption = context.contraption;
        if (contraption == null || contraption.entity == null) {
            return false;
        }
        StructureBlockInfo self = contraption.getBlocks().get(context.localPos);
        if (self == null) {
            return false;
        }
        String part = part(self.state());
        if (part == null) {
            return false;
        }
        BlockPos lowerPos = lowerPos(context.localPos, part);
        StructureBlockInfo lower = contraption.getBlocks().get(lowerPos);
        if (lower == null || !sameDoorPart(lower.state(), self.state(), LOWER)) {
            return false; // no lower part on board: let Dramatic Doors drive this part alone
        }
        if (!LOWER.equals(part)) {
            return true;
        }
        if (lower.state().hasProperty(BlockStateProperties.OPEN)) {
            setDoor(contraption, lowerPos, lower.state().getValue(BlockStateProperties.OPEN));
        }
        return false;
    }

    /**
     * Replaces Dramatic Doors' {@code toggleDoor}: flips the part at {@code pos} and sets the rest of the door to
     * the same state.
     */
    public static void toggle(Contraption contraption, BlockPos pos, StructureBlockInfo info) {
        BlockState state = info.state();
        if (!state.hasProperty(BlockStateProperties.OPEN)) {
            return;
        }
        boolean open = !state.getValue(BlockStateProperties.OPEN);
        String part = part(state);
        LOGGER.debug("Dramatic Doors tall door at {} on contraption {}: open -> {}", pos,
            contraption.entity.getId(), open);
        // When the lower part is not on board, setDoor(pos) still flips this part, like Dramatic Doors would.
        setDoor(contraption, part == null || !hasLower(contraption, pos, part, state) ? pos : lowerPos(pos, part),
            open);
    }

    private static boolean hasLower(Contraption contraption, BlockPos pos, String part, BlockState state) {
        StructureBlockInfo lower = contraption.getBlocks().get(lowerPos(pos, part));
        return lower != null && sameDoorPart(lower.state(), state, LOWER);
    }

    /** Sets OPEN on the lower part at {@code lowerPos} and the middle/upper parts of the same door above it. */
    private static void setDoor(Contraption contraption, BlockPos lowerPos, boolean open) {
        StructureBlockInfo lower = contraption.getBlocks().get(lowerPos);
        if (lower == null) {
            return;
        }
        boolean changed = setOpen(contraption, lowerPos, lower, open);
        StructureBlockInfo middle = contraption.getBlocks().get(lowerPos.above());
        if (middle != null && sameDoorPart(middle.state(), lower.state(), MIDDLE)) {
            changed |= setOpen(contraption, lowerPos.above(), middle, open);
        }
        StructureBlockInfo upper = contraption.getBlocks().get(lowerPos.above(2));
        if (upper != null && sameDoorPart(upper.state(), lower.state(), UPPER)) {
            changed |= setOpen(contraption, lowerPos.above(2), upper, open);
        }
        if (changed) {
            contraption.invalidateColliders();
        }
    }

    /**
     * Sets OPEN, and VISIBLE=false for a sliding door: on a contraption the static model must stay hidden so the
     * block entity renderer draws the sliding animation. Create does this for its own sliding doors at assembly
     * ({@code Contraption.capture}) but matches its own {@code SlidingDoorBlock.VISIBLE}, and block-state
     * properties are matched by identity, so Dramatic Doors' separate {@code visible} property is missed and its
     * doors showed the static (swung-open) model instead of sliding.
     */
    private static boolean setOpen(Contraption contraption, BlockPos pos, StructureBlockInfo info, boolean open) {
        BlockState state = info.state();
        if (!state.hasProperty(BlockStateProperties.OPEN)) {
            return false;
        }
        BlockState updated = state.setValue(BlockStateProperties.OPEN, open);
        BooleanProperty visible = visible(updated);
        if (visible != null) {
            updated = updated.setValue(visible, false);
        }
        if (updated == state) {
            return false;
        }
        contraption.entity.setBlock(pos, new StructureBlockInfo(info.pos(), updated, info.nbt()));
        return true;
    }

    /**
     * Disassembly ({@code Contraption.addBlocksToWorld}): a tall sliding door goes back into the world with its
     * static model shown when closed and POWERED cleared, as Create does for its own sliding doors.
     */
    public static BlockState onPlacedFromContraption(BlockState state) {
        BooleanProperty visible = part(state) == null ? null : visible(state);
        if (visible == null || !state.hasProperty(BlockStateProperties.OPEN)) {
            return state;
        }
        state = state.setValue(visible, !state.getValue(BlockStateProperties.OPEN));
        return state.hasProperty(BlockStateProperties.POWERED)
            ? state.setValue(BlockStateProperties.POWERED, false) : state;
    }

    /**
     * Client: whether a contraption block change can skip rebuilding the client contraption. Create skips it for
     * its own sliding doors so the door's block entity (and its animation) survives an open/close; without this
     * every toggle of a Dramatic Doors tall door recreated the block entity and the slide snapped. Only a change
     * of OPEN / POWERED on a tall sliding door qualifies; anything else (VISIBLE included) still rebuilds.
     */
    public static boolean keepClientContraption(BlockState oldState, BlockState newState) {
        if (oldState == newState || oldState.getBlock() != newState.getBlock() || part(newState) == null
            || visible(newState) == null || !newState.hasProperty(BlockStateProperties.OPEN)) {
            return false;
        }
        BlockState aligned = oldState.trySetValue(BlockStateProperties.OPEN, newState.getValue(BlockStateProperties.OPEN));
        if (newState.hasProperty(BlockStateProperties.POWERED)) {
            aligned = aligned.trySetValue(BlockStateProperties.POWERED, newState.getValue(BlockStateProperties.POWERED));
        }
        return aligned == newState;
    }

    @Nullable
    private static BooleanProperty visible(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (VISIBLE.equals(property.getName()) && property instanceof BooleanProperty bool) {
                return bool;
            }
        }
        return null;
    }

    private static boolean sameDoorPart(BlockState candidate, BlockState reference, String wantedPart) {
        return candidate.getBlock() == reference.getBlock() && wantedPart.equals(part(candidate));
    }

    private static BlockPos lowerPos(BlockPos pos, String part) {
        return switch (part) {
            case MIDDLE -> pos.below();
            case UPPER -> pos.below(2);
            default -> pos;
        };
    }

    /** "lower", "middle", "upper", or null when the state has no Dramatic Doors {@code third} property. */
    @Nullable
    static String part(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (THIRD.equals(property.getName())) {
                return name(property, state);
            }
        }
        return null;
    }

    private static <T extends Comparable<T>> String name(Property<T> property, BlockState state) {
        return property.getName(state.getValue(property));
    }
}
