package com.cio.createinteroperable.trafficsignal;

import com.cio.createinteroperable.trafficsignal.SignalLang;
import com.cio.createinteroperable.api.computer.ComputerLinkApi;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Traffic Signal's controller. What the lamps show comes from, in order:
 *
 * <ol>
 *   <li><b>Computer</b>: a computer on the data pin sets each lamp off, on or blinking. It takes
 *   over with its first lamp command and keeps control while it stays mounted; once no computer is
 *   mounted and none has called for {@link #LEASE_TICKS}, control returns.</li>
 *   <li><b>Auxiliary</b>: the signal shows its own phase program, but never times it itself: it
 *   moves to the matching phase (same number, wrapping round its own list) whenever its linked
 *   controller changes phase.</li>
 *   <li><b>Timer</b>: the phase program ({@link TrafficSignalPhase}, up to {@link #MAX_PHASES}
 *   steps) loops, each phase held for its seconds.</li>
 *   <li><b>Redstone</b> (the default): the strongest signal into either block, 0-5 green,
 *   6-10 yellow, 11-15 red.</li>
 * </ol>
 *
 * <p>Linked signals ({@link TrafficSignalLinks}) are those whose data pins share a wire with this
 * one's. An auxiliary follows the nearest linked signal that is not auxiliary itself.</p>
 *
 * <p>The device ({@link TrafficSignalDevice}) reads {@link #wantedLamps} every tick, sizes its
 * load for it and hands back what actually lit ({@link #applyOutput}), which goes into both
 * blocks' lamp properties.</p>
 */
public class TrafficSignalBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation, SignalHeadController {
    /** A lamp's behaviour (computer command or phase). */
    public enum Mode {
        OFF, ON, BLINK;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        public Mode next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public Mode previous() {
            return values()[(ordinal() + values().length - 1) % values().length];
        }
    }

    /** Where the lamps come from right now, by priority. */
    public enum Source {
        COMPUTER, AUXILIARY, TIMER, REDSTONE;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final int MAX_PHASES = 10;
    /** How long computer control outlives the last call when no computer is mounted. */
    static final int LEASE_TICKS = 100;
    /** Blink: on for half of this many ticks, off for the other half. */
    public static final int BLINK_PERIOD = 20;
    private static final int LINK_SCAN_TICKS = 40;

    private boolean computer;
    /** The computer's lamp commands: red, yellow, green. */
    private final Mode[] modes = {Mode.OFF, Mode.OFF, Mode.OFF};
    private int redstone;
    private int mountedComputers;
    private long leaseUntil;

    // Phase program.
    private final List<TrafficSignalPhase> phases = new ArrayList<>(defaultPhases());
    private boolean timer;
    private boolean auxiliary;
    private int phaseIndex;
    /** Game time the current phase ends (a controller's, for an auxiliary: shown as the countdown). */
    private long phaseEnds;
    /** Bumped on every phase change, so auxiliaries can tell. */
    private int phaseCounter;
    private int followedCounter = Integer.MIN_VALUE;

    // Links (server: rescanned; synced for the screen).
    private final List<BlockPos> links = new ArrayList<>();
    @Nullable
    private BlockPos controller;

    // Device output (synced for goggles and the screen).
    private boolean powered;
    private boolean brownout;
    private boolean poleFed;
    private double volts;
    private double watts;

    public TrafficSignalBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** A new signal's program: green 10 s, yellow 3 s, red 10 s. */
    private static List<TrafficSignalPhase> defaultPhases() {
        return List.of(new TrafficSignalPhase(Mode.OFF, Mode.OFF, Mode.ON, 10),
                new TrafficSignalPhase(Mode.OFF, Mode.ON, Mode.OFF, 3),
                new TrafficSignalPhase(Mode.ON, Mode.OFF, Mode.OFF, 10));
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(ComputerLinkApi.behaviour(this));
    }

    @Override
    public void initialize() {
        super.initialize();
        if (level != null && !level.isClientSide) {
            // A computer re-mounts within a second or so after a load; give it time before falling back.
            leaseUntil = level.getGameTime() + 2L * LEASE_TICKS;
            if (phaseEnds < level.getGameTime() - 20L * TrafficSignalPhase.MAX_SECONDS) {
                phaseEnds = 0; // saved in another world time, e.g. a copied structure
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) {
            return;
        }
        long now = level.getGameTime();
        int signal = Math.max(level.getBestNeighborSignal(worldPosition), level.getBestNeighborSignal(worldPosition.above()));
        if (signal != redstone) {
            redstone = signal;
            notifyUpdate();
        }
        if (computer && mountedComputers == 0 && now > leaseUntil) {
            computer = false;
            notifyUpdate();
        }
        if ((now + worldPosition.hashCode()) % LINK_SCAN_TICKS == 0 && level instanceof ServerLevel server) {
            rescanLinks(server);
        }
        if (auxiliary) {
            follow();
        } else if (timer && !phases.isEmpty() && now >= phaseEnds) {
            setPhase(phaseEnds == 0 ? phaseIndex : phaseIndex + 1);
        }
    }

    private void rescanLinks(ServerLevel server) {
        List<BlockPos> found = TrafficSignalLinks.scan(server, worldPosition);
        BlockPos lead = null;
        for (BlockPos at : found) {
            if (server.getBlockEntity(at) instanceof TrafficSignalBlockEntity other && !other.auxiliary) {
                lead = at;
                break;
            }
        }
        if (!found.equals(links) || !java.util.Objects.equals(lead, controller)) {
            links.clear();
            links.addAll(found);
            controller = lead;
            notifyUpdate();
        }
    }

    /** An auxiliary: take the controller's phase number whenever it changes. */
    private void follow() {
        TrafficSignalBlockEntity lead = controller();
        if (lead == null || lead.auxiliary || phases.isEmpty()) {
            return;
        }
        if (lead.phaseCounter != followedCounter) {
            followedCounter = lead.phaseCounter;
            phaseIndex = lead.phaseIndex % phases.size();
            phaseEnds = lead.phaseEnds;
            phaseCounter++;
            notifyUpdate();
        }
    }

    /** The loaded controller this auxiliary follows, or null. */
    @Nullable
    public TrafficSignalBlockEntity controller() {
        if (controller == null || level == null || !level.isLoaded(controller)) {
            return null;
        }
        return level.getBlockEntity(controller) instanceof TrafficSignalBlockEntity lead ? lead : null;
    }

    private boolean blinkOn() {
        return level == null || level.getGameTime() % BLINK_PERIOD < BLINK_PERIOD / 2;
    }

    public Source source() {
        if (computer) {
            return Source.COMPUTER;
        }
        if (auxiliary) {
            return Source.AUXILIARY;
        }
        return timer ? Source.TIMER : Source.REDSTONE;
    }

    /** The lamps the controller wants lit right now (blinking lamps follow the game clock). */
    @Override
    public int wantedLamps() {
        return switch (source()) {
            case COMPUTER -> {
                int mask = 0;
                for (int i = 0; i < 3; i++) {
                    if (modes[i] == Mode.ON || (modes[i] == Mode.BLINK && blinkOn())) {
                        mask |= TrafficSignal.LAMP_BITS[i];
                    }
                }
                yield mask;
            }
            case AUXILIARY, TIMER -> phases.isEmpty() ? 0 : phases.get(Math.min(phaseIndex, phases.size() - 1)).mask(blinkOn());
            case REDSTONE -> TrafficSignal.aspectFor(redstone);
        };
    }

    @Override
    public int lampCount(int lamps) {
        return Integer.bitCount(lamps);
    }

    /** From the device, every tick: the supply's verdict and the lamps that are lit. */
    @Override
    public void applyOutput(boolean powered, int lit, boolean brownout, double volts, double watts, boolean poleFed) {
        boolean changed = Math.abs(volts - this.volts) >= 1.0 || Math.abs(watts - this.watts) >= 0.5;
        boolean supplyFlipped = powered != this.powered;
        boolean powerFlipped = supplyFlipped || brownout != this.brownout || poleFed != this.poleFed;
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
        BlockState wanted = TrafficSignal.withLamps(state, lit, brownout);
        if (wanted != state && state.getBlock() instanceof TrafficSignalBlock) {
            level.setBlock(worldPosition, wanted, Block.UPDATE_ALL);
            BlockState top = level.getBlockState(worldPosition.above());
            if (top.getBlock() instanceof TrafficSignalTopBlock) {
                level.setBlock(worldPosition.above(), TrafficSignal.withLamps(top, lit, brownout), Block.UPDATE_ALL);
            }
        }
        if (supplyFlipped) {
            ComputerLinkApi.event(this, "traffic_signal_power", powered);
        }
        if (changed && level.getGameTime() % 10 == 0 || powerFlipped) {
            notifyUpdate();
        }
    }

    // --- phase program (screen and computer) ---

    public List<TrafficSignalPhase> phases() {
        return phases;
    }

    public int phaseIndex() {
        return phaseIndex;
    }

    public long phaseEnds() {
        return phaseEnds;
    }

    public boolean isTimer() {
        return timer;
    }

    public boolean isAuxiliary() {
        return auxiliary;
    }

    public List<BlockPos> links() {
        return links;
    }

    @Nullable
    public BlockPos controllerPos() {
        return controller;
    }

    /** Jumps to phase {@code index} (wrapping) and starts its time; a controller's auxiliaries follow. */
    public void setPhase(int index) {
        if (phases.isEmpty() || level == null) {
            return;
        }
        phaseIndex = Math.floorMod(index, phases.size());
        phaseEnds = level.getGameTime() + 20L * phases.get(phaseIndex).seconds();
        phaseCounter++;
        notifyUpdate();
    }

    /** Runs the program (true) or goes back to redstone (false). Either way, takes control back from a computer. */
    public void setTimer(boolean timer) {
        computer = false;
        if (this.timer != timer) {
            this.timer = timer;
            if (timer) {
                setPhase(phaseIndex);
            }
        }
        notifyUpdate();
    }

    public void setAuxiliary(boolean auxiliary) {
        this.auxiliary = auxiliary;
        followedCounter = Integer.MIN_VALUE;
        if (!auxiliary && timer) {
            setPhase(phaseIndex);
        }
        notifyUpdate();
    }

    /** Applies one edit from the screen ({@link TrafficSignalEditPacket}). */
    void edit(int op, int index, int value) {
        boolean inRange = index >= 0 && index < phases.size();
        switch (op) {
            case TrafficSignalEditPacket.LAMP -> {
                int lamp = value / 3, mode = value % 3;
                if (inRange && lamp >= 0 && lamp < 3 && mode >= 0) {
                    phases.get(index).setLamp(lamp, Mode.values()[mode]);
                }
            }
            case TrafficSignalEditPacket.SECONDS -> {
                if (inRange) {
                    phases.get(index).setSeconds(value);
                }
            }
            case TrafficSignalEditPacket.ADD -> {
                if (phases.size() < MAX_PHASES) {
                    phases.add(new TrafficSignalPhase(Mode.OFF, Mode.OFF, Mode.OFF, 5));
                }
            }
            case TrafficSignalEditPacket.DUPLICATE -> {
                if (inRange && phases.size() < MAX_PHASES) {
                    phases.add(index + 1, phases.get(index).copy());
                }
            }
            case TrafficSignalEditPacket.REMOVE -> {
                if (inRange) {
                    phases.remove(index);
                    if (phaseIndex >= phases.size()) {
                        phaseIndex = 0;
                    }
                }
            }
            case TrafficSignalEditPacket.MOVE_UP -> {
                if (inRange && index > 0) {
                    phases.add(index - 1, phases.remove(index));
                }
            }
            case TrafficSignalEditPacket.MOVE_DOWN -> {
                if (inRange && index < phases.size() - 1) {
                    phases.add(index + 1, phases.remove(index));
                }
            }
            case TrafficSignalEditPacket.TIMER -> setTimer(value != 0);
            case TrafficSignalEditPacket.AUXILIARY -> setAuxiliary(value != 0);
            case TrafficSignalEditPacket.JUMP -> {
                if (inRange) {
                    setPhase(index);
                }
            }
            case TrafficSignalEditPacket.NEXT -> setPhase(phaseIndex + 1);
            default -> {
            }
        }
        setChanged();
        notifyUpdate();
    }

    // --- computer side (TrafficSignalPeripheral) ---

    public boolean isComputerControlled() {
        return computer;
    }

    public void releaseComputer() {
        touch();
        if (computer) {
            computer = false;
            notifyUpdate();
        }
    }

    public void takeComputer() {
        touch();
        if (!computer) {
            computer = true;
            notifyUpdate();
        }
    }

    public Mode mode(int index) {
        return modes[index];
    }

    /** Sets one lamp (0 red, 1 yellow, 2 green) and takes the signal over for the computer. */
    public void setMode(int index, Mode mode) {
        touch();
        modes[index] = mode;
        computer = true;
        notifyUpdate();
    }

    public void setModes(Mode red, Mode yellow, Mode green) {
        touch();
        modes[0] = red;
        modes[1] = yellow;
        modes[2] = green;
        computer = true;
        notifyUpdate();
    }

    /** A computer call: renews computer control's lease. */
    public void touch() {
        if (level != null) {
            leaseUntil = level.getGameTime() + LEASE_TICKS;
        }
    }

    public void setMountedComputers(int count) {
        mountedComputers = count;
        touch();
    }

    public int redstone() {
        return redstone;
    }

    public boolean isPowered() {
        return powered;
    }

    public double volts() {
        return volts;
    }

    public double watts() {
        return watts;
    }

    /** Lit but dim: the supply is between the brownout and full voltages. */
    public boolean isBrownout() {
        return brownout;
    }

    /** Running on a Utility Pole's streetlighting feed rather than its own pins. */
    public boolean isPoleFed() {
        return poleFed;
    }

    /** The lamps lit now, read from the block. */
    public int litLamps() {
        return TrafficSignal.litOf(getBlockState());
    }

    /** Whole seconds left in the current phase (the controller's for an auxiliary), 0 when not timing. */
    public int secondsLeft() {
        if (level == null || phaseEnds <= 0 || (!timer && !auxiliary)) {
            return 0;
        }
        return (int) Math.max(0, (phaseEnds - level.getGameTime() + 19) / 20);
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
        switch (source()) {
            case REDSTONE -> tooltip.add(line(SignalLang.component("traffic_signal.goggles.redstone", redstone,
                    SignalLang.component("traffic_signal.lamp." + TrafficSignal.lampName(TrafficSignal.aspectFor(redstone)))))
                    .withStyle(ChatFormatting.GRAY));
            case TIMER -> tooltip.add(line(SignalLang.component("traffic_signal.goggles.timer", phaseIndex + 1, phases.size(), secondsLeft()))
                    .withStyle(ChatFormatting.GRAY));
            case AUXILIARY -> tooltip.add(line(SignalLang.component(controller == null ? "traffic_signal.goggles.auxiliary_alone"
                    : "traffic_signal.goggles.auxiliary", phaseIndex + 1, phases.size())).withStyle(ChatFormatting.GRAY));
            case COMPUTER -> {
                tooltip.add(line(SignalLang.component("traffic_signal.goggles.computer")).withStyle(ChatFormatting.AQUA));
                for (int i = 0; i < 3; i++) {
                    tooltip.add(Component.literal("     ").append(SignalLang.component("traffic_signal.goggles.lamp",
                            SignalLang.component("traffic_signal.lamp." + TrafficSignal.lampName(TrafficSignal.LAMP_BITS[i])),
                            SignalLang.component("traffic_signal.mode." + modes[i].key()))).withStyle(ChatFormatting.DARK_AQUA));
                }
            }
        }
        if (!links.isEmpty()) {
            tooltip.add(line(SignalLang.component("traffic_signal.goggles.links", links.size())).withStyle(ChatFormatting.DARK_GRAY));
        }
        return true;
    }

    private static MutableComponent line(MutableComponent text) {
        return Component.literal("    ").append(text);
    }

    // --- NBT ---

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putBoolean("Computer", computer);
        for (int i = 0; i < 3; i++) {
            tag.putString("Lamp" + i, modes[i].name());
        }
        ListTag list = new ListTag();
        for (TrafficSignalPhase phase : phases) {
            list.add(phase.write());
        }
        tag.put("Phases", list);
        tag.putBoolean("Timer", timer);
        tag.putBoolean("Auxiliary", auxiliary);
        tag.putInt("Phase", phaseIndex);
        tag.putLong("PhaseEnds", phaseEnds);
        tag.putInt("PhaseCounter", phaseCounter);
        if (clientPacket) {
            tag.putInt("Redstone", redstone);
            tag.putBoolean("Powered", powered);
            tag.putBoolean("Brownout", brownout);
            tag.putBoolean("PoleFed", poleFed);
            tag.putDouble("Volts", volts);
            tag.putDouble("Watts", watts);
            tag.putLongArray("Links", links.stream().mapToLong(BlockPos::asLong).toArray());
            if (controller != null) {
                tag.putLong("Controller", controller.asLong());
            }
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        computer = tag.getBoolean("Computer") || "COMPUTER".equals(tag.getString("Control"));
        for (int i = 0; i < 3; i++) {
            modes[i] = parse(tag.getString("Lamp" + i));
        }
        if (tag.contains("Phases", Tag.TAG_LIST)) {
            phases.clear();
            ListTag list = tag.getList("Phases", Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(list.size(), MAX_PHASES); i++) {
                phases.add(TrafficSignalPhase.read(list.getCompound(i)));
            }
        }
        timer = tag.getBoolean("Timer");
        auxiliary = tag.getBoolean("Auxiliary");
        phaseIndex = phases.isEmpty() ? 0 : Math.floorMod(tag.getInt("Phase"), phases.size());
        phaseEnds = tag.getLong("PhaseEnds");
        phaseCounter = tag.getInt("PhaseCounter");
        if (clientPacket) {
            redstone = tag.getInt("Redstone");
            powered = tag.getBoolean("Powered");
            brownout = tag.getBoolean("Brownout");
            poleFed = tag.getBoolean("PoleFed");
            volts = tag.getDouble("Volts");
            watts = tag.getDouble("Watts");
            links.clear();
            for (long at : tag.getLongArray("Links")) {
                links.add(BlockPos.of(at));
            }
            controller = tag.contains("Controller") ? BlockPos.of(tag.getLong("Controller")) : null;
        }
    }

    private static Mode parse(String name) {
        try {
            return Mode.valueOf(name);
        } catch (IllegalArgumentException e) {
            return Mode.OFF;
        }
    }
}
