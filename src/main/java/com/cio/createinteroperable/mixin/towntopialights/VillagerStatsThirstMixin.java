package com.cio.createinteroperable.mixin.towntopialights;

import com.cio.createinteroperable.towntopia.ThirstStat;
import com.cio.createinteroperable.towntopia.TowntopiaThirst;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Thirst as a second stat next to hunger: the value lives here and is saved and loaded with the rest of the stats,
 * and work (exertion) dries the villager too. Draining, wellbeing and the drinking itself are in
 * {@link TowntopiaThirst}.
 */
@Mixin(targets = "com.alex.test.village.stats.VillagerStats", remap = false)
public abstract class VillagerStatsThirstMixin implements ThirstStat {

    @Unique
    private float cio$thirst = 100.0F;
    @Unique
    private long cio$lastDrain;

    @Override
    public float cio$thirst() {
        return this.cio$thirst;
    }

    @Override
    public void cio$setThirst(float value) {
        this.cio$thirst = Math.max(0.0F, Math.min(100.0F, value));
    }

    @Override
    public long cio$lastDrain() {
        return this.cio$lastDrain;
    }

    @Override
    public void cio$setLastDrain(long gameTime) {
        this.cio$lastDrain = gameTime;
    }

    @Inject(method = "save(Lnet/minecraft/nbt/CompoundTag;)V", at = @At("TAIL"), require = 0)
    private void cio$saveThirst(CompoundTag tag, CallbackInfo ci) {
        tag.putFloat("cio_thirst", this.cio$thirst);
    }

    @Inject(method = "load(Lnet/minecraft/nbt/CompoundTag;)V", at = @At("TAIL"), require = 0)
    private void cio$loadThirst(CompoundTag tag, CallbackInfo ci) {
        if (tag.contains("cio_thirst")) {
            this.cio$setThirst(tag.getFloat("cio_thirst"));
        }
    }

    @Inject(method = "onExertion(F)V", at = @At("HEAD"), require = 0)
    private void cio$exertionDries(float amount, CallbackInfo ci) {
        if (TowntopiaThirst.enabled()) {
            this.cio$setThirst(this.cio$thirst - amount * TowntopiaThirst.EXERTION_FACTOR);
        }
    }
}
