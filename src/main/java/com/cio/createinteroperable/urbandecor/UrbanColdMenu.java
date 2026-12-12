package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOMenus;
import com.cio.createinteroperable.appliance.ApplianceTransforms;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import com.cio.createinteroperable.urbandecor.client.UrbanColdScreen;

/**
 * The menu of Urban Decor's fridge and freezer, in place of the plain chest menu: the same 27
 * slots plus a power switch (button 0, the {@link UrbanSwitchable} the block entity mixin
 * provides). A freezer's slots take only what it accepts ({@link ApplianceTransforms#freezerAccepts});
 * the client has no such container, so the slots check the synced freezer flag themselves.
 *
 * <p>Synced numbers: switch on, powered, freezer.</p>
 */
public class UrbanColdMenu extends AbstractContainerMenu {
    public static final int DATA_SWITCH = 0, DATA_POWERED = 1, DATA_FREEZER = 2, DATA_COUNT = 3;
    public static final int BUTTON_POWER = 0;
    public static final int SLOTS = 27;

    private final Container container;
    private final ContainerData data;

    /** Client side. */
    public UrbanColdMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(SLOTS), new SimpleContainerData(DATA_COUNT));
    }

    public UrbanColdMenu(int id, Inventory inventory, Container container, ContainerData data) {
        super(CIOMenus.URBAN_COLD.get(), id);
        checkContainerSize(container, SLOTS);
        checkContainerDataCount(data, DATA_COUNT);
        this.container = container;
        this.data = data;
        container.startOpen(inventory.player);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(container, col + row * 9, UrbanColdScreen.SLOTS_X + col * 18, UrbanColdScreen.SLOTS_Y + row * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return data.get(DATA_FREEZER) == 0 || ApplianceTransforms.freezerAccepts(stack);
                    }
                });
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, UrbanColdScreen.SLOTS_X + col * 18, UrbanColdScreen.INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, UrbanColdScreen.SLOTS_X + col * 18, UrbanColdScreen.INVENTORY_Y + 58));
        }
        addDataSlots(data);
    }

    /** The server-side numbers, read live from the block entity (which is the switch). */
    public static ContainerData data(UrbanSwitchable device, boolean freezer) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case DATA_SWITCH -> device.cio$switchedOn() ? 1 : 0;
                    case DATA_POWERED -> device.cio$switchPowered() ? 1 : 0;
                    default -> freezer ? 1 : 0;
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
    }

    public int data(int index) {
        return data.get(index);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == BUTTON_POWER && container instanceof UrbanSwitchable power) {
            power.cio$setSwitchedOn(!power.cio$switchedOn());
            player.level().playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6F,
                    power.cio$switchedOn() ? 1.2F : 0.9F);
            return true;
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack moved = stack.copy();
        if (index < SLOTS) {
            if (!moveItemStackTo(stack, SLOTS, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, 0, SLOTS, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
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
