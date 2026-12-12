package com.cio.createinteroperable.letterino;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.letterino.LetterinoGlow.Power;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Locale;

/**
 * One Letterino's block entity. A <b>row</b> (chain) of up to 32 blocks shares one supply and is cut
 * into <b>panels</b> ({@link LetterinoPanels}), each with its own {@link LetterinoSettings}: every
 * block keeps a copy of its panel's, the panel's leftmost block is that panel's master, and each block
 * carries its own "a panel starts here" mark ({@link #cut}). The row's leftmost block (the <b>head</b>)
 * runs the row: every 5 ticks it reads the voltage each member's pins measured, decides the row's
 * {@link Power} state, shares the load of the lit panels among the members that are actually wired (so
 * connecting any one block powers them all), and writes each member its panel's settings, place,
 * headroom, switch state and animation clock.
 *
 * <p>Electrical model: {@link #WATTS} per block as a constant-power load while the chain is lit
 * (the grid side: CEE {@code LetterinoDevice}, Power Grid {@code CpgLetterinoBlockEntity}); the chain is dark under {@link #MIN_VOLTS}, browns out up to
 * {@link #FULL_VOLTS}, runs fully to {@link #MAX_VOLTS}, and switches itself off above that.</p>
 */
public class LetterinoBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
    public static final double WATTS = 20.0;
    // Voltages follow the grid standard's mains centre (com.cio.createinteroperable.grid.GridStandard): x1 / x2 / x2.5;
    // under a standard the over-voltage cut-off narrows from 4x to 1.5x the centre.
    public static final double MIN_VOLTS = com.cio.createinteroperable.grid.GridStandard.mains(89.0);
    /** Full brightness from 2 V under the rating (118 / 238 / 298 V), so a supply sagging a little under load is not a brownout. */
    public static final double FULL_VOLTS = com.cio.createinteroperable.grid.GridStandard.mains(120.0) - 2.0;
    public static final double MAX_VOLTS = com.cio.createinteroperable.grid.GridStandard.mainsMax(480.0);

    /** A block that was fed stays fed down to this, so a supply sagging under its own load does not flicker. */
    private static final double STAY_VOLTS = com.cio.createinteroperable.grid.GridStandard.mains(85.0);

    private final LetterinoSettings settings = new LetterinoSettings();
    private int tickCount;
    private boolean adopted;

    // chain, from block states (both sides)
    private int index;
    private int length = 1;
    private int headroom = 1;
    private boolean chainKnown;

    // panel (server: the mark is this block's own; the place is written by the row's head, synced)
    /** A panel starts at this block (ignored on a row's first block, which always starts one). */
    private boolean cut;
    private int panelIndex;
    private int panelLength = 1;
    private boolean panelKnown;

    // power (written by the head, synced)
    private Power power = Power.OFF;
    /** Head only, server: the row's supply state, whatever its panels' switches say (keeps the hysteresis). */
    private Power rowPower = Power.OFF;
    private float chainVolts;
    private int fedCount;
    private boolean fed;
    /** Held dark by the sign's ON / night / day / OFF switch, whatever the voltage. */
    private boolean held;

    // animation clock, synced: phase(now) = animBase + (now - animBaseTime) * animRate; rate 0 = frozen
    private double animBase;
    private long animBaseTime;
    private float animRate;

    // device side (server only)
    private volatile double volts;
    private volatile double loadWatts;

    public LetterinoBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    // --- read by the renderer and the screen -----------------------------------------------------

    public LetterinoSettings settings() {
        return settings;
    }

    public int chainIndex() {
        return index;
    }

    public int chainLength() {
        return length;
    }

    /** This block's place in its panel (0 = the panel's leftmost block). */
    public int panelIndex() {
        return panelKnown ? panelIndex : index;
    }

    /** How many blocks the panel holding this block has. */
    public int panelLength() {
        return panelKnown ? panelLength : length;
    }

    /** The panel's first block, counted from the row's left end. */
    public int panelStart() {
        return index - panelIndex();
    }

    public int headroom() {
        return headroom;
    }

    public Power power() {
        return power;
    }

    public float chainVolts() {
        return chainVolts;
    }

    public boolean held() {
        return held;
    }

    public int fedCount() {
        return fedCount;
    }

    /** Animation phase in ticks at game time {@code now}: advances at the sign's speed while powered, frozen otherwise. */
    public double phase(double now) {
        return animBase + (now - animBaseTime) * animRate;
    }

    // --- read by the device ------------------------------------------------------------------------

    public double loadWatts() {
        return loadWatts;
    }

    public void measured(double volts) {
        this.volts = volts;
    }

    // --- ticking ------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (level == null) {
            return;
        }
        if (!chainKnown || tickCount % 10 == 0) {
            refreshChain();
        }
        if (!level.isClientSide) {
            if (!adopted) {
                adopt();
            }
            if (index == 0 && (tickCount % 5 == 0)) {
                distribute();
            }
            if (tickCount % 5 == 2) {
                syncPlate();
            }
        }
        tickCount++;
    }

    /** Server: the blockstate's PLATE follows this block's panel setting (the model leaves the plate out when hidden). */
    private void syncPlate() {
        BlockState state = getBlockState();
        boolean show = !settings.hidePlate;
        if (state.getBlock() instanceof Letterino.Sign && state.getValue(Letterino.PLATE) != show) {
            level.setBlock(worldPosition, state.setValue(Letterino.PLATE, show), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }

    private Letterino.Chain chain() {
        return Letterino.chain(level, worldPosition, getBlockState());
    }

    private void refreshChain() {
        Letterino.Chain chain = chain();
        chainKnown = true;
        if (chain.index() != index || chain.length() != length) {
            index = chain.index();
            length = chain.length();
            if (!level.isClientSide) {
                notifyUpdate();
            }
        }
    }

    /**
     * A block placed next to a row joins it and takes its looks: the panel on its left, as text reads
     * (or on its right when it is placed at the row's left end). After a <em>locked</em> panel's last
     * block it starts a free panel of its own instead, still on the row's power.
     */
    private void adopt() {
        adopted = true;
        Letterino.Chain chain = chain();
        LetterinoBlockEntity left = neighbour(worldPosition.relative(chain.right().getOpposite()));
        LetterinoBlockEntity right = neighbour(worldPosition.relative(chain.right()));
        if (left != null) {
            settings.set(left.settings);
            if (left.settings.locked && left.panelKnown && left.panelIndex == left.panelLength - 1) {
                cut = true;
                settings.locked = false;
            }
            notifyUpdate();
        } else if (right != null) {
            settings.set(right.settings);
            notifyUpdate();
        }
    }

    private LetterinoBlockEntity neighbour(BlockPos near) {
        if (level.hasChunkAt(near) && level.getBlockEntity(near) instanceof LetterinoBlockEntity other
                && Letterino.sameSign(other.getBlockState(), getBlockState())) {
            return other;
        }
        return null;
    }

    /** This block's row by index, left to right; null where a block entity is not loaded (this one is among them). */
    private LetterinoBlockEntity[] row(Letterino.Chain chain) {
        LetterinoBlockEntity[] row = new LetterinoBlockEntity[chain.length()];
        for (int i = 0; i < chain.length(); i++) {
            BlockPos p = chain.head().relative(chain.right(), i);
            if (level.hasChunkAt(p) && level.getBlockEntity(p) instanceof LetterinoBlockEntity be) {
                row[i] = be;
            }
        }
        return row;
    }

    /** The row's panel-start marks (an unloaded block has none). */
    private static boolean[] cuts(LetterinoBlockEntity[] row) {
        boolean[] cuts = new boolean[row.length];
        for (int i = 1; i < row.length; i++) {
            cuts[i] = row[i] != null && row[i].cut;
        }
        return cuts;
    }

    /** Head only: decide the row's state, share the load, push every panel's settings to its members. */
    private void distribute() {
        Letterino.Chain chain = chain();
        LetterinoBlockEntity[] row = row(chain);
        List<LetterinoPanels.Panel> panels = LetterinoPanels.split(cuts(row));

        double best = 0;
        boolean over = false;
        int feeds = 0;
        for (LetterinoBlockEntity m : row) {
            if (m == null) {
                continue;
            }
            double v = m.volts;
            best = Math.max(best, v);
            over |= v > MAX_VOLTS;
            if (v >= (m.fed ? STAY_VOLTS : MIN_VOLTS)) {
                feeds++;
            }
        }
        Power state = over ? Power.OVER : best < (rowPower.lit() ? STAY_VOLTS : MIN_VOLTS) ? Power.OFF
                : best < FULL_VOLTS ? Power.BROWN : Power.ON;
        rowPower = state;

        // each panel's own switch (ON / night / day / OFF) may hold it dark; only lit panels draw power
        boolean night = isNight(level);
        int litBlocks = 0;
        for (LetterinoPanels.Panel p : panels) {
            LetterinoBlockEntity master = row[p.start()];
            if (master != null && master.settings.sw.allows(night)) {
                litBlocks += p.length();
            }
        }
        double share = state.lit() && feeds > 0 ? WATTS * litBlocks / feeds : 0;

        long now = level.getGameTime();
        for (LetterinoPanels.Panel p : panels) {
            LetterinoBlockEntity master = row[p.start()];
            if (master == null) {
                continue;  // its settings are not loaded: its members keep what they have
            }
            boolean held = !master.settings.sw.allows(night);
            Power shown = held ? Power.OFF : state;
            int headroomNow = headroomAbove(row, p);
            float rate = shown.lit() ? 0.5F * master.settings.speed : 0F;
            if (rate != master.animRate) {
                master.animBase = master.phase(now);
                master.animBaseTime = now;
                master.animRate = rate;
            }
            LetterinoSettings looks = master.settings.copy();
            for (int i = p.start(); i < p.end(); i++) {
                LetterinoBlockEntity m = row[i];
                if (m == null) {
                    continue;
                }
                boolean isFed = state.lit() && m.volts >= (m.fed ? STAY_VOLTS : MIN_VOLTS);
                m.loadWatts = isFed ? share : 0;
                m.accept(shown, (float) best, feeds, isFed, headroomNow, looks, master.animBase, master.animBaseTime,
                        master.animRate, held, i - p.start(), p.length());
            }
        }
    }

    /** Night by the world clock; a dimension without a day cycle counts as night. */
    private static boolean isNight(net.minecraft.world.level.Level level) {
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasFixedTime()) {
            return true;
        }
        long t = level.getDayTime() % 24000L;
        return t >= 13000L && t < 23000L;
    }

    /**
     * 1 plus the free rows above the whole panel (at most 2): how tall its lettering can be. "Above" is
     * where the letters' tops point: up on a row, sideways on a column, down under an upside-down
     * hanging sign (an upright hanging sign usually has its ceiling there).
     */
    private int headroomAbove(LetterinoBlockEntity[] row, LetterinoPanels.Panel panel) {
        net.minecraft.core.Direction up = Letterino.textUp(getBlockState());
        int rows = 0;
        for (int r = 1; r <= 2; r++) {
            boolean free = true;
            for (int i = panel.start(); i < panel.end() && free; i++) {
                if (row[i] == null) {
                    free = false;
                    break;
                }
                BlockPos p = row[i].worldPosition.relative(up, r);
                if (!level.hasChunkAt(p) || !(level.getBlockState(p).isAir() || level.getBlockState(p).canBeReplaced())) {
                    free = false;
                }
            }
            if (!free) {
                break;
            }
            rows = r;
        }
        return 1 + rows;
    }

    private void accept(Power state, float chainVolts, int fedCount, boolean fed, int headroom, LetterinoSettings master,
                        double base, long baseTime, float rate, boolean held, int panelIndex, int panelLength) {
        boolean changed = state != power || fedCount != this.fedCount || fed != this.fed || headroom != this.headroom
                || Math.abs(chainVolts - this.chainVolts) > 1.5F || base != animBase || baseTime != animBaseTime || rate != animRate || held != this.held
                || !panelKnown || panelIndex != this.panelIndex || panelLength != this.panelLength;
        this.panelKnown = true;
        this.panelIndex = panelIndex;
        this.panelLength = panelLength;
        if (!settings.equals(master)) {
            settings.set(master);
            changed = true;
        }
        this.power = state;
        this.chainVolts = chainVolts;
        this.fedCount = fedCount;
        this.fed = fed;
        this.headroom = headroom;
        this.animBase = base;
        this.animBaseTime = baseTime;
        this.animRate = rate;
        this.held = held;
        if (changed) {
            notifyUpdate();
        }
    }

    /**
     * Server: a player's edit (already clamped) of the panel holding this block. A locked panel is set
     * to {@code length} blocks (its end marked, marks inside it cleared); a freed one runs to the row's
     * end. The new settings go to every block of the panel as it now stands, then the row's head
     * redistributes at once so the change shows without waiting for its next round.
     */
    public void applySettings(LetterinoSettings next, int length) {
        if (level == null || level.isClientSide) {
            return;
        }
        Letterino.Chain chain = chain();
        LetterinoBlockEntity[] row = row(chain);
        int at = chain.index();
        boolean[] before = cuts(row);
        boolean[] after = next.locked ? LetterinoPanels.lock(before, at, length) : LetterinoPanels.unlock(before, at);
        for (int i = 1; i < row.length; i++) {
            if (row[i] != null && row[i].cut != after[i]) {
                row[i].cut = after[i];
                row[i].setChanged();
            }
        }
        LetterinoPanels.Panel panel = LetterinoPanels.containing(after, at);
        for (int i = panel.start(); i < panel.end(); i++) {
            LetterinoBlockEntity m = row[i];
            if (m != null) {
                m.settings.set(next);
                m.adopted = true;
                m.syncPlate();
                m.notifyUpdate();
            }
        }
        if (row.length > 0 && row[0] != null) {
            row[0].distribute();
        }
    }

    /**
     * Server: turn this chain's reading order round (a column between top-down and bottom-up, a hanging
     * sign between upright and upside down). Every member gets the new mount; the panel marks move so
     * the same blocks keep forming the same panels (the chain's head is now its other end); every panel
     * but the new last one is locked, since only a row's last panel may be free.
     */
    public void applyMount(Letterino.Mount next) {
        if (level == null || level.isClientSide) {
            return;
        }
        BlockState mine = getBlockState();
        Letterino.Mount now = mine.getValue(Letterino.MOUNT);
        if (next == now || now.reversed() != next) {
            return;
        }
        Letterino.Chain chain = chain();
        LetterinoBlockEntity[] row = row(chain);
        boolean[] marks = LetterinoPanels.reverse(cuts(row));
        List<LetterinoPanels.Panel> oldPanels = LetterinoPanels.split(cuts(row));
        for (int i = 0; i < row.length; i++) {
            if (row[i] == null) {
                continue;
            }
            row[i].cut = marks[i];
            BlockPos p = row[i].worldPosition;
            level.setBlock(p, level.getBlockState(p).setValue(Letterino.MOUNT, next), net.minecraft.world.level.block.Block.UPDATE_ALL);
        }
        // the old first panel is the new last: every other panel must be locked
        for (int k = 1; k < oldPanels.size(); k++) {
            LetterinoPanels.Panel p = oldPanels.get(k);
            for (int i = p.start(); i < p.end(); i++) {
                if (row[i] != null) {
                    row[i].settings.locked = true;
                }
            }
        }
        LetterinoBlockEntity head = null;
        for (LetterinoBlockEntity m : row) {
            if (m != null) {
                m.refreshChain();
                m.panelKnown = false;
                m.setChanged();
                m.notifyUpdate();
                if (m.index == 0) {
                    head = m;
                }
            }
        }
        if (head != null) {
            head.distribute();
        }
    }

    // --- goggles ------------------------------------------------------------------------------

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        Lang.translate("letterino.goggles.title").forGoggles(tooltip);
        Lang.translate(held ? "letterino.goggles.state.held" : "letterino.goggles.state." + power.name().toLowerCase(Locale.ROOT))
                .style(power == Power.ON ? ChatFormatting.GREEN : power == Power.BROWN ? ChatFormatting.GOLD
                        : power == Power.OVER ? ChatFormatting.RED : ChatFormatting.GRAY)
                .forGoggles(tooltip);
        if (power != Power.OFF || chainVolts > 1) {
            Lang.translate("letterino.goggles.volts", Math.round(chainVolts)).style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
        }
        Lang.translate("letterino.goggles.chain", index + 1, length).style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
        if (panelLength() < length) {
            Lang.translate("letterino.goggles.panel", panelStart() + 1, panelStart() + panelLength()).style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
        }
        if (isPlayerSneaking) {
            Lang.translate("letterino.goggles.font", Lang.component(settings.font.key())).style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
            Lang.translate("letterino.goggles.wired", fedCount).style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
            Lang.translate("letterino.goggles.draw", Math.round(WATTS * length)).style(ChatFormatting.GRAY).forGoggles(tooltip, 1);
        } else {
            Lang.translate("tooltip.hold_sneak").style(ChatFormatting.DARK_GRAY).forGoggles(tooltip);
        }
        return true;
    }

    // --- NBT ----------------------------------------------------------------------------------

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        settings.write(tag);
        tag.putBoolean("Adopted", adopted || clientPacket);
        tag.putBoolean("Cut", cut);
        if (clientPacket) {
            tag.putBoolean("PanelKnown", panelKnown);
            tag.putInt("PanelIndex", panelIndex);
            tag.putInt("PanelLength", panelLength);
            tag.putInt("Index", index);
            tag.putInt("Length", length);
            tag.putInt("Headroom", headroom);
            tag.putInt("Power", power.ordinal());
            tag.putFloat("ChainVolts", chainVolts);
            tag.putInt("Fed", fedCount);
            tag.putBoolean("IsFed", fed);
            tag.putBoolean("Held", held);
            tag.putDouble("AnimBase", animBase);
            tag.putLong("AnimTime", animBaseTime);
            tag.putFloat("AnimRate", animRate);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        settings.read(tag);
        adopted = tag.getBoolean("Adopted");
        cut = tag.getBoolean("Cut");
        if (clientPacket) {
            panelKnown = tag.getBoolean("PanelKnown");
            panelIndex = tag.getInt("PanelIndex");
            panelLength = Math.max(1, tag.getInt("PanelLength"));
            index = tag.getInt("Index");
            length = Math.max(1, tag.getInt("Length"));
            headroom = Math.max(1, tag.getInt("Headroom"));
            power = Power.values()[Math.max(0, Math.min(Power.values().length - 1, tag.getInt("Power")))];
            chainVolts = tag.getFloat("ChainVolts");
            fedCount = tag.getInt("Fed");
            fed = tag.getBoolean("IsFed");
            held = tag.getBoolean("Held");
            animBase = tag.getDouble("AnimBase");
            animBaseTime = tag.getLong("AnimTime");
            animRate = tag.getFloat("AnimRate");
        }
    }
}
