package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOMenus;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import com.cio.createinteroperable.urbandecor.client.UrbanWasherScreen;

/**
 * The washing machine's menu: nine wearable-only slots, the player's inventory,
 * and six synced numbers for the GUI ({@code UrbanWashingMachineBlockEntity}'s
 * {@code data}: switch, status, progress, total, water, capacity). Button 0 is
 * the power dial.
 */
public class UrbanWasherMenu extends AbstractContainerMenu {
    public static final int DATA_SWITCH = 0;
    public static final int DATA_STATUS = 1;
    public static final int DATA_PROGRESS = 2;
    public static final int DATA_TOTAL = 3;
    public static final int DATA_WATER = 4;
    public static final int DATA_CAPACITY = 5;
    public static final int DATA_MODE = 6;
    public static final int DATA_RUNNING = 7;
    public static final int BUTTON_POWER = 0;
    public static final int BUTTON_START = 1;

    private final Container container;
    private final ContainerData data;

    /** Client side. */
    public UrbanWasherMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(UrbanWashingMachineBlockEntity.SLOTS),
                new SimpleContainerData(UrbanWashingMachineBlockEntity.DATA_COUNT));
    }

    public UrbanWasherMenu(int id, Inventory inventory, Container container, ContainerData data) {
        super(CIOMenus.URBAN_WASHER.get(), id);
        checkContainerSize(container, UrbanWashingMachineBlockEntity.SLOTS);
        checkContainerDataCount(data, UrbanWashingMachineBlockEntity.DATA_COUNT);
        this.container = container;
        this.data = data;
        net.minecraft.core.RegistryAccess access = inventory.player.level().registryAccess();
        container.startOpen(inventory.player);

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                addSlot(new Slot(container, row * 3 + col, UrbanWasherScreen.SLOTS_X + col * 18, UrbanWasherScreen.SLOTS_Y + row * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return UrbanWashingMachineBlockEntity.accepts(data.get(DATA_MODE), access, stack);
                    }

                    @Override
                    public int getMaxStackSize() {
                        return 1;
                    }
                });
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, UrbanWasherScreen.INVENTORY_X + col * 18, UrbanWasherScreen.INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, UrbanWasherScreen.INVENTORY_X + col * 18, UrbanWasherScreen.INVENTORY_Y + 58));
        }
        addDataSlots(data);
    }

    private static net.minecraft.core.RegistryAccess inventoryAccess(Player player) {
        return player.level().registryAccess();
    }

    public int data(int index) {
        return data.get(index);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (container instanceof UrbanWashingMachineBlockEntity washer) {
            if (id == BUTTON_POWER) {
                washer.toggleSwitch();
                return true;
            }
            if (id == BUTTON_START) {
                washer.toggleStart();
                return true;
            }
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack moved = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot.hasItem()) {
            ItemStack stack = slot.getItem();
            moved = stack.copy();
            int machine = UrbanWashingMachineBlockEntity.SLOTS;
            if (index < machine) {
                if (!moveItemStackTo(stack, machine, slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (!UrbanWashingMachineBlockEntity.accepts(data.get(DATA_MODE), inventoryAccess(player), stack)
                    || !moveItemStackTo(stack, 0, machine, false)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
        return moved;
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        container.stopOpen(player);
    }
}
