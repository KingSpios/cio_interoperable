package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.ApplianceGrid;
import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.grid.GridConnection;
import com.cio.createinteroperable.grid.MeteredAppliance;
import com.cio.createinteroperable.letsdo.PipeFluidBuffer;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import com.cio.createinteroperable.urbandecor.client.UrbanWasherClient;

/**
 * The drum of an Urban Decor washing machine, replacing the plain chest-like
 * storage entity Urban Decor gives it (see {@code UrbanWashingMachineBlockMixin}).
 *
 * <p>It holds up to nine <em>wearable</em> items (anything that goes in an armour
 * slot, elytra and heads included). Turning the power dial on starts a cycle if
 * the machine has all of: something to wash, water (piped in, see
 * {@link UrbanDecorSupplyCompat}), and power from a Power Kit
 * (an {@link ApplianceNode}, billed while a cycle runs). When the cycle
 * ends every item has lost its curses and regained part of its durability, and the
 * dial turns itself off.
 *
 * <p>Two grid backends, as every CIO node: the native appliance grid, or with
 * Refurbished Furniture installed {@code UrbanWashingMachineNodeMixin} bolts
 * Crayfish's {@code IModuleNode} on.
 */
public class UrbanWashingMachineBlockEntity extends BaseContainerBlockEntity implements ApplianceNode, MeteredAppliance {
    public static final int SLOTS = 9;
    /** The GUI's synced numbers: switch, status, progress, total, water, capacity, and what the drum accepts ({@link #mode()}). */
    public static final int DATA_COUNT = 8;
    /** What the drum takes: wearables (washer, dryer) or tools and weapons (dishwasher). */
    public static final int MODE_WEARABLES = 0;
    public static final int MODE_TOOLS = 1;

    /** Status codes shown by the GUI ({@link #status()}). */
    public static final int STATUS_IDLE = 0;
    public static final int STATUS_RUNNING = 1;
    public static final int STATUS_NO_POWER = 2;
    public static final int STATUS_NO_WATER = 3;
    public static final int STATUS_EMPTY = 4;
    public static final int STATUS_OFF = 5;

    private NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private final PipeFluidBuffer tank = new PipeFluidBuffer(this, UrbanFixtures::supplyRequired,
            () -> CIOConfig.UD_WASHER_WATER_MB.get() * 2);
    private boolean switchOn;
    private boolean running;
    private int progress;

    private boolean receivingPower;
    private boolean nodePowered;
    /** Native appliance-grid links; with Crayfish its adapter carries its own set. */
    private final Set<GridConnection> connections = new HashSet<>();

    /** The GUI's synced numbers: switch, status, progress, total, water, capacity. */
    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> switchOn ? 1 : 0;
                case 1 -> status();
                case 2 -> progress;
                case 3 -> cycleTicks();
                case 4 -> usesWater() ? tank.amount() : 0;
                case 5 -> usesWater() ? tank.capacity() : 0;
                case 6 -> mode();
                default -> running ? 1 : 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    public UrbanWashingMachineBlockEntity(BlockPos pos, BlockState state) {
        this(CIOBlockEntities.URBAN_WASHER.get(), pos, state);
    }

    /** For the dryer ({@link UrbanDryerBlockEntity}), which is this machine without the water and with another treatment. */
    protected UrbanWashingMachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** Whether a cycle needs (and the GUI shows) piped water. The washer does; the dryer does not. */
    protected boolean usesWater() {
        return true;
    }

    /** What a finished cycle does to one item. */
    protected void treatItem(ServerLevel level, ItemStack stack) {
        int repairPercent = CIOConfig.UD_WASHER_REPAIR_PERCENT.get();
        EnchantmentHelper.updateEnchantments(stack, enchants -> enchants.removeIf(holder -> holder.is(EnchantmentTags.CURSE)));
        if (stack.isDamaged() && repairPercent > 0) {
            int repair = Math.max(1, (int) Math.ceil(stack.getMaxDamage() * repairPercent / 100.0));
            stack.setDamageValue(Math.max(0, stack.getDamageValue() - repair));
        }
    }

    /** The block's own name, for the GUI title. */
    protected String blockNameKey() {
        return "block.urban_decor.washing_machine";
    }

    public PipeFluidBuffer tank() {
        return tank;
    }

    /** Faces a pipe may feed the machine from: any but the top and the door side. */
    public boolean acceptsPipe(@Nullable Direction side) {
        if (side == null) {
            return true;
        }
        BlockState state = getBlockState();
        return side != Direction.UP && !(state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                && side == state.getValue(BlockStateProperties.HORIZONTAL_FACING));
    }

    // --- what goes in ------------------------------------------------------------

    /** Anything that goes in an armour slot (elytra and heads included), nothing held or carried. */
    public static boolean isWearable(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        EquipmentSlot slot = stack.getEquipmentSlot();
        if (slot == null && stack.getItem() instanceof Equipable equipable) {
            slot = equipable.getEquipmentSlot();
        }
        return slot != null && slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
    }

    /** What the drum takes, see {@link #accepts}. */
    protected int mode() {
        return MODE_WEARABLES;
    }

    /** Whether a drum in {@code mode} takes the item: wearables, or (dishwasher) tools and weapons. */
    public static boolean accepts(int mode, RegistryAccess access, ItemStack stack) {
        return mode == MODE_TOOLS ? DishwasherTools.isToolOrWeapon(stack) : isWearable(stack);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return mode() == MODE_WEARABLES ? isWearable(stack) : level != null && accepts(mode(), level.registryAccess(), stack);
    }

    // --- the cycle ----------------------------------------------------------------

    private static int cycleTicks() {
        return Math.max(20, CIOConfig.UD_WASHER_CYCLE_SECONDS.get() * 20);
    }

    private static int waterCost() {
        return CIOConfig.UD_WASHER_WATER_MB.get();
    }

    private boolean hasWearables() {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** What the GUI should say about the machine right now. */
    public int status() {
        if (running) {
            return nodePowered ? STATUS_RUNNING : STATUS_NO_POWER;
        }
        if (!switchOn) {
            return STATUS_OFF;
        }
        if (!hasWearables()) {
            return STATUS_EMPTY;
        }
        if (!hasWater()) {
            return STATUS_NO_WATER;
        }
        return nodePowered ? STATUS_IDLE : STATUS_NO_POWER;
    }

    /** Whether the tank holds what a cycle needs (always, for a machine with no water or when supply is not required). */
    private boolean hasWater() {
        return !usesWater() || !UrbanFixtures.supplyRequired() || tank.amount() >= waterCost();
    }

    /** Ready to start: switched on, powered, loaded and watered. */
    private boolean ready() {
        return switchOn && nodePowered && hasWearables() && hasWater();
    }

    /**
     * Whether a cycle could start once something is loaded and the POWER switch is on: powered, watered, not already
     * running. For TownTopia residents, who check before they walk over (they flip POWER themselves).
     */
    public boolean couldRunCycle() {
        return !running && nodePowered && hasWater();
    }

    /** The first empty drum slot, or -1 when the drum is full. */
    public int freeSlot() {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The START switch, from the GUI. Flipping it on begins a cycle if the machine is ready (the
     * water is taken now); flipping it back mid-cycle abandons the cycle (the water is spent).
     * With a cycle not possible it just clicks and the switch falls back.
     */
    public void toggleStart() {
        if (level == null) {
            return;
        }
        if (running) {
            running = false;
            progress = 0;
            level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6F, 0.9F);
        } else if (ready()) {
            if (usesWater() && UrbanFixtures.supplyRequired()) {
                tank.take(waterCost());
            }
            running = true;
            progress = 0;
            level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6F, 1.3F);
        } else {
            level.playSound(null, worldPosition, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.5F, 1.2F);
            return;
        }
        syncToClients();
        setChanged();
    }

    public boolean isSwitchOn() {
        return switchOn;
    }

    /** A cycle is under way (it pauses, still running, while the power is out). */
    public boolean isRunning() {
        return running;
    }

    /** The POWER switch, from the GUI. Turning it off in mid-cycle abandons the cycle (the water is spent). */
    public void toggleSwitch() {
        switchOn = !switchOn;
        if (!switchOn) {
            running = false;
            progress = 0;
        }
        syncToClients();
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6F, switchOn ? 1.2F : 0.9F);
        }
        setChanged();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, UrbanWashingMachineBlockEntity washer) {
        if (!washer.running) {
            return;
        }
        if (!washer.nodePowered) {
            return; // paused: progress is kept until the power is back
        }
        washer.progress++;
        if (washer.progress % 20 == 0 && washer.usesWater()) {
            level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.4F, 0.8F);
        }
        if (washer.progress >= cycleTicks()) {
            washer.finishCycle((ServerLevel) level);
        }
    }

    private void finishCycle(ServerLevel level) {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                treatItem(level, stack);
            }
        }
        running = false;
        progress = 0;
        syncToClients();
        level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.8F, 1.4F);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0,
                worldPosition.getZ() + 0.5, 6, 0.25, 0.1, 0.25, 0.0);
        setChanged();
    }

    /** Client: the drum turning, heard as a slow Create shaft (see {@code UrbanWasherClient}). */
    public static void clientTick(Level level, BlockPos pos, BlockState state, UrbanWashingMachineBlockEntity washer) {
        if (washer.running && washer.nodePowered) {
            CatnipServices.PLATFORM.executeOnClientOnly(() -> () -> UrbanWasherClient.tickAudio(pos));
        }
    }

    private void syncToClients() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    // --- MeteredAppliance ------------------------------------------------------------

    @Override
    public boolean cio$isConsuming() {
        // Demand, not supply: a running cycle asks for its load even while the grid is not powering it
        // (it pauses), so the board never sees its own power change what it is asked to supply.
        return running;
    }

    // --- container ---------------------------------------------------------------------

    @Override
    protected Component getDefaultName() {
        return Component.translatable(blockNameKey());
    }

    @Override
    public int getContainerSize() {
        return SLOTS;
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> list) {
        items = list;
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return new UrbanWasherMenu(id, inventory, this, data);
    }

    // --- ApplianceNode -------------------------------------------------------------------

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
            syncToClients();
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

    // --- sync / persistence -----------------------------------------------------------------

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
        ContainerHelper.saveAllItems(tag, items, registries);
        tank.save(tag);
        tag.putBoolean("SwitchOn", switchOn);
        tag.putBoolean("Running", running);
        tag.putInt("Progress", progress);
        tag.putBoolean("NodePowered", nodePowered);
        // Native links; the Crayfish adapter owns the same keys when it is active.
        if (!Mods.REFURBISHED_FURNITURE.present()) {
            writeApplianceNbt(tag);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        tank.load(tag);
        switchOn = tag.getBoolean("SwitchOn");
        running = tag.getBoolean("Running");
        progress = tag.getInt("Progress");
        nodePowered = tag.getBoolean("NodePowered");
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

    /** For the menu's slot stack-limit and {@link Container#stillValid}: one of each wearable. */
    @Override
    public int getMaxStackSize() {
        return 1;
    }
}
