package com.cio.createinteroperable.radio.receiver;

import com.cio.createinteroperable.radio.receiver.ReceiverSettings.Tuning;
import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.Antennas;
import com.cio.createinteroperable.radio.ContentKind;
import com.cio.createinteroperable.radio.RadioAir;
import com.cio.createinteroperable.radio.RadioDeviceSource;
import com.cio.createinteroperable.radio.RadioListener;
import com.cio.createinteroperable.radio.RadioPlace;
import com.cio.createinteroperable.radio.ReceptionView;
import com.cio.createinteroperable.radio.Selectivity;
import com.cio.createinteroperable.radio.ccee.RadioHiss;
import com.cio.createinteroperable.radio.reception.RadioReception;
import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.letsdo.BeachpartyRadio;
import com.cio.createinteroperable.telephone.TelephoneListeners;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Radio receivers: any block in {@code #createinteroperable:radio_receivers} (Let's Do
 * Beachparty's radio) stops doing what it did and becomes a radio, one family of devices on
 * {@link RadioReception}. Right-clicking it opens its tuning screen (band = the hundreds of the
 * channel, 00-60; tuning = the channel within, 00-99; volume 0-10, 0 = off).
 *
 * <p>The block is its own omni antenna; Beachparty's radio also hears through the receiving
 * antennas wired to the pin on its back ({@link BeachpartyRadio#ANTENNA_NODE}), so a radio indoors
 * can use an antenna on the roof. It hears {@link Selectivity#ADJACENT}: its channel, and the ones
 * either side worse. It plays everything ({@link ContentKind}) from the same small speaker as a
 * phone, and hisses while it is on.</p>
 *
 * <p>Speakers wired to its other pin ({@link BeachpartyRadio#SPEAKER_NODE}: the C:EE addon's
 * Electric Speaker, Urban Decor's speaker) play as if each were the radio: its channel, its
 * antennas, its volume. Each is a listener of its own at its own place, walked afresh every scan,
 * so one whose wire is cut, that loses power or is switched off drops out and goes silent.</p>
 *
 * <p>The block shows it: Beachparty's {@code on} (antenna up) while the volume is up and it has
 * power, {@code searching} (button down) while nothing is heard (any property by those names is
 * used, so other blocks can join the tag); Beachparty's visor ({@link BeachpartyRadio.Display})
 * names the station heard, else the frequency. A receiver with a power node ({@link ApplianceNode})
 * only plays while powered. Losing it goes at once: retuned, off, broken or blown up, out of power
 * ({@link TelephoneListeners#silence}). Settings live in {@link ReceiverSettings}, dropped when
 * the block is gone.</p>
 */
public final class ReceiverBlocks implements RadioDeviceSource {
    public static final TagKey<Block> RECEIVERS = TagKey.create(Registries.BLOCK, CreateInteroperable.rl("radio_receivers"));
    public static final ReceiverBlocks INSTANCE = new ReceiverBlocks();

    /** Clicks with these items are for wiring the antenna pin, not for the radio. */
    private static volatile Predicate<ItemStack> wiringTools = stack -> false;

    /** Receivers on at the last scan, and the antennas / speakers wired to each. Server thread. */
    private final Map<RadioPlace, Tuning> on = new HashMap<>();
    private final Map<RadioPlace, List<BlockPos>> wired = new HashMap<>();
    private final Map<RadioPlace, List<BlockPos>> wiredSpeakers = new HashMap<>();
    private final Map<Class<?>, Object[]> ownPlayers = new HashMap<>();

    private ReceiverBlocks() {
    }

    /** Which held items wire the antenna pin (set by the module that has the wires). Mod construction. */
    public static void setWiringTools(Predicate<ItemStack> tools) {
        wiringTools = tools;
    }

    /** From the tuning screen's packet: retunes the receiver at {@code pos}. */
    void retune(ServerPlayer player, BlockPos pos, Tuning tuning) {
        if (!(player.level() instanceof ServerLevel level) || !level.isLoaded(pos) || !player.canInteractWithBlock(pos, 8)
                || !level.getBlockState(pos).is(RECEIVERS) || level.getBlockEntity(pos) instanceof ReceiverDevice) {
            return;
        }
        tune(level, pos, tuning);
    }

    /**
     * Sets the tuning of the receiver at {@code pos} (volume 0 = off): what it played stops when it
     * goes off or changes channel, and the new channel comes in on the next scan. A
     * {@link ReceiverDevice} calls this whenever its own controls change. Server thread.
     */
    public static void tune(ServerLevel level, BlockPos pos, Tuning tuning) {
        if (!level.getBlockState(pos).is(RECEIVERS)) {
            return;
        }
        ReceiverSettings settings = ReceiverSettings.of(level);
        if (tuning.equals(settings.tunings.get(pos))) {
            return;
        }
        Tuning before = settings.tunings.put(pos.immutable(), tuning);
        settings.setDirty();
        INSTANCE.silenceOwnPlayer(level, pos);
        boolean isOn = tuning.volume() > 0 && powered(level, pos);
        RadioReception reception = RadioReception.of(level.getServer());
        if (!isOn || before == null || before.channel() != tuning.channel()) {
            // Off, or tuned away: what it was playing stops now; the new channel comes in on the next tick.
            TelephoneListeners.silence(level, pos);
            reception.requestScan();
        }
        RadioPlace place = RadioPlace.of(level, pos);
        showDisplay(level, place, tuning, reception);
        showState(level, pos, isOn, !reception.hearing(place));
    }

    /** A receiver plays only while its block is there, its volume is up, it has power and it is still on the channel the transmission was heard on. */
    @Override
    public boolean stillOn(ServerLevel level, RadioPlace place, int channel) {
        ReceiverSettings settings = ReceiverSettings.existing(level);
        Tuning tuning = settings == null ? null : settings.tunings.get(place.pos());
        if (tuning == null) {
            return true; // a wired speaker: fed through its radio, which the scan checks
        }
        return level.getBlockState(place.pos()).is(RECEIVERS) && tuning.volume() > 0 && powered(level, place.pos())
                && tuning.channel() == channel;
    }

    /** False for a receiver with a power node that has no power (when power is required). */
    static boolean powered(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ReceiverDevice device) {
            return device.receiverPowered();
        }
        return !(level.getBlockEntity(pos) instanceof ApplianceNode node) || node.appliancePowered()
                || !CIOConfig.BEACHPARTY_APPLIANCES_REQUIRE_POWER.get();
    }

    // --- the device source --------------------------------------------------------

    @Override
    public void collect(MinecraftServer server, AirBackend air, Scan scan) {
        java.util.Set<RadioPlace> wasOn = new java.util.HashSet<>(on.keySet());
        on.clear();
        wiredSpeakers.clear();
        for (ServerLevel level : server.getAllLevels()) {
            ReceiverSettings settings = ReceiverSettings.existing(level);
            if (settings == null || settings.tunings.isEmpty()) {
                continue;
            }
            for (var it = settings.tunings.entrySet().iterator(); it.hasNext(); ) {
                var entry = it.next();
                BlockPos pos = entry.getKey();
                if (!level.isLoaded(pos)) {
                    continue;
                }
                RadioPlace place = RadioPlace.of(level, pos);
                if (!level.getBlockState(pos).is(RECEIVERS)) {
                    it.remove(); // the radio is gone, however it went: whatever it played stops
                    settings.setDirty();
                    wired.remove(place);
                    List<BlockPos> spks = wiredSpeakers.remove(place);
                    RadioHiss.stopHiss(level, pos);
                    if (spks != null) {
                        for (BlockPos sp : spks) {
                            RadioHiss.stopHiss(level, sp);
                        }
                    }
                    TelephoneListeners.silence(level, pos);
                    continue;
                }
                Tuning tuning = entry.getValue();
                if (tuning.volume() <= 0 || !powered(level, pos)) {
                    showState(level, pos, false, false);
                    RadioHiss.stopHiss(level, pos);
                    if (air != null) {
                        for (BlockPos sp : speakersWiredTo(air, level, pos)) {
                            RadioHiss.stopHiss(level, sp);
                        }
                    }
                    if (wasOn.contains(place)) {
                        // It was playing a moment ago and is now turned down or off: it stops now, not when what it
                        // was playing times out.
                        TelephoneListeners.silence(level, pos);
                    }
                    continue;
                }
                on.put(place, tuning);
                silenceOwnPlayer(level, pos);
                Antennas rx = air.omni(level, pos).plus(air.antennas(level, wiredAntennas(level, air, place)));
                scan.listener(new RadioListener(place, tuning.channel(), Selectivity.ADJACENT, tuning.gain(), rx, Set.of(),
                        RadioListener.everything(), true, this));
                // Its speakers: the same channel, antennas and volume, each playing at its own place.
                List<BlockPos> spks = speakersWiredTo(air, level, pos);
                wiredSpeakers.put(place, List.copyOf(spks));
                for (BlockPos speaker : spks) {
                    scan.listener(new RadioListener(RadioPlace.of(level, speaker), tuning.channel(), Selectivity.ADJACENT,
                            tuning.gain(), rx, Set.of(), RadioListener.everything(), true, this));
                }
            }
        }
    }

    /** A receiver retuned or gone, or a speaker no longer fed (wire cut, no power, switched off): silent now. */
    @Override
    public void retuned(ServerLevel level, BlockPos pos) {
        TelephoneListeners.silence(level, pos);
        RadioHiss.stopHiss(level, pos);
        RadioPlace place = RadioPlace.of(level, pos);
        List<BlockPos> spks = wiredSpeakers.getOrDefault(place, List.of());
        for (BlockPos sp : spks) {
            RadioHiss.stopHiss(level, sp);
        }
    }

    @Override
    public void scanned(MinecraftServer server, ReceptionView reception) {
        AirBackend air = RadioAir.backend();
        for (Map.Entry<RadioPlace, Tuning> entry : on.entrySet()) {
            RadioPlace place = entry.getKey();
            ServerLevel level = server.getLevel(place.dimension());
            if (level == null) {
                continue;
            }
            boolean hearing = reception.hearing(place);
            showDisplay(level, place, entry.getValue(), reception);
            showState(level, place.pos(), true, !hearing);
            if (hearing) {
                RadioHiss.stopHiss(level, place.pos());
            } else {
                RadioHiss.noteHiss(level, place.pos());
            }
            List<BlockPos> antennas = wired.getOrDefault(place, List.of());
            if (hearing && air != null && !antennas.isEmpty()) {
                air.antennasReceiving(level, antennas); // Radio Goggles: its antennas are catching a station
            }
            List<BlockPos> spks = wiredSpeakers.getOrDefault(place, List.of());
            for (BlockPos sp : spks) {
                if (hearing) {
                    RadioHiss.stopHiss(level, sp);
                } else {
                    RadioHiss.noteHiss(level, sp);
                }
            }
        }
    }

    /**
     * The antennas wired to the receiver's pin, walked every scan. When they change, reception
     * is decided afresh, and if one was lost (a wire cut, an antenna broken) what it was playing
     * stops now, as on a retune; whatever the rest still hear comes back.
     */
    private List<BlockPos> wiredAntennas(ServerLevel level, AirBackend air, RadioPlace place) {
        List<BlockPos> now = antennaNode(level, place.pos()) == ReceiverDevice.NO_NODE ? List.of()
                : List.copyOf(air.wiredRxAntennas(level, place.pos(), antennaNode(level, place.pos())));
        List<BlockPos> before = wired.put(place, now);
        if (before != null && !now.equals(before)) {
            RadioReception.of(level.getServer()).antennasChanged(place);
            RadioReception.of(level.getServer()).requestScan();
            if (!now.containsAll(before)) {
                TelephoneListeners.silence(level, place.pos());
            }
        }
        return now;
    }

    /** The receiver's antenna pin: Beachparty's, or a {@link ReceiverDevice}'s own. */
    private static int antennaNode(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ReceiverDevice device ? device.receiverAntennaNode() : BeachpartyRadio.ANTENNA_NODE;
    }

    /** The speakers wired to the receiver's speaker-out pin, if it has one. */
    private static List<BlockPos> speakersWiredTo(AirBackend air, ServerLevel level, BlockPos pos) {
        int node = level.getBlockEntity(pos) instanceof ReceiverDevice device ? device.receiverSpeakerNode() : BeachpartyRadio.SPEAKER_NODE;
        return node == ReceiverDevice.NO_NODE ? List.of() : air.wiredSpeakers(level, pos, node);
    }

    // --- events -------------------------------------------------------------------

    /** Right-click: the tuning screen, instead of whatever the block did. Both sides cancel the click. */
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().getBlockState(event.getPos()).is(RECEIVERS) || event.getEntity().isSecondaryUseActive()
                && !event.getItemStack().isEmpty() || event.getLevel().getBlockEntity(event.getPos()) instanceof ReceiverDevice) {
            return;
        }
        if (isForWiring(event)) {
            // Wiring the antenna pin: the tool acts, the radio does nothing (no screen, no toggle).
            event.setUseBlock(TriState.FALSE);
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof ServerPlayer player) {
            BlockPos pos = event.getPos().immutable();
            INSTANCE.silenceOwnPlayer(level, pos);
            Tuning tuning = ReceiverSettings.tuning(level, pos);
            PacketDistributor.sendToPlayer(player, new RadioReceiverOpenPacket(pos, tuning.channel(), tuning.volume(),
                    powered(level, pos)));
        }
    }

    /** A click with a wiring tool, or on one of the radio's pins (its own 1 px box, nothing more). */
    private static boolean isForWiring(PlayerInteractEvent.RightClickBlock event) {
        if (wiringTools.test(event.getItemStack())) {
            return true;
        }
        BlockState state = event.getLevel().getBlockState(event.getPos());
        if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return false;
        }
        Vec3 local = event.getHitVec().getLocation().subtract(Vec3.atLowerCornerOf(event.getPos()));
        for (int node : BeachpartyRadio.NODES) {
            if (BeachpartyRadio.pinBox(state, node).inflate(1.0e-4).contains(local)) {
                return true;
            }
        }
        return false;
    }

    /** A receiver broken (by a player, or an explosion): silent at once. */
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getState().is(RECEIVERS)) {
            TelephoneListeners.silence(level, event.getPos());
        }
    }

    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) {
            for (BlockPos pos : event.getAffectedBlocks()) {
                if (level.getBlockState(pos).is(RECEIVERS)) {
                    TelephoneListeners.silence(level, pos);
                }
            }
        }
    }

    /** {@link TelephoneListeners#onSilence}: a silenced receiver shows it is off, and names no station. */
    public static void silenced(ServerLevel level, BlockPos pos) {
        INSTANCE.silenceOwnPlayer(level, pos);
        RadioHiss.stopHiss(level, pos);
        RadioPlace place = RadioPlace.of(level, pos);
        List<BlockPos> spks = INSTANCE.wiredSpeakers.getOrDefault(place, List.of());
        for (BlockPos sp : spks) {
            RadioHiss.stopHiss(level, sp);
        }
        if (level.isLoaded(pos) && level.getBlockState(pos).is(RECEIVERS)) {
            showState(level, pos, false, false);
            if (level.getBlockEntity(pos) instanceof BeachpartyRadio.Display display) {
                display.cio$setRadioDisplay(display.cio$radioDisplay(), "");
            }
        }
    }

    // --- the block ----------------------------------------------------------------

    /** The visor's frequency, and the label of the station heard lately on the receiver's own channel (the screen shows it). */
    private static void showDisplay(ServerLevel level, RadioPlace place, Tuning tuning, ReceptionView reception) {
        if (level.getBlockEntity(place.pos()) instanceof BeachpartyRadio.Display display) {
            String station = reception.stationName(place);
            display.cio$setRadioDisplay(tuning.frequency(), station != null ? station : "");
        }
    }

    /** Sets the block's {@code on} / {@code searching} properties (whichever it has) when they differ. */
    private static void showState(ServerLevel level, BlockPos pos, boolean on, boolean searching) {
        BlockState state = level.getBlockState(pos);
        BlockState shown = with(with(state, "on", on), "searching", on && searching);
        if (shown != state) {
            level.setBlock(pos, shown, Block.UPDATE_ALL);
        }
    }

    private static BlockState with(BlockState state, String name, boolean value) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property instanceof BooleanProperty bool && state.getValue(bool) != value ? state.setValue(bool, value) : state;
    }

    /**
     * Stops the block's own music player, if it has one in the shape Beachparty's radio does
     * (a public {@code isPlaying} flag and {@code stop()}): a radio that was playing its
     * songs before it became a receiver. Looked up by name; does nothing on any other shape.
     * After stopping, forces a BE update packet so clients see the stopped state promptly.
     */
    void silenceOwnPlayer(ServerLevel level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            return;
        }
        Object[] members = ownPlayers.computeIfAbsent(be.getClass(), type -> {
            try {
                Field playing = type.getField("isPlaying");
                Method stop = type.getMethod("stop");
                return playing.getType() == boolean.class ? new Object[]{playing, stop} : new Object[0];
            } catch (ReflectiveOperationException | RuntimeException e) {
                return new Object[0];
            }
        });
        if (members.length == 2) {
            try {
                Field playingField = (Field) members[0];
                Method stop = (Method) members[1];
                if (playingField.getBoolean(be)) {
                    stop.invoke(be);
                }
                // Force the native flag off under CIO control and push BE data so that client-side
                // TickableSoundInstances (or any polling of isPlaying) see the stopped state promptly.
                playingField.setBoolean(be, false);
                be.setChanged();
                level.sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
            } catch (ReflectiveOperationException | RuntimeException e) {
                ownPlayers.put(be.getClass(), new Object[0]);
            }
        }
    }

    @Override
    public void reset() {
        on.clear();
        wired.clear();
        wiredSpeakers.clear();
    }
}
