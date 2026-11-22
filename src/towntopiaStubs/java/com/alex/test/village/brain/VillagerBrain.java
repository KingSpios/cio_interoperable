package com.alex.test.village.brain;

import com.alex.test.village.VillageManager;
import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.stats.VillagerStats;
import net.minecraft.server.level.ServerLevel;

/** Compile-only signature stub (never packaged). */
public class VillagerBrain {

    public VillagerStats needs() {
        throw new AssertionError("stub");
    }

    public Activity currentActivity() {
        throw new AssertionError("stub");
    }

    public void remember(MemoryTopic topic, ServerLevel level) {
        throw new AssertionError("stub");
    }

    public void forceActivity(Activity activity) {
        throw new AssertionError("stub");
    }

    public void showIcon(ThoughtIcon icon, int ticks, ServerLevel level) {
        throw new AssertionError("stub");
    }

    public void tick(VillageManager mgr, ServerLevel level) {
        throw new AssertionError("stub");
    }
}
