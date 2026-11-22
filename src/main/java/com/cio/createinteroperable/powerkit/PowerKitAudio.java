package com.cio.createinteroperable.powerkit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/** Client-side overvoltage effects shared by both kit families (common types only). */
public final class PowerKitAudio {

    private PowerKitAudio() {
    }

    /** Sparks off the intake while it is unregulated (more as the stress timer burns down), a shower at flashover. */
    public static void sparks(Level level, BlockPos pos, PowerKitGuard guard, boolean energised) {
        PowerKitGuard.Band band = guard.band();
        if (!energised || (band != PowerKitGuard.Band.UNREGULATED && band != PowerKitGuard.Band.FLASHOVER)) {
            return;
        }
        RandomSource rand = level.random;
        float chance = band == PowerKitGuard.Band.FLASHOVER ? 1f : 0.15f + 0.6f * guard.stressProgress();
        int count = band == PowerKitGuard.Band.FLASHOVER ? 4 : 1;
        for (int i = 0; i < count; i++) {
            if (rand.nextFloat() >= chance) {
                continue;
            }
            level.addParticle(ParticleTypes.ELECTRIC_SPARK,
                    pos.getX() + 0.2 + rand.nextDouble() * 0.6,
                    pos.getY() + 0.05 + rand.nextDouble() * 0.3,
                    pos.getZ() + 0.2 + rand.nextDouble() * 0.6,
                    (rand.nextDouble() - 0.5) * 0.2, rand.nextDouble() * 0.15, (rand.nextDouble() - 0.5) * 0.2);
        }
    }

    /** Extra hum volume for the CPG kits' transformer hum: 0.1 in the warning band, 0.3 past it. */
    public static float overvoltageHum(PowerKitGuard guard) {
        return switch (guard.band()) {
            case NORMAL -> 0f;
            case WARN -> 0.1f;
            default -> 0.3f;
        };
    }
}
