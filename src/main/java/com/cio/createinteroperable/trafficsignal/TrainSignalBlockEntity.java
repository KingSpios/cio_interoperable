package com.cio.createinteroperable.trafficsignal;

import com.cio.createinteroperable.trafficsignal.SignalLang;
import com.cio.createinteroperable.api.computer.ComputerLinkApi;
import com.cio.createinteroperable.trafficsignal.TrafficSignalBlockEntity.Mode;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A train signal's controller (Flaresley, Searchsley, Topsley and Crossingsley heads, see {@link TrainSignalHead}). The aspect shown comes from its {@link Source mode}:
 *
 * <ul>
 *   <li><b>Redstone</b>: the power of the nearest redstone dust straight below, up to
 *   {@link #scanRange()} blocks down (1-15); with none, the redstone fed into the signal itself.
 *   The first aspect whose range holds that strength is shown.</li>
 *   <li><b>Create</b>: the nearest Create train signal straight below, in the same range, read as a
 *   strength ({@link #CREATE_GREEN} / {@link #CREATE_YELLOW} / {@link #CREATE_RED}) and matched the
 *   same way. None found: dark.</li>
 *   <li><b>Manual</b>: the aspect picked on the screen, for testing.</li>
 *   <li><b>Computer</b>: the aspect a computer on the data pin set, by name or number.</li>
 *   <li><b>TPS</b> (a Searchsley or Topsley paired with a TPS Signal monitor, {@link TpsleyBlock}, right above or
 *   below it): the server's ticks per second ({@link ServerTps}) as a whole number, matched against the
 *   aspects' ranges (0-20). The monitor shows that number whatever the mode, while the signal has power.</li>
 * </ul>
 *
 * <p>Aspects ({@link TrainSignalAspect}, up to {@link #MAX_ASPECTS}) are checked in list order. A head that
 * pairs with a TPS monitor keeps two sets, each with its own mode: the redstone set (redstone, Create, manual,
 * computer) and the TPS set (TPS, manual, computer). Pairing switches to the TPS set; taking the monitor away
 * switches back, both sets kept.</p>
 */
public class TrainSignalBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation, SignalHeadController {
    public enum Source {
        REDSTONE, CREATE, MANUAL, COMPUTER, TPS;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final int MAX_ASPECTS = 16;
    /** Create train signal states as redstone strengths. */
    public static final int CREATE_GREEN = 0, CREATE_YELLOW = 11, CREATE_RED = 15;
    private static final int SCAN_TICKS = 2;

    private final TrainSignalHead head;
    private static final Source[] REDSTONE_SOURCES = {Source.REDSTONE, Source.CREATE, Source.MANUAL, Source.COMPUTER};
    private static final Source[] TPS_SOURCES = {Source.TPS, Source.MANUAL, Source.COMPUTER};

    private final List<TrainSignalAspect> redstoneAspects = new ArrayList<>();
    private final List<TrainSignalAspect> tpsAspects = new ArrayList<>();
    private Source redstoneSource = Source.REDSTONE;
    private Source tpsSource = Source.TPS;
    /** Where the paired TPS monitor is: 1 above, -1 below, 0 none. */
    private int pairDy;
    private int scanRange = 8;
    private int manualIndex;
    private int computerIndex;
    /** The aspect shown, -1 = none (dark). */
    private int current = -1;

    // Readings (synced for the screen and goggles).
    /** Power of the dust found below, or the signal's own redstone input when none (dustDepth 0). */
    private int redstone;
    private int dustDepth;
    /** Create signal state ordinal (SignalState), -1 = none found. */
    private int createState = -1;
    private int createDepth;
    /** The server's TPS (while paired; synced for the monitor, the screen and goggles). */
    private double tps = 20.0;
    /** Seconds of real time the TPS is averaged over ({@link ServerTps#WINDOWS}). */
    private int tpsWindow = ServerTps.DEFAULT_WINDOW;

    // Device output.
    private boolean powered;
    private boolean brownout;
    private boolean poleFed;
    private double volts;
    private double watts;

    public TrainSignalBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, TrainSignalHead head) {
        super(type, pos, state);
        this.head = head;
        redstoneAspects.addAll(head.defaultAspects());
        tpsAspects.addAll(head.defaultTpsAspects());
    }

    public TrainSignalHead head() {
        return head;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(ComputerLinkApi.behaviour(this));
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide || level.getGameTime() % SCAN_TICKS != 0) {
            return;
        }
        int dy = findMonitor();
        boolean changed = false;
        if (dy != pairDy) {
            pairDy = dy;
            current = -1;
            changed = true;
            setChanged();
        }
        changed |= pairDy != 0 ? readTps() : scan();
        int next = switch (source()) {
            case TPS -> match(ServerTps.whole(tps));
            case REDSTONE -> match(redstone);
            case CREATE -> createState < 0 ? -1 : match(createStrength());
            case MANUAL -> valid(manualIndex);
            case COMPUTER -> valid(computerIndex);
        };
        if (next != current) {
            current = next;
            ComputerLinkApi.event(this, "train_signal_aspect", current < 0 ? "" : aspects().get(current).name(), current + 1);
            changed = true;
        }
        if (changed) {
            notifyUpdate();
        }
    }

    /** Reads the column below. True when a reading changed. */
    private boolean scan() {
        int newRedstone = -1, newDust = 0, newCreate = -1, newCreateDepth = 0;
        for (int d = 1; d <= scanRange; d++) {
            BlockPos at = worldPosition.below(d);
            if (!level.isLoaded(at)) {
                break;
            }
            BlockState state = level.getBlockState(at);
            if (newRedstone < 0 && state.getBlock() instanceof RedStoneWireBlock) {
                newRedstone = state.getValue(RedStoneWireBlock.POWER);
                newDust = d;
            }
            if (newCreate < 0 && level.getBlockEntity(at) instanceof SignalBlockEntity signal) {
                newCreate = signal.getState().ordinal();
                newCreateDepth = d;
            }
            if (newRedstone >= 0 && newCreate >= 0) {
                break;
            }
        }
        if (newRedstone < 0) {
            newRedstone = Math.max(level.getBestNeighborSignal(worldPosition), level.getBestNeighborSignal(worldPosition.above()));
        }
        boolean changed = newRedstone != redstone || newDust != dustDepth || newCreate != createState || newCreateDepth != createDepth;
        redstone = newRedstone;
        dustDepth = newDust;
        createState = newCreate;
        createDepth = newCreateDepth;
        return changed;
    }

    /** 1 when a TPS monitor sits right above, -1 right below, else 0 (and always 0 for heads that don't pair). */
    private int findMonitor() {
        if (!head.pairsWithTpsMonitor()) {
            return 0;
        }
        if (level.isLoaded(worldPosition.above()) && level.getBlockState(worldPosition.above()).getBlock() instanceof TpsleyBlock) {
            return 1;
        }
        if (level.isLoaded(worldPosition.below()) && level.getBlockState(worldPosition.below()).getBlock() instanceof TpsleyBlock) {
            return -1;
        }
        return 0;
    }

    /** Whether a TPS monitor is paired with this signal (its lamp follows the server's TPS). */
    public boolean isTpsPaired() {
        return pairDy != 0;
    }

    /** Where the paired monitor is: 1 above, -1 below, 0 none. */
    public int pairDy() {
        return pairDy;
    }

    /** The modes on offer now. */
    public Source[] sources() {
        return pairDy != 0 ? TPS_SOURCES : REDSTONE_SOURCES;
    }

    public boolean offers(Source source) {
        for (Source s : sources()) {
            if (s == source) {
                return true;
            }
        }
        return false;
    }

    /** The highest an aspect range goes now: 20 (whole TPS) while paired, else 15. */
    public int rangeLimit() {
        return pairDy != 0 ? TrainSignalHead.TPS_LIMIT : TrainSignalHead.REDSTONE_LIMIT;
    }

    /** Reads the server's TPS. True when the whole number (what the monitor shows) changed. */
    private boolean readTps() {
        if (level.getServer() == null) {
            return false;
        }
        double now = ServerTps.read(level.getServer(), tpsWindow);
        boolean changed = ServerTps.whole(now) != ServerTps.whole(tps);
        tps = now;
        return changed;
    }

    /** Seconds the TPS is averaged over. */
    public int tpsWindow() {
        return tpsWindow;
    }

    public void setTpsWindow(int seconds) {
        tpsWindow = ServerTps.clampWindow(seconds);
        setChanged();
        notifyUpdate();
    }

    /** The server's TPS as last read (while paired). */
    public double tps() {
        return tps;
    }

    private int createStrength() {
        return switch (SignalBlockEntity.SignalState.values()[createState]) {
            case GREEN -> CREATE_GREEN;
            case YELLOW -> CREATE_YELLOW;
            default -> CREATE_RED;
        };
    }

    private int match(int strength) {
        for (int i = 0; i < aspects().size(); i++) {
            if (aspects().get(i).matches(strength)) {
                return i;
            }
        }
        return -1;
    }

    private int valid(int index) {
        return index >= 0 && index < aspects().size() ? index : -1;
    }

    private boolean blinkOn() {
        return level == null || level.getGameTime() % TrafficSignalBlockEntity.BLINK_PERIOD < TrafficSignalBlockEntity.BLINK_PERIOD / 2;
    }

    @Override
    public int wantedLamps() {
        return current >= 0 && current < aspects().size() ? aspects().get(current).code(blinkOn()) : 0;
    }

    @Override
    public int lampCount(int lamps) {
        return head.lampCount(lamps);
    }

    @Override
    public void applyOutput(boolean powered, int lit, boolean brownout, double volts, double watts, boolean poleFed) {
        boolean changed = Math.abs(volts - this.volts) >= 1.0 || Math.abs(watts - this.watts) >= 0.5;
        boolean supplyFlipped = powered != this.powered;
        boolean flipped = supplyFlipped || brownout != this.brownout || poleFed != this.poleFed;
        this.powered = powered;
        this.brownout = brownout;
        this.poleFed = poleFed;
        this.volts = volts;
        this.watts = watts;
        if (level == null || level.isClientSide) {
            return;
        }
        // CEE ticks this device while its chunk is unloaded and the device may still hold this block entity:
        // any world read below would load the chunk synchronously (2026-12-13 spark: 21 % of the server thread).
        if (!level.isLoaded(worldPosition)) {
            return;
        }
        BlockState state = getBlockState();
        BlockState wanted = head.withLamps(state, lit, brownout);
        if (wanted != state && state.hasProperty(TrafficSignal.FACING)) {
            level.setBlock(worldPosition, wanted, Block.UPDATE_ALL);
        }
        BlockState top = level.getBlockState(worldPosition.above());
        if (head.twoBlocks && head.isTop(top)) {
            BlockState topWanted = head.withLamps(top, lit, brownout);
            if (topWanted != top) {
                level.setBlock(worldPosition.above(), topWanted, Block.UPDATE_ALL);
            }
        }
        if (supplyFlipped) {
            ComputerLinkApi.event(this, "train_signal_power", powered);
        }
        if (changed && level.getGameTime() % 10 == 0 || flipped) {
            notifyUpdate();
        }
    }

    // --- settings (screen, computer, a future remote controller) ---

    /** The aspect set in use: the TPS set while paired, else the redstone set. */
    public List<TrainSignalAspect> aspects() {
        return pairDy != 0 ? tpsAspects : redstoneAspects;
    }

    public Source source() {
        return pairDy != 0 ? tpsSource : redstoneSource;
    }

    private void putSource(Source source) {
        if (pairDy != 0) {
            tpsSource = source;
        } else {
            redstoneSource = source;
        }
    }

    public void setSource(Source source) {
        if (!offers(source)) {
            return;
        }
        putSource(source);
        setChanged();
        notifyUpdate();
    }

    public int scanRange() {
        return scanRange;
    }

    public void setScanRange(int range) {
        scanRange = Math.max(1, Math.min(15, range));
        setChanged();
        notifyUpdate();
    }

    /** The aspect shown, -1 when dark. */
    public int current() {
        return current;
    }

    public int manualIndex() {
        return manualIndex;
    }

    /** Shows aspect {@code index} in manual mode (the screen's test button). */
    public void showManual(int index) {
        if (index >= 0 && index < aspects().size()) {
            manualIndex = index;
            putSource(Source.MANUAL);
            setChanged();
            notifyUpdate();
        }
    }

    /** Shows aspect {@code index} in computer mode (a computer, or later a remote controller). */
    public void showComputer(int index) {
        if (index >= 0 && index < aspects().size()) {
            computerIndex = index;
            putSource(Source.COMPUTER);
            setChanged();
            notifyUpdate();
        }
    }

    /** The aspect named {@code name} (case-insensitive), or -1. */
    public int indexOf(String name) {
        for (int i = 0; i < aspects().size(); i++) {
            if (aspects().get(i).name().equalsIgnoreCase(name.strip())) {
                return i;
            }
        }
        return -1;
    }

    public int redstone() {
        return redstone;
    }

    public int dustDepth() {
        return dustDepth;
    }

    /** The Create signal state found below (RED, YELLOW, GREEN, INVALID as 0-3), -1 when none. */
    public int createState() {
        return createState;
    }

    public int createDepth() {
        return createDepth;
    }

    public boolean isPowered() {
        return powered;
    }

    public boolean isBrownout() {
        return brownout;
    }

    public boolean isPoleFed() {
        return poleFed;
    }

    public double volts() {
        return volts;
    }

    public double watts() {
        return watts;
    }

    /** Applies one edit from the screen ({@link TrainSignalEditPacket}). */
    void edit(int op, int index, int value, String text) {
        List<TrainSignalAspect> aspects = aspects();
        boolean inRange = index >= 0 && index < aspects.size();
        switch (op) {
            case TrainSignalEditPacket.NAME -> {
                if (inRange) {
                    aspects.get(index).setName(text);
                }
            }
            case TrainSignalEditPacket.MIN -> {
                if (inRange) {
                    aspects.get(index).setMin(value);
                }
            }
            case TrainSignalEditPacket.MAX -> {
                if (inRange) {
                    aspects.get(index).setMax(value);
                }
            }
            case TrainSignalEditPacket.LAMP -> {
                int lamp = value / 3, mode = value % 3;
                if (inRange && lamp >= 0 && lamp < head.lensCount() && mode >= 0) {
                    aspects.get(index).setLamp(lamp, Mode.values()[mode]);
                }
            }
            case TrainSignalEditPacket.COLOUR -> {
                int lens = value / 16, colour = value % 16;
                if (inRange && lens >= 0 && lens < head.lensCount() && colour < head.colours(lens).length) {
                    aspects.get(index).setColour(lens, colour);
                }
            }
            case TrainSignalEditPacket.ADD -> {
                if (aspects.size() < MAX_ASPECTS) {
                    aspects.add(head.blankAspect("aspect_" + (aspects.size() + 1), rangeLimit()));
                }
            }
            case TrainSignalEditPacket.DUPLICATE -> {
                if (inRange && aspects.size() < MAX_ASPECTS) {
                    aspects.add(index + 1, aspects.get(index).copy());
                }
            }
            case TrainSignalEditPacket.REMOVE -> {
                if (inRange) {
                    aspects.remove(index);
                }
            }
            case TrainSignalEditPacket.MOVE_UP -> {
                if (inRange && index > 0) {
                    aspects.add(index - 1, aspects.remove(index));
                }
            }
            case TrainSignalEditPacket.MOVE_DOWN -> {
                if (inRange && index < aspects.size() - 1) {
                    aspects.add(index + 1, aspects.remove(index));
                }
            }
            case TrainSignalEditPacket.SOURCE -> {
                if (value >= 0 && value < Source.values().length && offers(Source.values()[value])) {
                    putSource(Source.values()[value]);
                }
            }
            case TrainSignalEditPacket.RANGE -> scanRange = Math.max(1, Math.min(15, value));
            case TrainSignalEditPacket.SHOW -> showManual(index);
            case TrainSignalEditPacket.TPS_WINDOW -> tpsWindow = ServerTps.clampWindow(value);
            default -> {
            }
        }
        setChanged();
        notifyUpdate();
    }

    // --- goggles ---

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ").append(getBlockState().getBlock().getName()).withStyle(ChatFormatting.WHITE));
        MutableComponent supply;
        ChatFormatting colour;
        if (volts > TrafficSignalDevice.MAX_VOLTS) {
            supply = SignalLang.component("traffic_signal.goggles.overvoltage", Math.round(volts), (int) TrafficSignalDevice.MAX_VOLTS);
            colour = ChatFormatting.RED;
        } else if (!powered) {
            supply = SignalLang.component("traffic_signal.goggles.no_power", Math.round(volts), (int) TrafficSignalDevice.BROWN_VOLTS);
            colour = ChatFormatting.RED;
        } else if (brownout) {
            supply = SignalLang.component("traffic_signal.goggles.brownout", Math.round(volts), Math.round(watts), (int) TrafficSignalDevice.FULL_VOLTS);
            colour = ChatFormatting.GOLD;
        } else {
            supply = SignalLang.component("traffic_signal.goggles.powered", Math.round(volts), Math.round(watts));
            colour = ChatFormatting.GREEN;
        }
        tooltip.add(line(supply).withStyle(colour));
        if (poleFed) {
            tooltip.add(line(SignalLang.component("traffic_signal.goggles.pole_fed")).withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(line(SignalLang.component("train_signal.goggles.aspect", aspectLabel(current),
                SignalLang.component("train_signal.source." + source().key()))).withStyle(ChatFormatting.AQUA));
        tooltip.add(line(pairDy != 0 ? tpsLine() : readingLine(source() == Source.CREATE)).withStyle(ChatFormatting.GRAY));
        return true;
    }

    /** An aspect's name, or "dark". */
    public Component aspectLabel(int index) {
        if (index < 0 || index >= aspects().size()) {
            return SignalLang.component("train_signal.aspect.none");
        }
        String name = aspects().get(index).name();
        return name.isEmpty() ? SignalLang.component("train_signal.aspect.unnamed", index + 1) : Component.literal(name);
    }

    /** What the signal reads below it: Create's signal, or the redstone. */
    public MutableComponent readingLine(boolean create) {
        if (create) {
            if (createState < 0) {
                return SignalLang.component("train_signal.reading.create_none", scanRange);
            }
            String state = SignalBlockEntity.SignalState.values()[createState].name().toLowerCase(Locale.ROOT);
            return SignalLang.component("train_signal.reading.create", SignalLang.component("train_signal.create." + state), createDepth, createStrength());
        }
        return dustDepth > 0 ? SignalLang.component("train_signal.reading.dust", redstone, dustDepth)
                : SignalLang.component("train_signal.reading.direct", redstone, scanRange);
    }

    /** "Server TPS 19.8 (counts as 19)". */
    public MutableComponent tpsLine() {
        return SignalLang.component("train_signal.reading.tps", String.format(Locale.ROOT, "%.1f", tps), tpsWindow, ServerTps.whole(tps));
    }

    private static MutableComponent line(MutableComponent text) {
        return Component.literal("    ").append(text);
    }

    // --- NBT ---

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("Aspects", writeAspects(redstoneAspects));
        tag.putString("Source", redstoneSource.name());
        if (head.pairsWithTpsMonitor()) {
            tag.put("TpsAspects", writeAspects(tpsAspects));
            tag.putString("TpsSource", tpsSource.name());
        }
        tag.putInt("Pair", pairDy);
        tag.putInt("TpsWindow", tpsWindow);
        tag.putInt("ScanRange", scanRange);
        tag.putInt("Manual", manualIndex);
        tag.putInt("Computer", computerIndex);
        tag.putInt("Current", current);
        if (clientPacket) {
            tag.putInt("Redstone", redstone);
            tag.putInt("DustDepth", dustDepth);
            tag.putInt("CreateState", createState);
            tag.putInt("CreateDepth", createDepth);
            tag.putDouble("Tps", tps);
            tag.putBoolean("Powered", powered);
            tag.putBoolean("Brownout", brownout);
            tag.putBoolean("PoleFed", poleFed);
            tag.putDouble("Volts", volts);
            tag.putDouble("Watts", watts);
        }
    }

    private static ListTag writeAspects(List<TrainSignalAspect> aspects) {
        ListTag list = new ListTag();
        for (TrainSignalAspect aspect : aspects) {
            list.add(aspect.write());
        }
        return list;
    }

    private void readAspects(CompoundTag tag, String key, List<TrainSignalAspect> into, int limit) {
        if (tag.contains(key, Tag.TAG_LIST)) {
            into.clear();
            ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(list.size(), MAX_ASPECTS); i++) {
                into.add(TrainSignalAspect.read(list.getCompound(i), head, limit));
            }
        }
    }

    /** {@code name} if it is one of {@code offered}, else the first of them. */
    private static Source readSource(String name, Source[] offered) {
        for (Source s : offered) {
            if (s.name().equals(name)) {
                return s;
            }
        }
        return offered[0];
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        readAspects(tag, "Aspects", redstoneAspects, TrainSignalHead.REDSTONE_LIMIT);
        readAspects(tag, "TpsAspects", tpsAspects, TrainSignalHead.TPS_LIMIT);
        redstoneSource = readSource(tag.getString("Source"), REDSTONE_SOURCES);
        tpsSource = readSource(tag.getString("TpsSource"), TPS_SOURCES);
        pairDy = head.pairsWithTpsMonitor() ? Math.max(-1, Math.min(1, tag.getInt("Pair"))) : 0;
        tpsWindow = tag.contains("TpsWindow") ? ServerTps.clampWindow(tag.getInt("TpsWindow")) : ServerTps.DEFAULT_WINDOW;
        scanRange = tag.contains("ScanRange") ? Math.max(1, Math.min(15, tag.getInt("ScanRange"))) : 8;
        manualIndex = tag.getInt("Manual");
        computerIndex = tag.getInt("Computer");
        current = tag.contains("Current") ? tag.getInt("Current") : -1;
        if (clientPacket) {
            redstone = tag.getInt("Redstone");
            dustDepth = tag.getInt("DustDepth");
            createState = tag.getInt("CreateState");
            createDepth = tag.getInt("CreateDepth");
            tps = tag.contains("Tps") ? tag.getDouble("Tps") : 20.0;
            powered = tag.getBoolean("Powered");
            brownout = tag.getBoolean("Brownout");
            poleFed = tag.getBoolean("PoleFed");
            volts = tag.getDouble("Volts");
            watts = tag.getDouble("Watts");
        }
    }
}
