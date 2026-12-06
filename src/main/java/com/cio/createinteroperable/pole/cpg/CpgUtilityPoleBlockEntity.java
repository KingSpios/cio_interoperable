package com.cio.createinteroperable.pole.cpg;

import com.cio.createinteroperable.fairylights.FairyLightsKnots;
import com.cio.createinteroperable.fairylights.FairyLightsPower;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.pole.PoleLighting;
import com.cio.createinteroperable.pole.UtilityPoleBlock;
import com.cio.createinteroperable.pole.UtilityPoleFittings;
import com.cio.createinteroperable.pole.UtilityPoleLayout;
import com.cio.createinteroperable.pole.UtilityPoleSigns;
import com.cio.createinteroperable.pole.UtilityPoleNodes;
import com.cio.createinteroperable.pole.UtilityPoleRisers;
import com.cio.createinteroperable.pole.UtilityPoleSegment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.patryk3211.powergrid.PowerGrid;
import org.patryk3211.powergrid.collections.ModdedTags;
import org.patryk3211.powergrid.electricity.GlobalElectricNetworks;
import org.patryk3211.powergrid.electricity.base.ElectricBehaviour;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.base.IElectric;
import org.patryk3211.powergrid.electricity.base.IElectricEntity;
import org.patryk3211.powergrid.electricity.base.ITerminalPlacement;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.sim.SwitchedWire;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.patryk3211.powergrid.electricity.wire.BaseWireEntity;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The Power Grid pole's block entity, and its terminals. Power Grid asks a
 * block for its terminals by block state alone, which can't tell a fitted pin
 * from an empty slot; it asks the block entity first, though (as for its own
 * Circuit Board), so the terminals live here, where the layout is.
 *
 * <p>Every pole node of {@link UtilityPoleNodes} is a terminal at its fixed
 * place in {@link UtilityPoleNodes#POLE_IDS}, always present in the circuit
 * (an isolated junction node each, nothing inside joins them) but only
 * clickable, and only kept wired, while its pin is fitted:
 * {@link #dropLooseWires} drops the wires of a pin that comes off.</p>
 *
 * <p>A BASE's junction box adds its own link (see {@link UtilityPoleBlock}):
 * on each side a switch between the nubs below and above the fuse (terminals
 * 2 and 3), closed while the block is a BASE and the power lever is on. The
 * switches are always in the circuit and only flipped ({@link SwitchedWire#setState},
 * as Power Grid's own switches do) every tick from the block state. The top
 * nubs are the streetlighting pins ({@link PoleLighting}): a switched load of the
 * lamps drawing from them, their voltage published every tick.</p>
 *
 * <p>Built-in wire risers ({@link UtilityPoleRisers}): every riser pin is a terminal too,
 * after the pole's ({@link #RISER_TERMINAL}), clickable only while this block's section has
 * that pin. A riser's base joins each foot pin to the head pin of the same name on the
 * riser's top block with Power Grid's own entity-less wire
 * ({@link GlobalElectricNetworks#makeSimpleConnection}, as its string lights join their
 * bulbs), owned and re-checked here and never saved: made again after a load, when the top
 * moves or when either end's node is replaced, dropped when this block or the top goes.</p>
 */
public class CpgUtilityPoleBlockEntity extends ElectricBlockEntity implements IElectric, UtilityPoleFittings {
    /** The first riser pin's terminal; riser pins follow the pole's, in {@link UtilityPoleRisers#IDS} order. */
    static final int RISER_TERMINAL = UtilityPoleNodes.POLE_IDS.length;
    /**
     * A Fairy Lights knot tied to this pole: its two terminals, live (A) and neutral (B), at the knot
     * ({@code fairylights.cpg.FairyLightsPg}). They exist only while a knot hangs here and
     * "Enforce Fairy Lights hanging lights power need" is on; only a Power Grid cord reaches them
     * (one click on the knot), never a plain wire: the pole's hit test skips them.
     */
    public static final int FAIRY_LIGHTS_A = RISER_TERMINAL + UtilityPoleRisers.IDS.length, FAIRY_LIGHTS_B = FAIRY_LIGHTS_A + 1;
    private static final int TERMINALS = FAIRY_LIGHTS_B + 1;
    /** The knot is a 6 px cube in the middle of the block: A in its upper half, B in its lower. */
    private static final TerminalBoundingBox FAIRY_LIGHTS_A_BOX = new TerminalBoundingBox(Lang.component("fairy_lights.node.live"),
            5, 8, 5, 11, 11, 11).withOrigin(new Vec3(8, 9.5, 8));
    private static final TerminalBoundingBox FAIRY_LIGHTS_B_BOX = new TerminalBoundingBox(Lang.component("fairy_lights.node.neutral"),
            5, 5, 5, 11, 8, 11).withOrigin(new Vec3(8, 6.5, 8));
    /** By riser terminal - RISER_TERMINAL; the same for every segment and facing (the riser's side is in its id). */
    private static final TerminalBoundingBox[] RISER_BOXES = new TerminalBoundingBox[UtilityPoleRisers.IDS.length];
    /** How often (ticks) a riser base re-checks its links. */
    private static final int RISER_CHECK_TICKS = 4;
    /** Every pin fitted: what the click boxes are worked out against. */
    private static final UtilityPoleLayout FULL = new UtilityPoleLayout((1 << 4 * UtilityPoleLayout.MAX_CONNECTOR_PINS) - 1, 15);
    /** [segment][facing][terminal], null where that segment has no such pin. */
    private static final TerminalBoundingBox[][][] BOXES = new TerminalBoundingBox[UtilityPoleSegment.values().length][4][TERMINALS];
    /** The lever's switch while closed. */
    private static final float CONTACT_RESISTANCE = 0.01f;

    static {
        for (UtilityPoleSegment segment : UtilityPoleSegment.values()) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (int terminal = 0; terminal < RISER_TERMINAL; terminal++) {
                    int id = UtilityPoleNodes.POLE_IDS[terminal];
                    AABB box = UtilityPoleNodes.poleBox(segment, facing, FULL, id);
                    Vec3 node = UtilityPoleNodes.pole(segment, facing, FULL, id);
                    if (box != null && node != null) {
                        BOXES[segment.ordinal()][facing.get2DDataValue()][terminal] =
                                new TerminalBoundingBox(label(segment, id), box).withOrigin(node.scale(16));
                    }
                }
            }
        }
        for (int i = 0; i < RISER_BOXES.length; i++) {
            int id = UtilityPoleRisers.IDS[i];
            Component label = Lang.component(UtilityPoleRisers.isHead(id) ? "utility_pole.node.riser_head" : "utility_pole.node.riser_foot",
                    UtilityPoleRisers.pinName(id));
            RISER_BOXES[i] = new TerminalBoundingBox(label, UtilityPoleRisers.box(id)).withOrigin(UtilityPoleRisers.at(id).scale(16));
        }
    }

    private volatile UtilityPoleLayout layout = UtilityPoleLayout.EMPTY;
    private volatile UtilityPoleSigns signs = UtilityPoleSigns.EMPTY;
    @Nullable
    private volatile Block wood;
    /**
     * The lever's two switches, the lighting load and its pins' nodes, and how
     * many lamps it was last sized for. No initialisers: the first build runs
     * inside the superclass constructor, before they would, and they'd
     * overwrite what it set.
     */
    private SwitchedWire leverLeft, leverRight, lightingLoad;
    private IElectricNode lightingPin1, lightingPin2;
    private double loadLamps;
    /** The riser links this block holds as a riser's base, by side (2D data value); null where none. */
    @Nullable
    private RiserLink[] riserLinks;
    private int riserCheck;

    /** One riser's five foot-to-head wires, and the top block they reach. */
    private record RiserLink(BlockPos top, ElectricWire[] wires) {
    }

    public CpgUtilityPoleBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** The same names the CEE pole gives its nodes. */
    private static Component label(UtilityPoleSegment segment, int id) {
        return switch (segment) {
            case BASE -> PoleLighting.isLightingPin(id) ? Lang.component("utility_pole.node.streetlighting", id % 2 + 1)
                    : Lang.component(id % 2 == 0 ? "utility_pole.node.left" : "utility_pole.node.right", id / 2 + 1);
            case MID -> Lang.component("utility_pole.node.connector_pin", (id - 10) % 10 + 1);
            case TOP -> Lang.component("utility_pole.node.pole_mount");
        };
    }

    // --- Power Grid ---------------------------------------------------

    @Override
    public void buildCircuit(IElectricEntity.CircuitBuilder builder) {
        builder.setTerminalCount(TERMINALS);
        boolean closed = leverClosed(getBlockState());
        leverLeft = builder.connectSwitch(CONTACT_RESISTANCE, nub(builder, 1, false), nub(builder, 2, false), closed);
        leverRight = builder.connectSwitch(CONTACT_RESISTANCE, nub(builder, 1, true), nub(builder, 2, true), closed);
        lightingPin1 = builder.terminalNode(UtilityPoleNodes.poleTerminal(PoleLighting.PIN_1));
        lightingPin2 = builder.terminalNode(UtilityPoleNodes.poleTerminal(PoleLighting.PIN_2));
        lightingLoad = builder.connectSwitch((float) PoleLighting.loadResistance(1), lightingPin1, lightingPin2, false);
        loadLamps = 0;
    }

    private static boolean isBase(BlockState state) {
        return state.hasProperty(UtilityPoleBlock.SEGMENT) && state.getValue(UtilityPoleBlock.SEGMENT) == UtilityPoleSegment.BASE;
    }

    /** The lever passes power: a BASE with its lever on. */
    private static boolean leverClosed(BlockState state) {
        return isBase(state) && state.hasProperty(UtilityPoleBlock.LEVER) && state.getValue(UtilityPoleBlock.LEVER);
    }

    @Override
    public void electricalTick() {
        super.electricalTick();
        if (!(level instanceof ServerLevel) || leverLeft == null) {
            return;
        }
        if (++riserCheck >= RISER_CHECK_TICKS) {
            riserCheck = 0;
            linkRisers();
        }
        BlockState state = getBlockState();
        boolean closed = leverClosed(state);
        leverLeft.setState(closed);
        leverRight.setState(closed);
        if (!isBase(state)) {
            lightingLoad.setState(false);
            return;
        }
        PoleLighting.publish(level, worldPosition, Math.abs(lightingPin1.getVoltage() - lightingPin2.getVoltage()));
        double lamps = PoleLighting.load(level, worldPosition);
        if (lamps != loadLamps) {
            loadLamps = lamps;
            if (lamps > 0) {
                lightingLoad.setResistance(PoleLighting.loadResistance(lamps));
            }
            lightingLoad.setState(lamps > 0);
        }
    }

    // --- Wire risers ---------------------------------------------------

    private static BlockWireEndpoint riserEndpoint(BlockPos pos, int id) {
        return new BlockWireEndpoint(pos, riserTerminal(id));
    }

    static int riserTerminal(int id) {
        for (int i = 0; i < UtilityPoleRisers.IDS.length; i++) {
            if (UtilityPoleRisers.IDS[i] == id) {
                return RISER_TERMINAL + i;
            }
        }
        throw new IllegalArgumentException("Not a riser pin: " + id);
    }

    /**
     * Keeps one link per riser whose base is this block: foot pin k here to head pin k on
     * the riser's top (a lone section links its own foot and head). A link whose top moved,
     * or whose wire lost its network or an end's node, is dropped and made again. A top on
     * the other grid's pole gets no link.
     */
    private void linkRisers() {
        UtilityPoleLayout layout = this.layout;
        if (riserLinks == null) {
            if (!layout.hasRisers()) {
                return;
            }
            riserLinks = new RiserLink[4];
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int s = side.get2DDataValue();
            UtilityPoleRisers.Section section = UtilityPoleRisers.section(level, worldPosition, layout, side);
            BlockPos top = section != null && section.foot ? UtilityPoleRisers.top(level, worldPosition, side) : null;
            if (top != null && !(UtilityPoleRisers.loadedBlockEntity(level, top) instanceof CpgUtilityPoleBlockEntity)) {
                top = null;
            }
            RiserLink link = riserLinks[s];
            if (link != null && (top == null || !top.equals(link.top()) || !intact(link, side))) {
                unlink(link);
                riserLinks[s] = link = null;
            }
            if (link == null && top != null) {
                riserLinks[s] = link(side, top);
            }
        }
    }

    @Nullable
    private RiserLink link(Direction side, BlockPos top) {
        ElectricWire[] wires = new ElectricWire[UtilityPoleRisers.PINS];
        try {
            for (int pin = 0; pin < UtilityPoleRisers.PINS; pin++) {
                BlockWireEndpoint foot = riserEndpoint(worldPosition, UtilityPoleRisers.foot(side, pin));
                BlockWireEndpoint head = riserEndpoint(top, UtilityPoleRisers.head(side, pin));
                if (!foot.isValid(level) || !head.isValid(level)) {
                    unlink(new RiserLink(top, wires));
                    return null;
                }
                wires[pin] = GlobalElectricNetworks.makeSimpleConnection(level, foot, head, CONTACT_RESISTANCE);
                if (wires[pin] == null) {
                    unlink(new RiserLink(top, wires));
                    return null;
                }
            }
        } catch (RuntimeException e) {
            PowerGrid.LOGGER.error("Create Interoperable: failed to link a wire riser at {}", worldPosition, e);
            unlink(new RiserLink(top, wires));
            return null;
        }
        return new RiserLink(top, wires);
    }

    private boolean intact(RiserLink link, Direction side) {
        for (int pin = 0; pin < UtilityPoleRisers.PINS; pin++) {
            ElectricWire wire = link.wires()[pin];
            if (wire.getNetwork() == null
                    || wire.getNode1() != riserEndpoint(worldPosition, UtilityPoleRisers.foot(side, pin)).getNode(level)
                    || wire.getNode2() != riserEndpoint(link.top(), UtilityPoleRisers.head(side, pin)).getNode(level)) {
                return false;
            }
        }
        return true;
    }

    private static void unlink(RiserLink link) {
        for (ElectricWire wire : link.wires()) {
            if (wire != null) {
                wire.remove();
            }
        }
    }

    /**
     * Unloaded or broken (Create calls this from its final {@code setRemoved}): this block's own links go, and a riser top here takes the links of
     * the bases below it with it (they make them again once a top is back).
     */
    @Override
    public void invalidate() {
        if (level instanceof ServerLevel) {
            if (riserLinks != null) {
                for (int s = 0; s < riserLinks.length; s++) {
                    if (riserLinks[s] != null) {
                        unlink(riserLinks[s]);
                        riserLinks[s] = null;
                    }
                }
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (!layout.hasRiser(side)) {
                    continue;
                }
                BlockPos at = worldPosition;
                // Never a loading read here: this runs while the chunk unloads (see UtilityPoleRisers.loadedBlockEntity).
                for (int i = 0; i < UtilityPoleRisers.MAX_RUN
                        && UtilityPoleRisers.loadedBlockEntity(level, at.below()) instanceof CpgUtilityPoleBlockEntity below
                        && below.layout().hasRiser(side); i++) {
                    at = at.below();
                    RiserLink link = below.riserLinks == null ? null : below.riserLinks[side.get2DDataValue()];
                    if (link != null && link.top().equals(worldPosition)) {
                        unlink(link);
                        below.riserLinks[side.get2DDataValue()] = null;
                    }
                }
            }
        }
        super.invalidate();
    }

    private static IElectricNode nub(IElectricEntity.CircuitBuilder builder, int level, boolean right) {
        return builder.terminalNode(UtilityPoleNodes.poleTerminal(UtilityPoleNodes.baseNub(level, right)));
    }

    @Override
    public int terminalCount() {
        return TERMINALS;
    }

    @Nullable
    @Override
    public ITerminalPlacement terminal(BlockState state, int index) {
        if (index < 0 || index >= TERMINALS || !state.hasProperty(UtilityPoleBlock.SEGMENT)) {
            return null;
        }
        if (index >= FAIRY_LIGHTS_A) {
            boolean knot = level != null && FairyLightsPower.requirePower() && FairyLightsKnots.hasKnot(level, worldPosition);
            return !knot ? null : index == FAIRY_LIGHTS_A ? FAIRY_LIGHTS_A_BOX : FAIRY_LIGHTS_B_BOX;
        }
        if (index >= RISER_TERMINAL) {
            int id = UtilityPoleRisers.IDS[index - RISER_TERMINAL];
            return level != null && UtilityPoleRisers.node(level, worldPosition, layout, id) != null ? RISER_BOXES[index - RISER_TERMINAL] : null;
        }
        UtilityPoleSegment segment = state.getValue(UtilityPoleBlock.SEGMENT);
        Direction facing = state.getValue(UtilityPoleBlock.FACING);
        if (UtilityPoleNodes.pole(segment, facing, layout, UtilityPoleNodes.POLE_IDS[index]) == null) {
            return null;
        }
        return BOXES[segment.ordinal()][facing.get2DDataValue()][index];
    }

    /** The pole's own pins only: a Fairy Lights knot's terminals take a cord, never a wire click. */
    @Override
    public int terminalIndexAt(BlockState state, Vec3 pos) {
        for (int i = 0; i < FAIRY_LIGHTS_A; i++) {
            ITerminalPlacement terminal = terminal(state, i);
            if (terminal != null && terminal.check(pos)) {
                return i;
            }
        }
        return -1;
    }

    @Nullable
    @Override
    public ITerminalPlacement terminalAt(BlockState state, Vec3 pos) {
        int index = terminalIndexAt(state, pos);
        return index < 0 ? null : terminal(state, index);
    }

    /** Every Power Grid wire, not only the light ones: poles carry the heavy lines too. */
    @Override
    public boolean accepts(ItemStack wireStack) {
        return wireStack.is(ModdedTags.Item.WIRES.tag);
    }

    /**
     * Drops (as items) the wires on terminals this block no longer has, for a
     * pin that came off or a segment that changed, and moves the rest to where
     * their pins are now (server).
     */
    public void dropLooseWires(BlockState state) {
        ElectricBehaviour behaviour = getElectricBehaviour();
        if (behaviour == null) {
            return;
        }
        Map<BlockWireEndpoint, Set<BaseWireEntity>> connections = behaviour.getConnections();
        List<BlockWireEndpoint> loose = new ArrayList<>();
        for (BlockWireEndpoint endpoint : connections.keySet()) {
            if (terminal(state, endpoint.getTerminal()) == null) {
                loose.add(endpoint);
            }
        }
        for (BlockWireEndpoint endpoint : loose) {
            for (BaseWireEntity wire : List.copyOf(connections.remove(endpoint))) {
                wire.endpointRemoved(endpoint);
            }
        }
        behaviour.refreshConnectionEntities();
    }

    // --- Fittings -----------------------------------------------------

    @Override
    public UtilityPoleLayout layout() {
        return layout;
    }

    @Override
    public void setLayout(UtilityPoleLayout layout) {
        if (!layout.equals(this.layout)) {
            this.layout = layout;
            notifyUpdate();
        }
    }

    @Override
    public UtilityPoleSigns signs() {
        return signs;
    }

    @Override
    public void setSigns(UtilityPoleSigns signs) {
        if (!signs.equals(this.signs)) {
            this.signs = signs;
            notifyUpdate();
        }
    }

    @Nullable
    @Override
    public Block wood() {
        return wood;
    }

    @Override
    public void setWood(@Nullable Block wood) {
        if (wood != this.wood) {
            this.wood = wood;
            notifyUpdate();
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        UtilityPoleFittings.save(tag, layout, signs, wood);
    }

    /** A synced change re-meshes the pole (and its extended arms next door): the block state alone doesn't change. */
    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        UtilityPoleLayout layoutBefore = layout;
        int signsBefore = signs.sides();
        Block woodBefore = wood;
        super.read(tag, registries, clientPacket);
        layout = UtilityPoleFittings.loadLayout(tag);
        signs = UtilityPoleFittings.loadSigns(tag);
        wood = UtilityPoleFittings.loadWood(tag);
        if (clientPacket && level != null && (!layoutBefore.equals(layout) || signsBefore != signs.sides() || !Objects.equals(woodBefore, wood))) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }
}
