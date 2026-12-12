package com.cio.createinteroperable.compat;

import com.cio.createinteroperable.CIOConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Makes TownTopia (0.1.3, package {@code com.alex.test}) treat Dramatic Doors' 3-tall doors as doors.
 *
 * <p>TownTopia recognises a door only by {@code instanceof DoorBlock} plus a LOWER {@code DOUBLE_BLOCK_HALF},
 * about 56 times. Dramatic Doors' {@code TallDoorBlock} extends plain {@code Block} and has a 3-part {@code third}
 * property, so an item frame beside a tall door found no door, the nav graph had no portal there, the room scan
 * leaked through the doorway and villagers never opened it. It shares vanilla's FACING / OPEN / HINGE property
 * objects, so TownTopia's own {@code getValue(DoorBlock.FACING)} calls already work on it.</p>
 *
 * <p>Hooks ({@code mixin.towntopia}, which applies only with TownTopia and Dramatic Doors both installed) call
 * in here; each answers "not mine" unless {@link #active()} (config "Special Integration #TT33", off by default).
 * Two read-only spots get a vanilla {@link #vanillaProxy stand-in} state instead, so TownTopia's own door logic
 * runs unchanged. Short (1-tall) Dramatic Doors are left out: a villager can't stand in them anyway.
 * References only vanilla types; Dramatic Doors' {@code setOpen} is called reflectively.</p>
 */
public final class TowntopiaDoors {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DD = Mods.Id.DRAMATIC_DOORS;
    private static final TagKey<Block> HAND_OPENED = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath(DD, "mob_interactable_tall_doors"));
    private static final Map<Class<?>, Optional<MethodHandle>> SET_OPEN = new ConcurrentHashMap<>();
    private static final MethodType SET_OPEN_TYPE = MethodType.methodType(void.class,
        Entity.class, Level.class, BlockState.class, BlockPos.class, boolean.class);

    private TowntopiaDoors() {
    }

    /** Config "Special Integration #TT33". False until the common config has loaded. */
    public static boolean active() {
        return CIOConfig.SPEC.isLoaded() && CIOConfig.SPECIAL_INTEGRATION_TT33.get();
    }

    /** Any part of a Dramatic Doors tall door, while active. */
    public static boolean isDoor(BlockState state) {
        return active() && isTallDoor(state);
    }

    /** The lower part of a Dramatic Doors tall door, while active. */
    public static boolean isDoorBase(BlockState state) {
        return isDoor(state) && "lower".equals(DramaticDoorsTallDoors.part(state));
    }

    /** A Dramatic Doors tall door block, while active (for TownTopia code that only has the block). */
    public static boolean isDoorBlock(Block block) {
        return active() && isTallDoor(block.defaultBlockState());
    }

    /** Whether a villager may open it by hand: Dramatic Doors' own mob-interactable tag (wooden doors). */
    public static boolean handOpens(BlockState state) {
        return state.is(HAND_OPENED);
    }

    /** TownTopia's NavNode portal kind: 1 = door opened by hand, 2 = locked door. */
    public static byte portalKind(Block block) {
        return (byte) (handOpens(block.defaultBlockState()) ? 1 : 2);
    }

    public static BlockPos lowerPos(BlockPos pos, BlockState state) {
        String part = DramaticDoorsTallDoors.part(state);
        if ("middle".equals(part)) {
            return pos.below();
        }
        return "upper".equals(part) ? pos.below(2) : pos;
    }

    /**
     * A vanilla door state standing in for a tall door part, for TownTopia code that only reads it: oak for a
     * hand-opened door, iron otherwise, same facing / hinge / open, LOWER for the lower part and UPPER above it.
     * Returns {@code state} itself unless it is an active tall door. Never place the result in the world.
     */
    public static BlockState vanillaProxy(BlockState state) {
        if (!isDoor(state)) {
            return state;
        }
        BlockState proxy = (handOpens(state) ? Blocks.OAK_DOOR : Blocks.IRON_DOOR).defaultBlockState()
            .setValue(DoorBlock.HALF, "lower".equals(DramaticDoorsTallDoors.part(state))
                ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            proxy = proxy.setValue(DoorBlock.FACING, state.getValue(BlockStateProperties.HORIZONTAL_FACING));
        }
        if (state.hasProperty(BlockStateProperties.DOOR_HINGE)) {
            proxy = proxy.setValue(DoorBlock.HINGE, state.getValue(BlockStateProperties.DOOR_HINGE));
        }
        if (state.hasProperty(BlockStateProperties.OPEN)) {
            proxy = proxy.setValue(DoorBlock.OPEN, state.getValue(BlockStateProperties.OPEN));
        }
        return proxy;
    }

    /**
     * Opens or closes the tall door that {@code pos} is part of, through Dramatic Doors' own {@code setOpen} on
     * the lower part (sound, game event, the other two parts via its shape updates, and its double-door
     * partner). Falls back to setting OPEN on the three parts if that method is missing.
     */
    public static void setOpen(ServerLevel level, BlockPos pos, boolean open, @Nullable Entity entity) {
        BlockState state = level.getBlockState(pos);
        if (!isTallDoor(state)) {
            return;
        }
        BlockPos lower = lowerPos(pos, state);
        BlockState lowerState = level.getBlockState(lower);
        if (!isTallDoor(lowerState) || !lowerState.hasProperty(BlockStateProperties.OPEN)
            || lowerState.getValue(BlockStateProperties.OPEN) == open) {
            return;
        }
        Optional<MethodHandle> handle = SET_OPEN.computeIfAbsent(lowerState.getBlock().getClass(), TowntopiaDoors::find);
        if (handle.isPresent()) {
            try {
                handle.get().invoke(lowerState.getBlock(), entity, (Level) level, lowerState, lower, open);
                return;
            } catch (Throwable t) {
                LOGGER.warn("Dramatic Doors setOpen failed at {}; setting the parts directly", lower, t);
            }
        }
        for (int dy = 0; dy < 3; dy++) {
            BlockPos at = lower.above(dy);
            BlockState part = level.getBlockState(at);
            if (part.getBlock() == lowerState.getBlock() && part.hasProperty(BlockStateProperties.OPEN)) {
                level.setBlock(at, part.setValue(BlockStateProperties.OPEN, open), 10);
            }
        }
        level.gameEvent(entity, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, lower);
    }

    /**
     * For TownTopia code that read a {@link #vanillaProxy} and then calls {@code DoorBlock.setOpen} on it: when the
     * real block at {@code pos} is an active tall door, opens / closes it through Dramatic Doors and returns true
     * (the caller must then skip the vanilla call, which would place the proxy in the world).
     */
    public static boolean setOpenInstead(Level level, BlockPos pos, boolean open, @Nullable Entity entity) {
        if (level instanceof ServerLevel server && isDoor(level.getBlockState(pos))) {
            if (handOpens(level.getBlockState(pos))) {
                setOpen(server, pos, open, entity);
            }
            return true;
        }
        return false;
    }

    private static Optional<MethodHandle> find(Class<?> type) {
        try {
            return Optional.of(MethodHandles.publicLookup().findVirtual(type, "setOpen", SET_OPEN_TYPE));
        } catch (ReflectiveOperationException e) {
            LOGGER.debug("No setOpen on {}", type.getName());
            return Optional.empty();
        }
    }

    private static boolean isTallDoor(BlockState state) {
        return state.hasProperty(BlockStateProperties.OPEN)
            && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
            && DramaticDoorsTallDoors.part(state) != null
            && DD.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace());
    }
}
