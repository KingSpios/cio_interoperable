package com.cio.createinteroperable.microphone.ccee;

import com.cio.createinteroperable.grid.GridStandard;
import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.computer.ccee.CceeComputerLinks;
import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.RadioAir;
import com.cio.createinteroperable.telephone.TelephoneListeners;
import com.cio.createinteroperable.telephone.SoundPickups;
import com.cio.createinteroperable.voice.CallAudio;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.cio.createinteroperable.CIOValueBox;
import com.newclear.ccceaddon.lua.CEEPeripheralSource;
import com.simibubi.create.api.equipment.goggles.IHaveHoveringInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import com.simibubi.create.foundation.gui.AllIcons;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * The Microphone ({@code microphone}): hears what is around it exactly as a phone on an
 * answered call does, for the computer its data pin is cabled to (a {@code cio_microphone}
 * peripheral, {@code computer.ccee.MicrophonePeripheral}):
 * <ul>
 *     <li>voices within the voice relay's capture radius (Simple Voice Chat, as the
 *     phones; whispering carries half as far), as 48&nbsp;kHz audio ({@code CallAudio#MIC}
 *     under its own key);</li>
 *     <li>every other sound within 16 blocks, by the phones' rules
 *     ({@code telephone.TelephoneSoundRelay}): one-offs, the loops machines play, and songs,
 *     as a queue of {@link SoundPickups.Heard} the computer reads.</li>
 * </ul>
 * Speakers wired to its data pin (the radio receivers' kinds, each with its own power) play the
 * same voices and sounds directly, with no computer ({@link TelephoneListeners#feed}).
 * It only listens while it is powered (12&ndash;240 V), switched on, and something is
 * listening: a powered wired speaker, or a computer (mounted on one, or read in the last few
 * seconds). A constant-power load of {@link #LOAD_WATTS}.
 *
 * <p>The switch is a Create value box on the indicator light (front of the base): OFF / ON.
 * ON only takes while the microphone is energized (otherwise the player is told why and it
 * stays OFF), and it drops back to OFF once the supply has been gone for
 * {@link #POWER_GRACE_TICKS} (so a world load or a brief dip doesn't switch it off). The
 * light is lit while it is on ({@link MicrophoneBlock#LIT}).</p>
 */
public class MicrophoneBlockEntity extends SmartBlockEntity
        implements IHaveHoveringInformation, CEEPeripheralSource, SoundPickups.Pickup {
    /** What its preamp draws. */
    static final double LOAD_WATTS = 2.0;
    /** The world's standard, read once at startup (a startup config). */
    private static final GridStandard STANDARD = GridStandard.current();
    /** Rated window: 12-240 V as shipped, 12-120 / 24-240 / 30-300 V under a grid standard. */
    static final float RATED_MIN = (float) STANDARD.wideMin(), RATED_MAX = (float) STANDARD.wideMax();
    /** Powered from here (under-voltage tolerance): 10.5 V as shipped, 0.875x the rated minimum under a standard. */
    static final float POWERED_VOLTS = (float) STANDARD.widePowered();
    /** Shut-down limit (over-voltage tolerance): 252 V as shipped, 1.1x the rated maximum under a standard. */
    static final float MAX_VOLTS = (float) STANDARD.wideLimit();
    public static final int MAX_LABEL = 16;
    /** Sounds held for the computer before the oldest is dropped. */
    public static final int MAX_SOUNDS = 256;
    /** A read keeps it listening this long without a mounted computer. */
    private static final long READ_KEEPS_LIVE_MS = 5_000L;
    /** Unpowered this long (ticks), the switch drops to OFF and refuses ON. */
    static final int POWER_GRACE_TICKS = 20;

    /** The switch's two positions; ordinals are the value box's values. */
    public enum MicSwitch implements INamedIconOptions {
        OFF(AllIcons.I_STOP, "microphone.switch.off"),
        ON(AllIcons.I_PLAY, "microphone.switch.on");

        private final AllIcons icon;
        private final String key;

        MicSwitch(AllIcons icon, String key) {
            this.icon = icon;
            this.key = "createinteroperable." + key;
        }

        @Override
        public AllIcons getIcon() {
            return icon;
        }

        @Override
        public String getTranslationKey() {
            return key;
        }
    }

    @Nullable
    private MicrophoneDevice ceeDevice;
    @Nullable
    private SwitchBehaviour power;

    private String label = "";
    /** Server: ticks since it last had a supply in its window. */
    private int unpoweredTicks;

    /** Server: sounds heard and not yet read (server thread). */
    private final Deque<SoundPickups.Heard> heard = new ArrayDeque<>();
    /** Server: computers it is mounted on, and when one last read it (computer threads write these). */
    private volatile int computers;
    private volatile long readAt;
    /** Server: told when sounds arrive, at most once a tick (the peripheral queues an event). */
    @Nullable
    private volatile Runnable onSounds;
    private boolean soundsArrived;

    /** Server: ticks between walks of the data pin's wires for speakers. */
    private static final int SPEAKER_WALK_TICKS = 10;
    /** Server: the powered speakers on the data pin at the last walk. */
    private List<BlockPos> speakers = List.of();

    /** Synced. */
    private boolean computerListening;
    private int speakerCount;
    private boolean powered;
    private double voltage;
    private boolean live;
    private boolean voiceAvailable;
    private int voiceRadius;

    public MicrophoneBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(new ComputerLinkBehaviour(this));
        power = new SwitchBehaviour(this);
        behaviours.add(power);
    }

    /** The on/off switch: ON is refused, with a word to the player, while there is no power. */
    private static final class SwitchBehaviour extends ScrollOptionBehaviour<MicSwitch> {
        private final MicrophoneBlockEntity mic;

        SwitchBehaviour(MicrophoneBlockEntity mic) {
            super(MicSwitch.class, Lang.component("microphone.switch"), mic, slot());
            this.mic = mic;
        }

        @Override
        public void setValueSettings(Player player, ValueSettings valueSetting, boolean ctrlDown) {
            if (valueSetting.value() == MicSwitch.ON.ordinal() && !mic.canSwitchOn()) {
                player.displayClientMessage(Lang.component("microphone.switch.no_power", STANDARD.wideRangeText()).withStyle(ChatFormatting.RED), true);
                return;
            }
            super.setValueSettings(player, valueSetting, ctrlDown);
        }

        @Override
        public void read(CompoundTag nbt, HolderLookup.Provider registries, boolean clientPacket) {
            super.read(nbt, registries, clientPacket);
            if (value < 0 || value >= MicSwitch.values().length) {
                value = MicSwitch.OFF.ordinal();
            }
        }
    }

    /** On the indicator light's front face; it is tiny, so it answers from any side. */
    private static ValueBoxTransform slot() {
        return new CIOValueBox(8, 1, 10.6, Direction.SOUTH, 4 / 16f, MicrophoneBlock::orient).fromAnySide();
    }

    // --- settings and state ------------------------------------------------------

    public String label() {
        return label;
    }

    public void setLabel(String label) {
        String clean = label == null ? "" : label.strip();
        this.label = clean.length() > MAX_LABEL ? clean.substring(0, MAX_LABEL) : clean;
        notifyUpdate();
    }

    /** The switch is ON. */
    public boolean isEnabled() {
        return power != null && power.getValue() == MicSwitch.ON.ordinal();
    }

    /** Whether ON would take now: energized, in its 12-240 V window. */
    boolean canSwitchOn() {
        return powered;
    }

    /** Flips the switch (as a computer does). False, and it stays OFF, when ON has no power to take. */
    public boolean setEnabled(boolean enabled) {
        if (power == null || (enabled && !canSwitchOn())) {
            return false;
        }
        power.setValue((enabled ? MicSwitch.ON : MicSwitch.OFF).ordinal());
        return true;
    }

    public boolean isPowered() {
        return powered;
    }

    public double voltage() {
        return voltage;
    }

    /** Powered, switched on and a speaker or computer listening: it hears. */
    public boolean isLive() {
        return live;
    }

    /** Where its voice audio is kept ({@code CallAudio}). */
    public String audioKey() {
        return CallAudio.key(level.dimension(), worldPosition);
    }

    // --- the computer's side (MicrophonePeripheral) ------------------------------

    /** {@code count} computers are mounted on it now. */
    public void setComputers(int count) {
        computers = count;
    }

    /** A computer read it just now: keep listening a while even if none is mounted. */
    public void touchRead() {
        readAt = System.currentTimeMillis();
    }

    public void onSounds(@Nullable Runnable listener) {
        onSounds = listener;
    }

    /** Up to {@code max} sounds heard since the last read, oldest first. Server thread. */
    public List<SoundPickups.Heard> takeSounds(int max) {
        List<SoundPickups.Heard> out = new ArrayList<>(Math.min(max, heard.size()));
        while (out.size() < max && !heard.isEmpty()) {
            out.add(heard.pollFirst());
        }
        return out;
    }

    /** Sounds waiting to be read. Server thread. */
    public int soundsWaiting() {
        return heard.size();
    }

    @Override
    public void hear(SoundPickups.Heard sound) {
        if (!live) {
            return;
        }
        heard.addLast(sound);
        while (heard.size() > MAX_SOUNDS) {
            heard.pollFirst();
        }
        soundsArrived = true;
    }

    // --- ticking -------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (level instanceof ServerLevel server) {
            serverTick(server);
        } else if (level != null && level.isClientSide) {
            SoundPickups.setClientLive(this, live);
        }
    }

    private void serverTick(ServerLevel server) {
        if (ceeDevice == null || !ceeDevice.isValid()) {
            ceeDevice = DevicesSavedData.load(server).getDevice(worldPosition, MicrophoneDevice.class);
        }
        voltage = ceeDevice != null ? Math.abs(ceeDevice.getLastVoltage()) : 0.0;
        boolean wasPowered = powered, wasLive = live, hadVoice = voiceAvailable;
        powered = voltage >= POWERED_VOLTS && voltage <= MAX_VOLTS;
        unpoweredTicks = powered ? 0 : Math.min(unpoweredTicks + 1, POWER_GRACE_TICKS + 1);
        if (isEnabled() && unpoweredTicks > POWER_GRACE_TICKS) {
            power.setValue(MicSwitch.OFF.ordinal());
        }
        boolean listened = computers > 0 || System.currentTimeMillis() - readAt < READ_KEEPS_LIVE_MS;
        boolean on = powered && isEnabled();
        int hadSpeakers = speakerCount;
        boolean wasListened = computerListening;
        if (!on) {
            speakers = List.of();
            TelephoneListeners.feed(server, worldPosition, speakers);
        } else if (Math.floorMod(server.getGameTime() + worldPosition.asLong(), SPEAKER_WALK_TICKS) == 0) {
            AirBackend air = RadioAir.backend();
            speakers = air == null ? List.of() : air.wiredSpeakers(server, worldPosition, MicrophoneDevice.DATA);
            TelephoneListeners.feed(server, worldPosition, speakers);
        }
        speakerCount = speakers.size();
        computerListening = listened;
        live = on && (listened || speakerCount > 0);
        BlockState state = getBlockState();
        boolean lit = powered && isEnabled();
        if (state.hasProperty(MicrophoneBlock.LIT) && state.getValue(MicrophoneBlock.LIT) != lit) {
            server.setBlock(worldPosition, state.setValue(MicrophoneBlock.LIT, lit), Block.UPDATE_CLIENTS);
        }
        voiceAvailable = CallAudio.available();
        voiceRadius = (int) Math.round(CIOConfig.VOICE_CAPTURE_RADIUS.get());
        SoundPickups.setLive(server, worldPosition, live ? this : null);
        if (!live || !listened) {
            heard.clear();
        }
        if (soundsArrived) {
            soundsArrived = false;
            Runnable listener = onSounds;
            if (listener != null) {
                listener.run();
            }
        }
        if (hadSpeakers != speakerCount || wasListened != computerListening || wasPowered != powered || wasLive != live || hadVoice != voiceAvailable || (server.getGameTime() & 15L) == 0L) {
            notifyUpdate();
        }
    }

    @Override
    public void remove() {
        super.remove();
        unlisten();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        unlisten();
    }

    private void unlisten() {
        if (level instanceof ServerLevel server) {
            SoundPickups.setLive(server, worldPosition, null);
            TelephoneListeners.feed(server, worldPosition, List.of());
        } else {
            SoundPickups.setClientLive(this, false);
        }
        heard.clear();
    }

    // --- ComputerCraft CEE Addon: what its computers find down the data pin's cable ---

    @Override
    public IPeripheral peripheral() {
        return CceeComputerLinks.peripheral(this);
    }

    @Override
    public boolean isPeripheralLive() {
        return CceeComputerLinks.isLive(this);
    }

    @Override
    public String sourceName() {
        return CceeComputerLinks.sourceName(this);
    }

    // --- readout + NBT ----------------------------------------------------------

    @Override
    public boolean addToTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ").append(Lang.component("microphone.name")).withStyle(ChatFormatting.WHITE));
        if (!label.isEmpty()) {
            tooltip.add(Component.literal(label).withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY));
        }
        if (!powered) {
            tooltip.add((voltage > MAX_VOLTS
                    ? Lang.component("microphone.overvoltage", Math.round(voltage), Math.round(MAX_VOLTS))
                    : Lang.component("microphone.no_power", Math.round(voltage), STANDARD.wideRangeText())).withStyle(ChatFormatting.RED));
        } else if (!isEnabled()) {
            tooltip.add(Lang.component("microphone.off").withStyle(ChatFormatting.GOLD));
        } else if (!live) {
            tooltip.add(Lang.component("microphone.idle").withStyle(ChatFormatting.GRAY));
        } else {
            if (computerListening) {
                tooltip.add(Lang.component("microphone.live").withStyle(ChatFormatting.GREEN));
            }
            if (speakerCount > 0) {
                tooltip.add(Lang.component("microphone.live_speakers", speakerCount).withStyle(ChatFormatting.GREEN));
            }
        }
        if (powered && (voltage < RATED_MIN || voltage > RATED_MAX)) {
            // Inside the tolerance but outside the rating: still runs, but say so.
            tooltip.add(Lang.component(voltage < RATED_MIN ? "microphone.supply_low" : "microphone.supply_high",
                    Math.round(voltage), STANDARD.wideRangeText()).withStyle(ChatFormatting.GOLD));
        }
        if (!voiceAvailable) {
            tooltip.add(Lang.component("microphone.no_voice").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Lang.component("microphone.range", voiceRadius)
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        label = tag.getString("Label");
        if (clientPacket) {
            powered = tag.getBoolean("Powered");
            voltage = tag.getDouble("Voltage");
            live = tag.getBoolean("Live");
            computerListening = tag.getBoolean("Computer");
            speakerCount = tag.getInt("Speakers");
            voiceAvailable = tag.getBoolean("Voice");
            voiceRadius = tag.getInt("VoiceRadius");
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putString("Label", label);
        if (clientPacket) {
            tag.putBoolean("Powered", powered);
            tag.putDouble("Voltage", voltage);
            tag.putBoolean("Live", live);
            tag.putBoolean("Computer", computerListening);
            tag.putInt("Speakers", speakerCount);
            tag.putBoolean("Voice", voiceAvailable);
            tag.putInt("VoiceRadius", voiceRadius);
        }
    }
}
