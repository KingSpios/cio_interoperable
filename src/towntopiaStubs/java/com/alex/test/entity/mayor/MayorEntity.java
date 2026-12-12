package com.alex.test.entity.mayor;

import com.alex.test.entity.NpcEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

/** Compile-only signature stub (never packaged). */
public abstract class MayorEntity extends NpcEntity {

    protected MayorEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    public MayorTownHallLink getTownHallLink() {
        throw new AssertionError("stub");
    }
}
