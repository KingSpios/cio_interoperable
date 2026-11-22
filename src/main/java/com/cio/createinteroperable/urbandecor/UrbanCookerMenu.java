package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOMenus;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * The menu of Urban Decor's oven, microwave and stove, in place of the vanilla furnace menu
 * their block entities would open: powered appliances use no fuel, so there is no fuel slot,
 * just the food going in, the result coming out and the power switch (button 0, the
 * {@link UrbanSwitchable} the block entity mixins provide). The furnace container's slot 1
 * (fuel) stays in the block entity, unused and unseen.
 *
 * <p>Synced numbers: the furnace's own four (lit time, lit duration, cooking progress, cooking
 * total), then switch on, powered and {@link #kind} (0 oven, 1 microwave, 2 stove).</p>
 */
public class UrbanCookerMenu extends AbstractContainerMenu {
    public static final int DATA_LIT = 0;
    public static final int DATA_PROGRESS = 2;
    public static final int DATA_TOTAL = 3;
    public static final int DATA_SWITCH = 4;
    public static final int DATA_POWERED = 5;
    public static final int DATA_KIND = 6;
    public static final int DATA_COUNT = 7;
    public static final int KIND_OVEN = 0, KIND_MICROWAVE = 1, KIND_STOVE = 2;
    public static final int BUTTON_POWER = 0;

    /** Slot positions, GUI px (the screen draws the wells there). */
    public static final int INPUT_X = 82, INPUT_Y = 32, OUTPUT_X = 146, OUTPUT_Y = 32;
    public static final int INVENTORY_X = 20, INVENTORY_Y = 96;

    private final Container furnace;
    private final ContainerData data;

    /** Client side. */
    public UrbanCookerMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(3), new SimpleContainerData(DATA_COUNT));
    }

    public UrbanCookerMenu(int id, Inventory inventory, Container furnace, ContainerData data) {
        super(CIOMenus.URBAN_COOKER.get(), id);
        checkContainerSize(furnace, 3);
        checkContainerDataCount(data, DATA_COUNT);
        this.furnace = furnace;
        this.data = data;
        addSlot(new Slot(furnace, 0, INPUT_X, INPUT_Y));
        addSlot(new FurnaceResultSlot(inventory.player, furnace, 2, OUTPUT_X, OUTPUT_Y));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, INVENTORY_X + col * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, INVENTORY_X + col * 18, INVENTORY_Y + 58));
        }
        addDataSlots(data);
    }

    /**
     * The server-side menu for an Urban Decor cooker: the furnace's own numbers plus the
     * switch, power and kind, read live from the block entity.
     */
    public static UrbanCookerMenu create(int id, Inventory inventory, BlockEntity furnace, ContainerData furnaceData,
                                         UrbanSwitchable power, int kind) {
        ContainerData data = new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case DATA_SWITCH -> power.cio$switchedOn() ? 1 : 0;
                    case DATA_POWERED -> power.cio$switchPowered() ? 1 : 0;
                    case DATA_KIND -> kind;
                    default -> index < 4 ? furnaceData.get(index) : 0;
                };
            }

            @Override
            public void set(int index, int value) {
                if (index < 4) {
                    furnaceData.set(index, value);
                }
            }

            @Override
            public int getCount() {
                return DATA_COUNT;
            }
        };
        return new UrbanCookerMenu(id, inventory, (Container) furnace, data);
    }

    public int data(int index) {
        return data.get(index);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == BUTTON_POWER && furnace instanceof UrbanSwitchable power) {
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
        if (index < 2) {
            if (!moveItemStackTo(stack, 2, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
            if (index == 1) {
                slot.onQuickCraft(stack, moved);
            }
        } else if (!moveItemStackTo(stack, 0, 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == moved.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        return moved;
    }

    @Override
    public boolean stillValid(Player player) {
        return furnace.stillValid(player);
    }
}
