package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.ApplianceGrid;
import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.grid.GridConnection;
import com.cio.createinteroperable.grid.MeteredAppliance;
import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.IAirCurrentSource;
import com.simibubi.create.infrastructure.config.AllConfigs;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Urban Decor's desk fan (attached by {@code UrbanFanBlockMixin}) as a powered
 * Create fan: it blows only while a Power Kit powers it and it is switched on,
 * and then it is a Create air current source like an Encased Fan, fixed at
 * {@link #RPM}: it pushes entities along its facing, and anything Create's
 * fan processing reacts to in the stream (lava, water, fire, soul fire) is
 * processed, at the short reach and gentle push that speed gives.
 *
 * <p>The player's switch is kept here ({@link #switchedOn}) and the block's own
 * {@code on} blockstate (blades, model) shows {@code switchedOn && powered}, so a
 * fan that lost power runs again when it returns. Billed while it blows
 * ({@link MeteredAppliance}). Two grid backends like every CIO node: the native
 * appliance grid, or Crayfish's through {@code UrbanFanNodeMixin}.</p>
 */
public class UrbanFanBlockEntity extends BlockEntity implements IAirCurrentSource, ApplianceNode, MeteredAppliance {
    /** The fan's fixed speed. */
    public static final float RPM = 16.0F;

    private final AirCurrent airCurrent = new AirCurrent(this);
    private int rebuildCooldown;
    private int entitySearchCooldown;
    private boolean updateAirFlow = true;
    private boolean wasBlowing;

    private boolean switchedOn;
    private boolean receivingPower;
    private boolean nodePowered;
    /** Native appliance-grid links; with Crayfish its adapter carries its own set. */
    private final Set<GridConnection> connections = new HashSet<>();

    public UrbanFanBlockEntity(BlockPos pos, BlockState state) {
        super(CIOBlockEntities.URBAN_FAN.get(), pos, state);
    }

    @Nullable
    private static BooleanProperty onProperty(BlockState state) {
        return state.getBlock().getStateDefinition().getProperty("on") instanceof BooleanProperty on ? on : null;
    }

    private boolean blowing() {
        BooleanProperty on = onProperty(getBlockState());
        return on != null && getBlockState().getValue(on);
    }

    // --- the switch ---------------------------------------------------------------

    /** A click on the fan: flips the switch; with no power it says so, and starts when power arrives. Server side. */
    public void toggle(Player player) {
        switchedOn = !switchedOn;
        setChanged();
        if (level == null) {
            return;
        }
        level.playSound(null, worldPosition, SoundEvents.CHERRY_WOOD_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.8F, 1.0F);
        if (switchedOn && !nodePowered) {
            player.displayClientMessage(Lang.component("urban_decor.no_power").withStyle(ChatFormatting.RED), true);
        }
        applyOn();
    }

    /** Pushes {@code switchedOn && powered} onto the block's own {@code on} state. */
    public void applyOn() {
        if (level == null || level.isClientSide) {
            return;
        }
        BlockState state = getBlockState();
        BooleanProperty on = onProperty(state);
        boolean want = switchedOn && nodePowered;
        if (on != null && state.getValue(on) != want) {
            level.setBlock(worldPosition, state.setValue(on, want), Block.UPDATE_ALL);
        }
    }

    // --- the air current ------------------------------------------------------------

    /** Runs on both sides, like an Encased Fan's tick: the server pushes entities, the client shows the air. */
    public static void tick(Level level, BlockPos pos, BlockState state, UrbanFanBlockEntity fan) {
        boolean blowing = fan.blowing();
        if (blowing != fan.wasBlowing) {
            fan.wasBlowing = blowing;
            fan.updateAirFlow = true;
        }
        if (fan.rebuildCooldown-- <= 0) {
            fan.rebuildCooldown = AllConfigs.server().kinetics.fanBlockCheckRate.get();
            fan.updateAirFlow = true;
        }
        if (fan.updateAirFlow) {
            fan.updateAirFlow = false;
            fan.airCurrent.rebuild();
        }
        if (!blowing) {
            return;
        }
        if (fan.entitySearchCooldown-- <= 0) {
            fan.entitySearchCooldown = 5;
            fan.airCurrent.findEntities();
        }
        fan.airCurrent.tick();
    }

    @Override
    public AirCurrent getAirCurrent() {
        return airCurrent;
    }

    @Nullable
    @Override
    public Level getAirCurrentWorld() {
        return level;
    }

    @Override
    public BlockPos getAirCurrentPos() {
        return worldPosition;
    }

    @Override
    public float getSpeed() {
        return blowing() ? RPM : 0.0F;
    }

    @Override
    public Direction getAirflowOriginSide() {
        return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Nullable
    @Override
    public Direction getAirFlowDirection() {
        return blowing() ? getAirflowOriginSide() : null;
    }

    @Override
    public boolean isSourceRemoved() {
        return isRemoved();
    }

    // --- MeteredAppliance -------------------------------------------------------------

    @Override
    public boolean cio$isConsuming() {
        // Demand, not supply (see UrbanWashingMachineBlockEntity#cio$isConsuming).
        return switchedOn;
    }

    // --- ApplianceNode -----------------------------------------------------------------

    @Override
    public BlockEntity applianceOwner() {
        return this;
    }

    @Override
    public Set<GridConnection> applianceConnections() {
        return connections;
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
            applyOn();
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

    /** A fan that starts and stays unpowered would never reach {@link #setAppliancePowered}, so always repaint. */
    @Override
    public void reconcileAppliancePower() {
        ApplianceNode.super.reconcileAppliancePower();
        applyOn();
    }

    // --- sync / persistence --------------------------------------------------------------

    @Nullable
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("SwitchedOn", switchedOn);
        tag.putBoolean("NodePowered", nodePowered);
        // Native links; the Crayfish adapter owns the same keys when it is active.
        if (!Mods.REFURBISHED_FURNITURE.present()) {
            writeApplianceNbt(tag);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        switchedOn = tag.getBoolean("SwitchedOn");
        nodePowered = tag.getBoolean("NodePowered");
        if (!Mods.REFURBISHED_FURNITURE.present()) {
            readApplianceNbt(tag);
        }
        updateAirFlow = true;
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
