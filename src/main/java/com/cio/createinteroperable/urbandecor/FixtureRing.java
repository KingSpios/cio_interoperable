package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

/**
 * The copper ring a Copycat Pipe Casing shows where an Urban Decor fixture's
 * modelled pipe runs into it: the fixture's model ends that pipe at (or a little
 * past) its back face, so the casing draws a 4 x 4 copper collar round it on the
 * face it touches instead of its usual pipe opening.
 *
 * <p>Positions are the 4 x 4 ring's top-left corner in that face's texture
 * pixels (u from the viewer's left, v from the top), read off each fixture's
 * north-facing Urban Decor model: a pipe element ending at the back face
 * (z = 16) at model x {@code x0..x1}, y {@code y0..y1} lies at u = 16 - x,
 * v = 16 - y on the casing face it meets (rotations turn both together), and the
 * ring is one pixel larger all round:
 * <ul>
 *   <li>bare sink ({@code sink_bare}, {@code variant=1}): drain x 7..9, y 8..10</li>
 *   <li>commercial toilet ({@code toilet_alt}, {@code alt=true}): flush pipe x 5..7, y 12..14</li>
 *   <li>shower (both variants): arm x 7..9, y 8..10</li>
 *   <li>faucet (both variants): spout pipe x 7..9, y 8..10</li>
 * </ul>
 * Each has its own texture ({@code textures/block/copycat_encased_pipe/ring_<name>.png},
 * the ring drawn where it sits on the face), generated from this table.
 */
public enum FixtureRing {
    SINK_BARE("sink_bare", 6, 5),
    TOILET_COMMERCIAL("toilet_commercial", 8, 1),
    SHOWER("shower", 6, 5),
    FAUCET("faucet", 6, 5);

    /** Ring size, texture pixels. */
    public static final int SIZE = 4;

    private final String name;
    private final int u;
    private final int v;

    FixtureRing(String name, int u, int v) {
        this.name = name;
        this.u = u;
        this.v = v;
    }

    /** Left edge of the ring on the face, texture pixels from the viewer's left. */
    public int u() {
        return u;
    }

    /** Top edge of the ring on the face, texture pixels from the top. */
    public int v() {
        return v;
    }

    public ResourceLocation texture() {
        return CreateInteroperable.rl("block/copycat_encased_pipe/ring_" + name);
    }

    /**
     * The ring a fixture puts on the casing it backs onto, or null: {@code fixture}
     * must be an Urban Decor fixture whose modelled pipe runs out of its back, and
     * that back must face {@code towardCasing}.
     */
    @Nullable
    public static FixtureRing of(BlockState fixture, Direction towardCasing) {
        UrbanFixtures.Kind kind = UrbanFixtures.kindOf(fixture);
        if (kind == null || UrbanFixtures.back(fixture) != towardCasing) {
            return null;
        }
        return switch (kind) {
            case SINK -> intValue(fixture, "variant") == 1 ? SINK_BARE : null;
            case TOILET -> boolValue(fixture, "alt") ? TOILET_COMMERCIAL : null;
            case SHOWER -> SHOWER;
            case FAUCET -> FAUCET;
            default -> null;
        };
    }

    private static int intValue(BlockState state, String name) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property instanceof IntegerProperty integer ? state.getValue(integer) : -1;
    }

    private static boolean boolValue(BlockState state, String name) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property instanceof BooleanProperty bool && state.getValue(bool);
    }
}
