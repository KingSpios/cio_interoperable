package com.cio.createinteroperable.radio.bling.ccee;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.ApplianceGrid;
import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.grid.GridConnection;
import com.cio.createinteroperable.grid.MeteredAppliance;
import com.cio.createinteroperable.radio.receiver.ReceiverBlocks;
import com.cio.createinteroperable.radio.receiver.ReceiverDevice;
import com.cio.createinteroperable.radio.receiver.ReceiverSettings;
import com.cio.createinteroperable.telephone.TelephoneCore;
import com.cio.createinteroperable.telephone.RadioTuning;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Bling Radio's state: channel (0-6000), volume (0-10) and its on/off switch, set by the knobs
 * ({@link RadioBlingTunePacket}) and handed to {@link ReceiverBlocks#tune} (switched off = volume 0),
 * which does the listening, playing and hiss exactly as for Beachparty's radio.
 *
 * <p>Power, either of two ways. Wired: a constant-power load ({@link #ON_WATTS} on,
 * {@link #STANDBY_WATTS} off) on its supply pins, powered inside the phones' supply window
 * ({@link TelephoneCore.Rating#GRID}). On a Power Kit network (any appliance link, native grid or
 * Refurbished Furniture's): powered by the kit, billed while switched on ({@link MeteredAppliance},
 * load row in {@code ApplianceLoads}), and the supply pins are gone ({@link RadioBlingBlock#KIT}).
 * {@link RadioBlingBlock#LIT} = switched on and powered: the gauge glows.</p>
 */
public class RadioBlingBlockEntity extends SmartBlockEntity implements ReceiverDevice, ApplianceNode, MeteredAppliance {
    static final double ON_WATTS = 10.0;
    static final double STANDBY_WATTS = 0.5;
    /** The appliance link point: on top of the cabinet, clear of the body. */
    private static final AABB NODE_BOX = new AABB(0.40625, 0.6875, 0.40625, 0.59375, 0.875, 0.59375);

    private int channel;
    private int volume = ReceiverSettings.DEFAULT_VOLUME;
    private boolean on;
    /** Has power, wired or from a kit: kept by the server, synced for the look-at "Missing power" label. */
    private boolean hasPower;

    // Server side only.
    private RadioBlingDevice ceeDevice;
    private boolean wiredPowered;
    private boolean nodePowered;
    private boolean receivingPower;
    /** Native appliance-grid links; with Refurbished Furniture its adapter carries its own set. */
    private final Set<GridConnection> connections = new HashSet<>();

    // Client side only: the needle and knobs ease toward their values.
    public float needleShown = Float.NaN;
    public float frequencyKnobShown = Float.NaN;
    public float volumeKnobShown = Float.NaN;
    public float powerKnobShown = Float.NaN;

    public RadioBlingBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public int channel() {
        return channel;
    }

    public int volume() {
        return volume;
    }

    public boolean isOn() {
        return on;
    }

    /** From the knobs: the new settings, checked and applied. Server side. */
    void setControls(ServerPlayer player, int channel, int volume, boolean on) {
        channel = Mth.clamp(channel, RadioTuning.MIN_CHANNEL, RadioTuning.MAX_CHANNEL);
        volume = Mth.clamp(volume, 0, ReceiverSettings.MAX_VOLUME);
        boolean switched = on != this.on;
        if (channel == this.channel && volume == this.volume && !switched) {
            return;
        }
        this.channel = channel;
        this.volume = volume;
        this.on = on;
        if (switched && level != null) {
            level.playSound(null, worldPosition, on ? SoundEvents.STONE_BUTTON_CLICK_ON : SoundEvents.STONE_BUTTON_CLICK_OFF,
                    SoundSource.BLOCKS, 0.5F, 1.4F);
            if (on && !receiverPowered()) {
                player.displayClientMessage(Lang.component("radio_bling.no_power").withStyle(ChatFormatting.RED), true);
            }
        }
        setChanged();
        if (level instanceof ServerLevel server) {
            applyTuning(server);
            updateState(server);
        }
        sendData();
    }

    private void applyTuning(ServerLevel server) {
        ReceiverBlocks.tune(server, worldPosition, new ReceiverSettings.Tuning(channel, on ? volume : 0));
    }

    // --- ticking ------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (level instanceof ServerLevel server) {
            serverTick(server);
        }
    }

    private void serverTick(ServerLevel server) {
        boolean kit = kitLinked();
        if (ceeDevice == null || !ceeDevice.isValid()) {
            ceeDevice = DevicesSavedData.load(server).getDevice(worldPosition, RadioBlingDevice.class);
        }
        if (ceeDevice != null) {
            ceeDevice.setLoadWatts(kit ? 0 : on ? ON_WATTS : STANDBY_WATTS);
            double volts = Math.abs(ceeDevice.getLastVoltage());
            TelephoneCore.Rating rating = TelephoneCore.Rating.GRID;
            wiredPowered = !kit && volts >= rating.powered() && volts <= rating.overheat();
        } else {
            wiredPowered = false;
        }
        if ((server.getGameTime() + worldPosition.asLong()) % 20 == 0) {
            applyTuning(server); // cheap when unchanged; puts it back if the settings were lost
        }
        updateState(server);
        boolean powered = receiverPowered();
        if (powered != hasPower) {
            hasPower = powered;
            sendData();
        }
    }

    /** KIT follows the appliance links, LIT = switched on and powered. */
    private void updateState(ServerLevel server) {
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof RadioBlingBlock)) {
            return;
        }
        BlockState shown = state.setValue(RadioBlingBlock.KIT, kitLinked()).setValue(RadioBlingBlock.LIT, on && receiverPowered());
        if (shown != state) {
            // A KIT change reschedules CEE's node update: the supply pins (and their wires) come and go.
            server.setBlock(worldPosition, shown, Block.UPDATE_ALL);
        }
    }

    /**
     * Whether it is linked to a Power Kit network (any appliance link). The Refurbished Furniture
     * adapter answers from its own link set instead.
     */
    protected boolean kitLinked() {
        return !connections.isEmpty();
    }

    // --- ReceiverDevice -------------------------------------------------------------------

    /** Wired or from a Power Kit; on the client, the server's last synced answer. */
    @Override
    public boolean receiverPowered() {
        if (level != null && level.isClientSide) {
            return hasPower;
        }
        return kitLinked() ? nodePowered : wiredPowered;
    }

    @Override
    public int receiverAntennaNode() {
        return RadioBlingDevice.ANTENNA;
    }

    // --- MeteredAppliance -------------------------------------------------------------------

    @Override
    public boolean cio$isConsuming() {
        return on;
    }

    // --- ApplianceNode ----------------------------------------------------------------------

    @Override
    public BlockEntity applianceOwner() {
        return this;
    }

    @Override
    public Set<GridConnection> applianceConnections() {
        return connections;
    }

    @Override
    public AABB applianceNodeBox() {
        return NODE_BOX;
    }

    @Override
    public boolean appliancePowered() {
        return nodePowered;
    }

    @Override
    public void setAppliancePowered(boolean powered) {
        if (nodePowered != powered) {
            nodePowered = powered;
            setChanged();
        }
    }

    @Override
    public boolean applianceReceivingPower() {
        return receivingPower;
    }

    @Override
    public void setApplianceReceivingPower(boolean receiving) {
        receivingPower = receiving;
    }

    // --- persistence ------------------------------------------------------------------------

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Channel", channel);
        tag.putInt("Volume", volume);
        tag.putBoolean("On", on);
        tag.putBoolean("HasPower", hasPower);
        if (!clientPacket) {
            tag.putBoolean("NodePowered", nodePowered);
        }
        // Native links; the Refurbished Furniture adapter owns the same keys when it is active.
        if (!Mods.REFURBISHED_FURNITURE.present()) {
            writeApplianceNbt(tag);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        channel = Mth.clamp(tag.getInt("Channel"), RadioTuning.MIN_CHANNEL, RadioTuning.MAX_CHANNEL);
        volume = tag.contains("Volume") ? Mth.clamp(tag.getInt("Volume"), 0, ReceiverSettings.MAX_VOLUME) : ReceiverSettings.DEFAULT_VOLUME;
        on = tag.getBoolean("On");
        hasPower = tag.getBoolean("HasPower");
        if (!clientPacket) {
            nodePowered = tag.getBoolean("NodePowered");
        }
        if (!Mods.REFURBISHED_FURNITURE.present()) {
            readApplianceNbt(tag);
        }
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (!Mods.REFURBISHED_FURNITURE.present()) {
            ApplianceGrid.get(level).addNode(this);
        }
    }

    @Override
    public void saveToItem(ItemStack stack, HolderLookup.Provider registries) {
        super.saveToItem(stack, registries);
        if (!Mods.REFURBISHED_FURNITURE.present()) {
            saveApplianceNbtToItem(stack, registries);
        }
    }
}
