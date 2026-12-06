package com.alex.test.entity;

import com.alex.test.animation.VillagerAnimationState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;

import java.util.UUID;

/** Compile-only signature stub (never packaged). The real class also implements MenuProvider and GeoEntity. */
public abstract class NpcEntity extends PathfinderMob {

    protected NpcEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    public CompoundTag getBrainData() {
        throw new AssertionError("stub");
    }

    public void setAnimation(VillagerAnimationState state) {
        throw new AssertionError("stub");
    }

    public UUID getNpcId() {
        throw new AssertionError("stub");
    }

    public Profession getProfession() {
        throw new AssertionError("stub");
    }

    public BlockPos seatedChairPos() {
        throw new AssertionError("stub");
    }

    public InventoryManager getInventory() {
        throw new AssertionError("stub");
    }

    public void holdDisplayItem(net.minecraft.world.item.ItemStack stack, long untilGameTime) {
        throw new AssertionError("stub");
    }

    public void clearDisplayItem() {
        throw new AssertionError("stub");
    }

    public boolean startEatAnimation() {
        throw new AssertionError("stub");
    }

    public boolean isEating() {
        throw new AssertionError("stub");
    }

    public void holdStillWhileEating() {
        throw new AssertionError("stub");
    }

    public void startWorkAnimation(com.alex.test.animation.VillagerAnimationState state, float speed) {
        throw new AssertionError("stub");
    }

    public static boolean isEatBiteTick(int ticksIntoClip) {
        throw new AssertionError("stub");
    }

    public boolean sitOnChair(BlockPos pos) {
        throw new AssertionError("stub");
    }

    public void standUpFromChair() {
        throw new AssertionError("stub");
    }

    public boolean isChairSeated() {
        throw new AssertionError("stub");
    }

    public com.alex.test.village.VillagerVillageLink getVillageLink() {
        throw new AssertionError("stub");
    }
}
