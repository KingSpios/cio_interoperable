package com.cio.createinteroperable.inverter.cee;

import com.cio.createinteroperable.Lang;
import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.foundation.SendSparkPacket;
import com.george_vi.electroenergetics.foundation.device.ElectricalDevice;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * What abuse does to an inverter or rectifier, on CEE's own heat curve and under CEE's
 * {@code componentDamage} switch. Unlike CEE's devices it never places fire or breaks a
 * block: a unit either burns out where it stands (repair with an Electron Tube) or blows
 * apart, which removes only the unit and hurts only living things.
 */
public final class ConverterAbuse {
    /** Heat input at rated current; settles just under {@link #SMOKING}. */
    private static final float RATED_HEAT = 1000f;
    private static final float SMOKING = 31000f, BURN_OUT = 36000f;
    /** Ticks a wrong voltage must last, so one odd solver tick kills nothing. */
    private static final int VOLTAGE_TICKS = 2;
    private static final float BLAST_POWER = 2.0f;

    private float temp;
    private int overvoltTicks, reversedTicks;
    private boolean burnt;

    public boolean isBurnt() {
        return burnt;
    }

    /**
     * One server tick. Returns true when the unit is gone or burnt out this tick.
     *
     * @param perUnit     current over rated
     * @param shorted     a fault current faster than any control struck
     * @param overvoltage the input is well above the rating
     * @param reversed    DC applied backwards
     */
    public boolean tick(ServerLevel level, BlockPos pos, double perUnit, boolean shorted, boolean overvoltage,
                        boolean reversed) {
        if (burnt || !damage()) {
            return false;
        }
        overvoltTicks = overvoltage ? overvoltTicks + 1 : 0;
        reversedTicks = reversed ? reversedTicks + 1 : 0;
        if (shorted || overvoltTicks >= VOLTAGE_TICKS) {
            blowUp(level, pos);
            return true;
        }
        double pu = Double.isFinite(perUnit) ? Math.min(10, Math.abs(perUnit)) : 0;
        temp = ElectricalDevice.updateTemp(temp, (float) (pu * pu) * RATED_HEAT);
        if (temp > BURN_OUT || reversedTicks >= VOLTAGE_TICKS) {
            burnt = true;
            spark(level, pos, SendSparkPacket.SparkSize.MEDIUM);
            Vec3 c = pos.getCenter();
            level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 30, 0.25, 0.25, 0.25, 0.01);
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1f, 0.7f);
            return true;
        }
        if (temp > SMOKING) {
            ElectricalDevice.showOverheatingParticles(level, pos);
        }
        return false;
    }

    public static boolean damage() {
        return CEEConfigs.server().componentDamage.get();
    }

    private static void spark(ServerLevel level, BlockPos pos, SendSparkPacket.SparkSize size) {
        CatnipServices.NETWORK.sendToClientsAround(level, pos.getCenter(), 40.0, new SendSparkPacket(pos.getCenter(), size));
    }

    private static void blowUp(ServerLevel level, BlockPos pos) {
        spark(level, pos, SendSparkPacket.SparkSize.LARGE);
        level.removeBlock(pos, false);
        Vec3 c = pos.getCenter();
        level.explode(null, Explosion.getDefaultDamageSource(level, null), new ExplosionDamageCalculator() {
            @Override
            public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
                return entity instanceof LivingEntity;
            }
        }, c.x, c.y, c.z, BLAST_POWER, false, Level.ExplosionInteraction.NONE);
    }

    /** A burnt unit takes one Electron Tube. Returns true when the held item was used. */
    public boolean repair(Player player, ItemStack held) {
        if (!burnt || !held.is(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create", "electron_tube")))) {
            return false;
        }
        if (!player.isCreative()) {
            held.shrink(1);
        }
        burnt = false;
        temp = 0;
        return true;
    }

    public static net.minecraft.network.chat.Component burntMessage() {
        return Lang.component("converter.burnt").withStyle(net.minecraft.ChatFormatting.RED);
    }

    public void write(CompoundTag tag) {
        tag.putBoolean("Burnt", burnt);
        tag.putFloat("Temp", temp);
    }

    public void read(CompoundTag tag) {
        burnt = tag.getBoolean("Burnt");
        temp = tag.getFloat("Temp");
    }
}
