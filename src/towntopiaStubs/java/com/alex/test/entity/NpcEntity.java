package com.alex.test.entity;

import com.alex.test.animation.VillagerAnimationState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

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
}
