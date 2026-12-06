package com.cio.createinteroperable.thermal.climate.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import org.jetbrains.annotations.Nullable;

/**
 * The faint puffs of air that drift through a heated or cooled room when no temperature mod supplies its own. Sized and
 * timed like Cold Sweat's Hearth air: warm air fades in and slowly rises, cold air fades in and hangs, and both shrink
 * away over about two seconds. Only drawn on the "All" particle setting.
 */
public final class RoomAirParticle extends TextureSheetParticle {
    private static final int WARM_LIFETIME = 40;
    private static final float WARM_START_ALPHA = 0.1f;
    private static final float WARM_ALPHA_STEP = 0.02f;
    private static final int WARM_FADE_IN_UNTIL = 10;
    private static final int WARM_FADE_OUT_AFTER = 32;

    private static final float COLD_MAX_ALPHA = 0.2f;
    private static final float COLD_ALPHA_STEP = COLD_MAX_ALPHA / 20f;
    /** Cold air moves sideways at this share of its speed, so it hangs where it is. */
    private static final double COLD_DRIFT = 0.2;

    private final SpriteSet sprites;
    private final boolean warm;

    private RoomAirParticle(ClientLevel level, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed,
                            SpriteSet sprites, boolean warm) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.warm = warm;
        this.hasPhysics = true;
        if (warm) {
            this.setSize(0.5f, 0.5f);
            this.scale(3f + this.random.nextFloat());
            this.lifetime = WARM_LIFETIME;
            this.gravity = -0.01f;
            this.alpha = WARM_START_ALPHA;
        } else {
            this.scale(3f + this.random.nextFloat() * 0.4f);
            this.setSize(this.quadSize / 10f, this.quadSize / 10f);
            this.lifetime = 30 + this.random.nextInt(20);
            this.gravity = 0f;
            this.alpha = 0f;
        }
        this.setParticleSpeed(xSpeed, ySpeed, zSpeed);
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        if (warm) {
            super.tick();
            if (this.age < WARM_FADE_IN_UNTIL) {
                this.alpha += WARM_ALPHA_STEP;
            } else if (this.age > WARM_FADE_OUT_AFTER) {
                this.alpha -= WARM_ALPHA_STEP;
            }
        } else {
            tickCold();
        }
        this.setSpriteFromAge(this.sprites);
    }

    private void tickCold() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }
        double drift = this.onGround ? 1.0 : COLD_DRIFT;
        this.move(this.xd * drift, this.yd, this.zd * drift);
        this.xd *= 0.99;
        this.yd *= 0.99;
        this.zd *= 0.99;
        this.alpha = Math.min(COLD_MAX_ALPHA, this.alpha + COLD_ALPHA_STEP);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    private static boolean drawn() {
        return Minecraft.getInstance().options.particles().get() == ParticleStatus.ALL;
    }

    public record WarmProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Nullable
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed) {
            return drawn() ? new RoomAirParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, sprites, true) : null;
        }
    }

    public record ColdProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Nullable
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed) {
            return drawn() ? new RoomAirParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, sprites, false) : null;
        }
    }
}
