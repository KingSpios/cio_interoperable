package com.cio.createinteroperable.cpg.spectral;

import com.cio.createinteroperable.CreateInteroperable;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.EffectCures;
import org.joml.Vector3f;
import org.patryk3211.powergrid.collections.ModdedConfigs;
import org.patryk3211.powergrid.collections.ModdedTags;
import org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightBlockEntity;

/**
 * What a lit spectral bulb does, run from its state's {@code specialEffects}
 * (server, every tick while lit).
 * <ul>
 *   <li>Every fixture: hostile mobs can't spawn within {@link #WARD_RADIUS}
 *   ({@link SpectralBulbWard}). Every {@link #WARD_PERIOD} ticks, within
 *   {@link #REACH}: UV hurts the mobs tagged
 *   {@code createinteroperable:uv_sensitive} (the sun-burning undead,
 *   creepers, spiders, slimes), and within {@link #BURN_RADIUS} also sets them alight;
 *   IR gives every mob Glowing for {@link #GLOW_TICKS} instead. Now and then a
 *   particle leaves the bulb: UV a reverse-portal mote falling, IR a faint
 *   redstone dust drifting up.</li>
 *   <li>A Factory Light also shines down its beam (to the first solid block):
 *   anything standing in it loses its milk-curable harmful effects, and under
 *   UV, after {@link #EXPOSURE_TICKS} in it, is stung for
 *   {@link #EXPOSURE_DAMAGE} (then the count starts over). Crops at the bottom
 *   of the beam grow twice as fast as under PG's Growth Lamp (same area, half
 *   its chance value).</li>
 * </ul>
 * Areas are cubes centred on the fixture: 32 wide for the spawn ward, 28 for
 * the damage / glow, 10 for the fire.
 */
final class SpectralBulbEffects {
    static final int WARD_RADIUS = 16;
    static final int REACH = 14;
    static final int BURN_RADIUS = 5;
    static final int WARD_PERIOD = 40;
    static final int BEAM_PERIOD = 20;
    static final int EXPOSURE_TICKS = 200;
    static final int GLOW_TICKS = 200;
    static final float HURT_DAMAGE = 1f;
    static final float BURN_DAMAGE = 2f;
    static final float BURN_SECONDS = 3f;
    static final float EXPOSURE_DAMAGE = 1f;
    /** One in this many ticks a particle leaves the bulb. */
    static final int UV_PARTICLE_CHANCE = 50;
    static final int IR_PARTICLE_CHANCE = 90;
    /** Faint: a small, dark redstone mote. */
    static final DustParticleOptions IR_DUST = new DustParticleOptions(new Vector3f(0.7f, 0.04f, 0.03f), 0.55f);

    static final TagKey<EntityType<?>> UV_SENSITIVE = TagKey.create(Registries.ENTITY_TYPE, CreateInteroperable.rl("uv_sensitive"));
    static final ResourceKey<DamageType> UV_LIGHT = ResourceKey.create(Registries.DAMAGE_TYPE, CreateInteroperable.rl("uv_light"));

    /** Ticks each entity has stood in a Factory Light's beam, by UUID. */
    private final Map<UUID, Integer> exposure = new HashMap<>();

    void tick(SpectralBulb.State bulb, SmartBlockEntity fixture) {
        if (!(fixture.getLevel() instanceof ServerLevel level)) {
            return;
        }
        SpectralKind kind = bulb.kind();
        BlockPos pos = fixture.getBlockPos();
        boolean factoryLight = fixture instanceof FactoryLightBlockEntity;
        long phase = level.getGameTime() + (pos.asLong() & 0xff);
        RandomSource random = level.random;

        if (phase % BEAM_PERIOD == 0) {
            SpectralBulbWard.markActive(level, pos);
        }
        if (phase % WARD_PERIOD == 0) {
            if (kind.harmful) {
                scorch(level, pos);
            } else {
                highlight(level, pos);
            }
        }
        if (random.nextInt(kind.harmful ? UV_PARTICLE_CHANCE : IR_PARTICLE_CHANCE) == 0) {
            Vec3 at = factoryLight
                    ? new Vec3(pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.7, pos.getY() + 0.45, pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.7)
                    : Vec3.atCenterOf(pos).add((random.nextDouble() - 0.5) * 0.3, (random.nextDouble() - 0.5) * 0.3, (random.nextDouble() - 0.5) * 0.3);
            // count 0: the offset is the velocity, times the speed
            if (kind.harmful) {
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 0, 0, -1, 0, 0.03); // a slow fall
            } else {
                level.sendParticles(IR_DUST, at.x, at.y, at.z, 0, 0, 1, 0, 0.01); // a slow rise
            }
        }
        if (factoryLight) {
            BlockPos floor = beamFloor(level, pos);
            grow(level, floor, random);
            if (phase % BEAM_PERIOD == 0) {
                beam(level, pos, floor, kind.harmful);
            }
        } else {
            exposure.clear();
        }
    }

    private static DamageSource damage(ServerLevel level) {
        Holder<DamageType> type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(UV_LIGHT);
        return new DamageSource(type);
    }

    /** UV: hurts (and up close burns) the UV-sensitive mobs around the bulb. */
    private static void scorch(ServerLevel level, BlockPos pos) {
        Vec3 centre = Vec3.atCenterOf(pos);
        List<LivingEntity> mobs = level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(REACH),
                e -> e.isAlive() && e.getType().is(UV_SENSITIVE));
        if (mobs.isEmpty()) {
            return;
        }
        DamageSource source = damage(level);
        for (LivingEntity mob : mobs) {
            Vec3 d = mob.position().subtract(centre);
            boolean close = Math.abs(d.x) <= BURN_RADIUS && Math.abs(d.y) <= BURN_RADIUS && Math.abs(d.z) <= BURN_RADIUS;
            if (close) {
                mob.igniteForSeconds(BURN_SECONDS);
            }
            mob.hurt(source, close ? BURN_DAMAGE : HURT_DAMAGE);
        }
    }

    /** IR: every mob around the bulb glows, for {@link #GLOW_TICKS} after it was last in reach. */
    private static void highlight(ServerLevel level, BlockPos pos) {
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(pos).inflate(REACH), Mob::isAlive)) {
            mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, GLOW_TICKS, 0, true, false));
        }
    }

    /** The lowest air block under a Factory Light, as far down as its beam reaches. */
    private static BlockPos beamFloor(ServerLevel level, BlockPos light) {
        BlockPos floor = light;
        for (int i = 1; i < FactoryLightBlockEntity.projectionDistance(); i++) {
            BlockPos below = light.below(i);
            if (!level.getBlockState(below).isAir()) {
                break;
            }
            floor = below;
        }
        return floor;
    }

    /** PG's Growth Lamp random ticks, at half its chance value: twice the growth. */
    private static void grow(ServerLevel level, BlockPos centre, RandomSource random) {
        int radius = ModdedConfigs.server().electricity.growthLampRadius.get();
        int chance = Math.max(1, ModdedConfigs.server().electricity.growthLampChance.get() / 2);
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    if (chance > 1 && random.nextInt(chance) != 0) {
                        continue;
                    }
                    BlockPos pos = centre.offset(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.is(ModdedTags.Block.AFFECTED_BY_LAMP.tag)) {
                        state.randomTick(level, pos, random);
                    }
                }
            }
        }
    }

    /** Cleanses everything in the beam column and (UV) stings what has stood in it too long. */
    private void beam(ServerLevel level, BlockPos light, BlockPos floor, boolean sting) {
        AABB column = new AABB(light.getX(), floor.getY(), light.getZ(), light.getX() + 1, light.getY() + 0.5, light.getZ() + 1);
        List<LivingEntity> inBeam = level.getEntitiesOfClass(LivingEntity.class, column, LivingEntity::isAlive);
        Map<UUID, Integer> seen = new HashMap<>();
        DamageSource source = null;
        for (LivingEntity entity : inBeam) {
            cleanse(entity);
            if (!sting) {
                continue;
            }
            int ticks = exposure.getOrDefault(entity.getUUID(), 0) + BEAM_PERIOD;
            if (ticks >= EXPOSURE_TICKS) {
                ticks = 0;
                if (EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(entity)) {
                    if (source == null) {
                        source = damage(level);
                    }
                    entity.hurt(source, EXPOSURE_DAMAGE);
                }
            }
            seen.put(entity.getUUID(), ticks);
        }
        exposure.clear();
        exposure.putAll(seen);
    }

    /** Removes the harmful effects milk would cure. */
    private static void cleanse(LivingEntity entity) {
        List<Holder<MobEffect>> harmful = new ArrayList<>();
        for (MobEffectInstance effect : entity.getActiveEffects()) {
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL && effect.getCures().contains(EffectCures.MILK)) {
                harmful.add(effect.getEffect());
            }
        }
        harmful.forEach(entity::removeEffect);
    }
}
