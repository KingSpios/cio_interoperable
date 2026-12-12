package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Compile-only signature stub (never packaged). */
public abstract class Activity {

    public Activity() {
    }

    protected void start(Context ctx) {
    }

    protected abstract Status tick(Context ctx);

    public void stop(Context ctx) {
    }

    public abstract String name();

    protected final boolean moveTo(Context ctx, BlockPos goal, float speed) {
        throw new AssertionError("stub");
    }

    protected final boolean moveFailed(Context ctx, BlockPos goal) {
        throw new AssertionError("stub");
    }

    protected final void resetMove() {
        throw new AssertionError("stub");
    }

    public record Context(VillagerBrain brain, VillagerModel model, VillageManager mgr, ServerLevel level, NpcEntity npc) {
    }

    public enum Status {
        RUNNING,
        DONE,
        FAILED
    }
}
