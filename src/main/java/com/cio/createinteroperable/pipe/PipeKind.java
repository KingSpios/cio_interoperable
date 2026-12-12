package com.cio.createinteroperable.pipe;

import com.cio.createinteroperable.compat.Mods;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.pipes.AxisPipeBlock;
import com.simibubi.create.content.fluids.pipes.EncasedPipeBlock;
import com.simibubi.create.content.fluids.pipes.FluidPipeBlock;
import net.createmod.catnip.data.Iterate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * The fluid pipes CIO can put a casing round (the Copycat Pipe Casing, a Steam
 * Engine mount): Create's own copper pipe and Create: Encased's andesite, brass
 * and zinc pipes (present only with that mod; looked up by id, as CIO never
 * compiles against Create: Encased). A casing remembers its kind so it gives
 * back the right pipe, and draws its openings and see-through pipe in that
 * pipe's own textures ({@link #retexture}).
 */
public enum PipeKind implements StringRepresentable {
    COPPER("create", "fluid_pipe"),
    ANDESITE(PipeKind.CREATE_ENCASED, "andesite_fluid_pipe"),
    BRASS(PipeKind.CREATE_ENCASED, "brass_fluid_pipe"),
    ZINC(PipeKind.CREATE_ENCASED, "zinc_fluid_pipe");

    /** Create: Encased's mod id. */
    private static final String CREATE_ENCASED = "createcasing";

    private final String modId;
    private final ResourceLocation pipeId;

    PipeKind(String modId, String pipe) {
        this.modId = modId;
        this.pipeId = ResourceLocation.fromNamespaceAndPath(modId, pipe);
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Whether the mod that adds this pipe is installed. */
    public boolean available() {
        return Mods.isLoaded(modId);
    }

    /** The plain pipe block of this kind. */
    public FluidPipeBlock pipe() {
        return (FluidPipeBlock) BuiltInRegistries.BLOCK.get(pipeId);
    }

    /**
     * Where this kind's version of one of Create's copper pipe textures
     * ({@code create:block/pipes}, {@code pipes_connected}) lives, or null when
     * {@code copper} isn't one of those or this is the copper kind. Create:
     * Encased lays its pipe sheets out exactly like Create's, so a quad only
     * needs its sprite swapped.
     */
    @Nullable
    public ResourceLocation retexture(ResourceLocation copper) {
        if (this == COPPER || !"create".equals(copper.getNamespace())) {
            return null;
        }
        return switch (copper.getPath()) {
            case "block/pipes" -> ResourceLocation.fromNamespaceAndPath(modId, "block/pipes/" + getSerializedName());
            case "block/pipes_connected" -> ResourceLocation.fromNamespaceAndPath(modId, "block/pipes/" + getSerializedName() + "_connected");
            default -> null;
        };
    }

    /** The kind saved as {@code name}, or copper when it's unknown or its mod is gone. */
    public static PipeKind byName(String name) {
        for (PipeKind kind : values()) {
            if (kind.getSerializedName().equals(name) && kind.available()) {
                return kind;
            }
        }
        return COPPER;
    }

    /** The kind of a plain pipe, or null if {@code state} isn't one. */
    @Nullable
    public static PipeKind ofPipe(BlockState state) {
        for (PipeKind kind : values()) {
            if (kind.available() && state.is(kind.pipe())) {
                return kind;
            }
        }
        return null;
    }

    /**
     * {@code state} as a plain pipe with its connections: itself for a plain
     * pipe, the matching plain pipe along its axis for a glass one (each pipe
     * mod's own {@code toRegularPipe}), or null if neither is one of these kinds.
     */
    @Nullable
    public static BlockState asRegularPipe(LevelAccessor level, BlockPos pos, BlockState state) {
        if (ofPipe(state) != null) {
            return state;
        }
        if (state.getBlock() instanceof AxisPipeBlock axisPipe) {
            BlockState regular = axisPipe.toRegularPipe(level, pos, state);
            return ofPipe(regular) != null ? regular : null;
        }
        return null;
    }

    /** Turns the encased pipe at {@code pos} back into a plain pipe of this kind, flow kept. */
    public void unencase(Level level, BlockPos pos, BlockState encased) {
        BlockState plain = EncasedPipeBlock.transferSixWayProperties(encased, pipe().defaultBlockState());
        Direction firstFound = Direction.UP;
        for (Direction side : Iterate.directions) {
            if (encased.getValue(EncasedPipeBlock.FACING_TO_PROPERTY_MAP.get(side))) {
                firstFound = side;
                break;
            }
        }
        FluidTransportBehaviour.cacheFlows(level, pos);
        level.setBlockAndUpdate(pos, pipe().updateBlockState(plain, firstFound, null, level, pos));
        FluidTransportBehaviour.loadFlows(level, pos);
    }
}
