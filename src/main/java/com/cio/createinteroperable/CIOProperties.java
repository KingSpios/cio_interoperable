package com.cio.createinteroperable;

import com.cio.createinteroperable.telephone.TelephoneRedstone;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlock;
import com.cio.createinteroperable.telephone.cpg.CpgTelephoneBlock;
import com.cio.createinteroperable.telephone.interop.TelephoneBlock;
import com.cio.createinteroperable.thermal.aircon.AirconMotorAssembly;
import com.cio.createinteroperable.thermal.aircon.AirconMotorTopBlock;
import com.cio.createinteroperable.thermal.aircon.cpg.AirconMotorBottomBlock;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

/**
 * Blockstate properties shared identically across all 6 positions of an
 * assembled Interoperable Transformer (2 tall x 3 long: PG column, core
 * column, CEE column). Defined once here — like vanilla's own shared
 * BlockStateProperties.FACING — rather than duplicated per Block class,
 * since InteroperableAssembly needs to read/write the same property
 * instances regardless of which of the 3 assembled Block classes it's
 * touching.
 */
public class CIOProperties {
    /**
     * The horizontal direction from the core column toward the PG column.
     * The CEE column is always the opposite direction. This single property
     * fully encodes orientation (4 possible horizontal rotations) since,
     * unlike Power Grid's Medium Transformer, our two ends are NOT
     * interchangeable — we can't just try "both axes" and take whichever
     * fits, we need to know specifically which end is which.
     */
    public static final DirectionProperty PG_FACING = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

    /**
     * false = bottom row (the functional row: real PG terminals / real CEE
     * node / core). true = top row (a non-functional cap on the PG and CEE
     * columns, a plain second core piece on the middle column) — purely
     * structural/visual, present only so the assembled shape reads as a
     * 2-tall panel like Power Grid's own Medium Transformer.
     */
    public static final BooleanProperty TOP = BooleanProperty.create("top");

    /**
     * Grid Coupler ({@code double_coupler}) mounted upside down under a ceiling: the model,
     * nubs, needles, slider and outline are all turned 180&deg; about X before the
     * {@link #PG_FACING} turn (see {@code InteroperableDoubleCouplerBlock#orient}).
     */
    public static final BooleanProperty HANGING = BooleanProperty.create("hanging");

    /**
     * Shared by all three Telephone blocks ({@link TelephoneBlock},
     * {@link CpgTelephoneBlock}, {@link CeeTelephoneBlock}) — true exactly
     * while that phone is on an answered, ongoing call, which is when it emits
     * a redstone signal (see {@link TelephoneRedstone}). Carried on the
     * blockstate rather than read off the BlockEntity so the signal survives
     * client sync and chunk reload with no BE lookup in the redstone hooks.
     * Deliberately NOT listed in any of the telephone blockstate JSONs — an
     * unmentioned property is a wildcard there, so it needs no model changes
     * (same trick the telephone's own {@code wire_lock} already relies on).
     */
    public static final BooleanProperty CALL_ACTIVE = BooleanProperty.create("call_active");

    /**
     * Shared by {@link AirconMotorBottomBlock} (Power Grid), the CEE-wired
     * {@code CeeAirconMotorBottomBlock}, and {@link AirconMotorTopBlock} —
     * true once wrench-paired with its vertical partner (top &lt;-&gt;
     * bottom, always exactly 1 block apart). One shared instance so
     * {@link AirconMotorAssembly} can read/write it on whichever bottom
     * variant it happens to be pairing without needing to know (or
     * reference) which concrete Block class — and therefore which
     * electrical backend — that bottom actually is.
     */
    public static final BooleanProperty AIRCON_ASSEMBLED = BooleanProperty.create("assembled");

    /**
     * An Aircon Motor that is a follower in a line of motors ({@code thermal.AirconLine}): the line's lead motor
     * powers it, so its model has no pins and it draws nothing itself.
     */
    public static final BooleanProperty AIRCON_LINKED = BooleanProperty.create("linked");

    /** The Aircon Motor's supply air leaves through its east face (model frame) instead of its west face; moves the tab. */
    public static final BooleanProperty AIRCON_SUPPLY_EAST = BooleanProperty.create("supply_east");

    /**
     * The air at this block's tab is hot: the motor's supply tab while it heats, a Heating Inverter's port tab while
     * hot air passes it. Turns the tab from blue to red.
     */
    public static final BooleanProperty AIRCON_HOT = BooleanProperty.create("hot");

    /** An upper layer of a vertical HVAC stack: no pins, no pipe ports, a grate where the pipe opening was. */
    public static final BooleanProperty AIRCON_STACKED = BooleanProperty.create("stacked");

    /** The HVAC unit's casing finish by tier: 0 standard white, 1 Premium industrial grey, 2 Commercial dark grey. */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty AIRCON_FINISH =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("finish", 0, 2);

    /** An Aircon Venter shut by hand: it neither takes nor blows air, its grille is drawn closed. */
    public static final BooleanProperty VENTER_CLOSED = BooleanProperty.create("closed");
}
