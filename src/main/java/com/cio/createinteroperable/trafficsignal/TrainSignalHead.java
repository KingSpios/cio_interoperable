package com.cio.createinteroperable.trafficsignal;

import com.cio.createinteroperable.trafficsignal.TrafficSignalBlockEntity.Mode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * The train signal heads that share {@link TrainSignalBlockEntity} (aspects, modes, screen,
 * peripheral, renderer): which lenses a head has, which colours each can show, and how its lamp code
 * maps onto its blockstates.
 *
 * <p>Lamp code: four bits per lens, lens {@code i} at bit {@code 4i}: 0 = dark, otherwise
 * 1 + the index of the colour in that lens's {@link #colours} list (up to 15).</p>
 */
public enum TrainSignalHead {
    /** Flaresley: four lenses over two blocks, each in any of six colours (since 0.1.287; only the top one used to have a choice). */
    FLARESLEY("flaresley", true,
            new String[]{"top", "upper", "middle", "lower"},
            new LensColour[][]{Colours.FLARESLEY, Colours.FLARESLEY, Colours.FLARESLEY, Colours.FLARESLEY}),
    /** Searchsley: a searchlight signal, one lens showing green, white, yellow or red, in one block. */
    SEARCHSLEY("searchsley", false,
            new String[]{"lens"},
            new LensColour[][]{{LensColour.GREEN, LensColour.WHITE, LensColour.YELLOW, LensColour.RED}}),
    /**
     * Topsley: one lens on a short head (one block, 4.7 px above it), fifteen displays: four plain
     * colours and eleven lit symbols (O, X, arrows, numbers 1-6). Its lens is picked with the screen's
     * display slider rather than a colour chip.
     */
    TOPSLEY("topsley", false,
            new String[]{"display"},
            new LensColour[][]{{LensColour.WHITE, LensColour.YELLOW, LensColour.ORANGE, LensColour.RED,
                    LensColour.O_GREEN, LensColour.X_RED, LensColour.FORWARD, LensColour.LEFT, LensColour.RIGHT,
                    LensColour.DIGIT_1, LensColour.DIGIT_2, LensColour.DIGIT_3, LensColour.DIGIT_4, LensColour.DIGIT_5, LensColour.DIGIT_6}}),

    /** Crossingsley: a crossing light, two lamps over two blocks, each red, yellow or white. */
    CROSSINGSLEY("crossingsley", true,
            new String[]{"top", "bottom"},
            new LensColour[][]{{LensColour.RED, LensColour.YELLOW, LensColour.WHITE}, {LensColour.RED, LensColour.YELLOW, LensColour.WHITE}});

    /** Lenses with more displays than this get the screen's display slider instead of a colour chip. */
    public static final int CHIP_LIMIT = 6;

    /** Colour lists (a holder class: enum constants can't read the enum's own static fields while being built). */
    static final class Colours {
        /** Every Flaresley lens's colours, in {@link Flaresley.Lens}'s order. */
        static final LensColour[] FLARESLEY = {LensColour.GREEN, LensColour.BLUE, LensColour.ORANGE,
                LensColour.YELLOW, LensColour.RED, LensColour.WHITE};
        /** Each Flaresley lens's Land of Signals colour (index into {@link #FLARESLEY}): green / yellow / red / yellow. */
        static final int[] FLARESLEY_CLASSIC = {0, 3, 4, 3};

        private Colours() {
        }
    }

    /** Model folder and lang suffix. */
    public final String id;
    /** Two blocks (a top block above the one with the block entity)? */
    public final boolean twoBlocks;
    private final String[] lenses;
    private final LensColour[][] colours;

    TrainSignalHead(String id, boolean twoBlocks, String[] lenses, LensColour[][] colours) {
        this.id = id;
        this.twoBlocks = twoBlocks;
        this.lenses = lenses;
        this.colours = colours;
    }

    /** Aspect ranges: redstone strength 0-15, or whole TPS 0-20 while paired with a TPS Signal monitor. */
    public static final int REDSTONE_LIMIT = 15, TPS_LIMIT = 20;

    /**
     * Whether a TPS Signal monitor ({@link TpsleyBlock}) placed right above or below this head pairs with it,
     * turning its lamp into a TPS lamp. Searchsley and Topsley.
     */
    public boolean pairsWithTpsMonitor() {
        return this == SEARCHSLEY || this == TOPSLEY;
    }

    public int lensCount() {
        return lenses.length;
    }

    /** Lua and lang name of lens {@code i} ({@code train_signal.lamp.<name>}). */
    public String lensName(int i) {
        return lenses[i];
    }

    public LensColour[] colours(int lens) {
        return colours[lens];
    }

    // --- lamp code ---

    public static int field(int code, int lens) {
        return (code >> (4 * lens)) & 15;
    }

    public static int withField(int code, int lens, int value) {
        return (code & ~(15 << (4 * lens))) | ((value & 15) << (4 * lens));
    }

    /** Whether lens {@code lens} is picked with the display slider (more than {@link #CHIP_LIMIT} displays). */
    public boolean usesSlider(int lens) {
        return colours[lens].length > CHIP_LIMIT;
    }

    /** Whether any lens uses the display slider (its aspect cards are taller). */
    public boolean usesSlider() {
        for (int i = 0; i < colours.length; i++) {
            if (usesSlider(i)) {
                return true;
            }
        }
        return false;
    }

    /** How many lenses {@code code} lights. */
    public int lampCount(int code) {
        int count = 0;
        for (int i = 0; i < lenses.length; i++) {
            if (field(code, i) != 0) {
                count++;
            }
        }
        return count;
    }

    /** The colour lens {@code lens} shows in {@code code}, or null when dark. */
    public LensColour lit(int code, int lens) {
        int f = field(code, lens);
        return f == 0 || f > colours[lens].length ? null : colours[lens][f - 1];
    }

    /** {@code state} (either block of the head) with its lens properties set from {@code code}. */
    public BlockState withLamps(BlockState state, int code, boolean dim) {
        return switch (this) {
            case FLARESLEY -> Flaresley.withLamps(state, code, dim);
            case SEARCHSLEY -> Searchsley.withLamps(state, code, dim);
            case TOPSLEY -> Topsley.withLamps(state, code, dim);
            case CROSSINGSLEY -> Crossingsley.withLamps(state, code, dim);
        };
    }

    /** The lamp code shown, read from the blocks at {@code pos} (the block entity's) and above. */
    public int codeOf(BlockGetter level, BlockPos pos) {
        return switch (this) {
            case FLARESLEY -> Flaresley.codeOf(level.getBlockState(pos), level.getBlockState(pos.above()));
            case SEARCHSLEY -> Searchsley.codeOf(level.getBlockState(pos));
            case TOPSLEY -> Topsley.codeOf(level.getBlockState(pos));
            case CROSSINGSLEY -> Crossingsley.codeOf(level.getBlockState(pos), level.getBlockState(pos.above()));
        };
    }

    /** Whether {@code state} is this head's top block. */
    public boolean isTop(BlockState state) {
        return (this == FLARESLEY && state.getBlock() instanceof FlaresleyTopBlock)
                || (this == CROSSINGSLEY && state.getBlock() instanceof CrossingsleyTopBlock);
    }

    /** A new signal's aspects: the Land of Signals states of the head. */
    public List<TrainSignalAspect> defaultAspects() {
        return switch (this) {
            case FLARESLEY -> List.of(
                    aspect("green", 0, 2, 0, Mode.ON, Mode.OFF, Mode.OFF, Mode.OFF),
                    aspect("blue", 3, 4, 1, Mode.ON, Mode.OFF, Mode.OFF, Mode.OFF),
                    aspect("service", 5, 6, 2, Mode.ON, Mode.OFF, Mode.OFF, Mode.OFF),
                    aspect("pre_caution", 7, 9, 0, Mode.OFF, Mode.ON, Mode.OFF, Mode.ON),
                    aspect("caution", 10, 12, 0, Mode.OFF, Mode.ON, Mode.OFF, Mode.OFF),
                    aspect("danger", 13, 15, 0, Mode.OFF, Mode.OFF, Mode.ON, Mode.OFF));
            case SEARCHSLEY -> List.of(
                    aspect("green", 0, 3, 0, Mode.ON),
                    aspect("white", 4, 7, 1, Mode.ON),
                    aspect("yellow", 8, 11, 2, Mode.ON),
                    aspect("red", 12, 15, 3, Mode.ON));
            // The Land of Signals states, one strength each (index = position in the lens's list).
            case TOPSLEY -> List.of(
                    aspect("green_o", 0, 0, 4, Mode.ON),
                    aspect("white", 1, 1, 0, Mode.ON),
                    aspect("forward", 2, 2, 6, Mode.ON),
                    aspect("right", 3, 3, 8, Mode.ON),
                    aspect("left", 4, 4, 7, Mode.ON),
                    aspect("red_x", 5, 5, 5, Mode.ON),
                    aspect("1", 6, 6, 9, Mode.ON),
                    aspect("2", 7, 7, 10, Mode.ON),
                    aspect("3", 8, 8, 11, Mode.ON),
                    aspect("4", 9, 9, 12, Mode.ON),
                    aspect("5", 10, 10, 13, Mode.ON),
                    aspect("6", 11, 11, 14, Mode.ON),
                    aspect("yellow", 12, 12, 1, Mode.ON),
                    aspect("orange", 13, 13, 2, Mode.ON),
                    aspect("danger", 14, 15, 3, Mode.ON));
            // Colours: 0 red, 1 yellow, 2 white. Top lamp first, bottom lamp second.
            case CROSSINGSLEY -> List.of(
                    new TrainSignalAspect("off", 0, 0, new Mode[]{Mode.OFF, Mode.OFF}, new int[]{0, 2}),
                    new TrainSignalAspect("white", 1, 5, new Mode[]{Mode.OFF, Mode.BLINK}, new int[]{0, 2}),
                    new TrainSignalAspect("yellow", 6, 10, new Mode[]{Mode.BLINK, Mode.OFF}, new int[]{1, 2}),
                    new TrainSignalAspect("red", 11, 15, new Mode[]{Mode.BLINK, Mode.BLINK}, new int[]{0, 0}));
        };
    }

    /** An aspect with lens 0 showing colour {@code firstColour}, the others their classic colour (Flaresley) or their first. */
    private TrainSignalAspect aspect(String name, int min, int max, int firstColour, Mode... modes) {
        int[] colourIndex = this == FLARESLEY ? Colours.FLARESLEY_CLASSIC.clone() : new int[lenses.length];
        colourIndex[0] = firstColour;
        return new TrainSignalAspect(name, min, max, modes, colourIndex, REDSTONE_LIMIT);
    }

    /**
     * The aspects a head paired with a TPS Signal monitor starts with, in whole TPS (editable on its screen).
     * Searchsley (0 green, 1 white, 2 yellow, 3 red): red below 12, yellow 12-13, green 14 and up.
     * Topsley (3 red, 1 yellow, 4 green O, 5 red X): red X below 8 (don't drive), red 8-11, yellow 12-13,
     * green O 14 and up. Empty for heads that don't pair.
     */
    public List<TrainSignalAspect> defaultTpsAspects() {
        return switch (this) {
            case SEARCHSLEY -> List.of(
                    new TrainSignalAspect("red", 0, 11, new Mode[]{Mode.ON}, new int[]{3}, TPS_LIMIT),
                    new TrainSignalAspect("yellow", 12, 13, new Mode[]{Mode.ON}, new int[]{2}, TPS_LIMIT),
                    new TrainSignalAspect("green", 14, 20, new Mode[]{Mode.ON}, new int[]{0}, TPS_LIMIT));
            case TOPSLEY -> List.of(
                    new TrainSignalAspect("no_driving", 0, 7, new Mode[]{Mode.ON}, new int[]{5}, TPS_LIMIT),
                    new TrainSignalAspect("danger", 8, 11, new Mode[]{Mode.ON}, new int[]{3}, TPS_LIMIT),
                    new TrainSignalAspect("caution", 12, 13, new Mode[]{Mode.ON}, new int[]{1}, TPS_LIMIT),
                    new TrainSignalAspect("clear", 14, 20, new Mode[]{Mode.ON}, new int[]{4}, TPS_LIMIT));
            default -> List.of();
        };
    }

    /** A blank aspect for this head (all dark). */
    public TrainSignalAspect blankAspect(String name, int limit) {
        Mode[] modes = new Mode[lenses.length];
        java.util.Arrays.fill(modes, Mode.OFF);
        return new TrainSignalAspect(name, 0, 0, modes, this == FLARESLEY ? Colours.FLARESLEY_CLASSIC.clone() : new int[lenses.length], limit);
    }
}
