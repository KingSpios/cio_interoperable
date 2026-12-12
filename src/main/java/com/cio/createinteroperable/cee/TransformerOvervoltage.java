package com.cio.createinteroperable.cee;

import com.george_vi.electroenergetics.CEESoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The voltage rating every CIO transformer shares, {@value #MAX_VOLTS} V on either winding, and
 * what happens past it: the insulation is overstressed. Stress builds while a winding is over
 * the rating (1 a tick just over it, up to 21 a tick at twice it) and bleeds off below it. While
 * stressed the transformer smokes, sparks and buzzes loudly (Electro Energetics' buzzer), arcing
 * more often as it gets worse; at {@value #FAIL_STRESS} it flashes over: a loud arc and a small
 * explosion that hurts whoever stands close but breaks no blocks, and the transformer is gone.
 * So just over the rating gives about five seconds of warning; double it, well under one.
 *
 * <p>All effects are sent from the server, so no client code is involved. One instance per block
 * entity; {@link #tick} every server tick with the higher of its windings' RMS volts.</p>
 */
public final class TransformerOvervoltage {
    public static final double MAX_VOLTS = 20000.0;
    static final int FAIL_STRESS = 100;
    private static final int RELIEF_PER_TICK = 2;

    private int stress;

    /** "Max Voltage" and " 20 kV" on an item tooltip, under its "Max Power". */
    public static void appendRating(java.util.List<net.minecraft.network.chat.Component> tooltip) {
        tooltip.add(com.cio.createinteroperable.Lang.component("transformer.tooltip.max_voltage")
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        tooltip.add(net.minecraft.network.chat.Component.literal(" 20 kV").withStyle(net.minecraft.ChatFormatting.GOLD));
    }

    /** Whether {@code volts} (a winding's RMS) is past the rating: for the goggles' warning line. */
    public static boolean isOver(double volts) {
        return Math.abs(volts) > MAX_VOLTS;
    }

    /** Server, every tick. True when it has just flashed over and removed the block. */
    public boolean tick(ServerLevel level, BlockPos pos, double volts) {
        double v = Math.abs(volts);
        if (!(v > MAX_VOLTS)) {
            stress = Math.max(0, stress - RELIEF_PER_TICK);
            return false;
        }
        double over = v / MAX_VOLTS - 1.0;
        stress += 1 + (int) Math.min(20.0, over * 20.0);
        if (stress >= FAIL_STRESS) {
            flashover(level, pos);
            return true;
        }
        distress(level, pos, stress / (double) FAIL_STRESS);
        return false;
    }

    /** Smoke, sparks and a loud buzz, worse as {@code heat} (0..1) rises. */
    private static void distress(ServerLevel level, BlockPos pos, double heat) {
        Vec3 c = Vec3.atCenterOf(pos);
        var random = level.random;
        if (random.nextDouble() < 0.35 + 0.65 * heat) {
            level.sendParticles(heat > 0.5 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                    c.x, c.y + 0.4, c.z, 1 + (int) (heat * 3), 0.2, 0.1, 0.2, 0.01);
        }
        if (random.nextDouble() < 0.1 + 0.4 * heat) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y + 0.3, c.z, 2 + (int) (heat * 6), 0.3, 0.3, 0.3, 0.3);
        }
        if (level.getGameTime() % 10 == 0) {
            level.playSound(null, pos, CEESoundEvents.BUZZER.get(), SoundSource.BLOCKS, 1.6f, (float) (0.8 + 0.4 * heat));
        }
        if (random.nextDouble() < 0.03 + 0.15 * heat) {
            level.playSound(null, pos, CEESoundEvents.SHORT_ARC.get(), SoundSource.BLOCKS, 1.2f, 0.9f + random.nextFloat() * 0.2f);
        }
    }

    /** The insulation fails: arc, bang (no block damage), smoke, and the transformer is gone. */
    private static void flashover(ServerLevel level, BlockPos pos) {
        Vec3 c = Vec3.atCenterOf(pos);
        level.playSound(null, pos, CEESoundEvents.ARC.get(), SoundSource.BLOCKS, 3.0f, 0.8f);
        level.removeBlock(pos, false);
        level.explode(null, c.x, c.y, c.z, 2.0f, Level.ExplosionInteraction.NONE);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 30, 0.4, 0.4, 0.4, 0.05);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 40, 0.5, 0.5, 0.5, 0.6);
        level.sendParticles(ParticleTypes.LAVA, c.x, c.y, c.z, 6, 0.2, 0.2, 0.2, 0.0);
    }
}
